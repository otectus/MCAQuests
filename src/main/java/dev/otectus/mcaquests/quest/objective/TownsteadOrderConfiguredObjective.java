package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadOrderView;
import dev.otectus.mcaquests.compat.TownsteadWorksiteView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import dev.otectus.mcaquests.quest.TownsteadNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;

import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when a worksite of the village has a production order set up the way the quest asks (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_order_configured",
 *   "item": "minecraft:bread",
 *   "minimum_target": 16,
 *   "require_unpaused": true
 * }
 * }</pre>
 *
 * <p>{@code item} is optional: without it any order counts, which is the shape of a first-order tutorial in a
 * village whose worksites make things nobody can predict.
 *
 * <p>A tutorial objective: it proves an order <em>is configured</em>, never that it produced anything. Townstead's
 * orders are a priority list the player reorders freely and its API names no durable order id, so nothing here
 * remembers "order 2": every poll re-reads what each order of the village's worksites says -- what it makes, its
 * mode, its target, whether it is paused, which career and rank may work it -- and the objective is met the
 * first time one says what the quest asks.
 *
 * <p>The village is the one the quest was accepted in, a world and an id together; a worksite Townstead files
 * under another village never counts, and a worksite that is removed simply stops matching.
 */
public record TownsteadOrderConfiguredObjective(Optional<ResourceLocation> item, Optional<String> mode, int minimumTarget,
                                                boolean requireUnpaused, Optional<String> profession)
        implements PollingObjective, TownsteadObjective {

    /** {@code progress.extra()}: the worksite whose order met the objective, for diagnostics only. */
    static final String K_WORKSITE = "townstead_order_worksite";

    public static final MapCodec<TownsteadOrderConfiguredObjective> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "item")
                            .forGetter(TownsteadOrderConfiguredObjective::item),
                    StrictCodecs.strictOptional(Codec.STRING, "mode").forGetter(TownsteadOrderConfiguredObjective::mode),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "minimum_target", 0)
                            .forGetter(TownsteadOrderConfiguredObjective::minimumTarget),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_unpaused", true)
                            .forGetter(TownsteadOrderConfiguredObjective::requireUnpaused),
                    StrictCodecs.strictOptional(Codec.STRING, "profession")
                            .forGetter(TownsteadOrderConfiguredObjective::profession)
            ).apply(instance, TownsteadOrderConfiguredObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_ORDER_CONFIGURED;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_WORK);
    }

    @Override
    public Set<String> requiredSystems() {
        return Set.of(TownsteadFeatureAvailability.WORK);
    }

    @Override
    public int required() {
        return 1;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(1, progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= 1;
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        return TownsteadVillageRef.accepted(active).isPresent() ? Optional.empty()
                : Optional.of(Component.translatable("mcaquests.objective.townstead.village_unknown"));
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        if (isSatisfied(player, progress)) {
            return false;
        }
        Optional<TownsteadVillageRef> village = TownsteadVillageRef.accepted(quest);
        if (village.isEmpty()) {
            return false;
        }
        OptionalInt matched = matchingWorksite(player.getServer(), village.get());
        if (matched.isEmpty()) {
            return false;
        }
        progress.extra().putLong(K_WORKSITE, matched.getAsInt());
        progress.setCount(1);
        return true;
    }

    /** The first worksite of the village with an order that says what this objective asks; empty when none. */
    OptionalInt matchingWorksite(MinecraftServer server, TownsteadVillageRef village) {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        for (TownsteadWorksiteView site : bridge.worksites(server, village.dimension(), village.villageId())) {
            if (!site.belongsTo(village.dimension(), village.villageId())) {
                continue;
            }
            for (TownsteadOrderView order : bridge.orders(server, site.id())) {
                if (matches(order)) {
                    return OptionalInt.of((int) Math.min(Integer.MAX_VALUE, site.id()));
                }
            }
        }
        return OptionalInt.empty();
    }

    /**
     * What one order must say: this item (any item when the definition names none), the mode and target asked
     * for, unpaused, and the right career.
     */
    boolean matches(TownsteadOrderView order) {
        if (item.isPresent() && !order.makes(item.get())) {
            return false;
        }
        if (requireUnpaused && order.paused()) {
            return false;
        }
        if (mode.isPresent() && !mode.get().toLowerCase(Locale.ROOT).equals(order.mode())) {
            return false;
        }
        if (order.target() < minimumTarget) {
            return false;
        }
        return profession.isEmpty() || order.profession().map(p -> TownsteadCareers.same(profession.get(), p.toString()))
                .orElse(true);
    }

    /** A village whose every worksite already has the order would make this free; withheld. */
    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        OptionalInt home = McaCompat.getHomeVillageId(context.villager());
        if (home.isEmpty() || !TownsteadBridge.Holder.get().has(TownsteadCapability.READ_WORK)) {
            return false;
        }
        return matchingWorksite(context.player().getServer(),
                new TownsteadVillageRef(context.villager().level().dimension().location(), home.getAsInt())).isPresent();
    }

    /** A village with no worksite at all has nowhere to set an order; the offer says so instead of hanging. */
    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        OptionalInt home = McaCompat.getHomeVillageId(context.villager());
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (home.isEmpty() || !bridge.has(TownsteadCapability.READ_WORK)) {
            return Optional.empty();
        }
        return bridge.worksites(context.player().getServer(), context.villager().level().dimension().location(),
                home.getAsInt()).isEmpty()
                ? Optional.of(Component.translatable("mcaquests.objective.townstead.no_worksite"))
                : Optional.empty();
    }

    @Override
    public Component describe() {
        Component what = item.map(TownsteadNames::item)
                .orElseGet(() -> Component.translatable("mcaquests.objective.townstead_order_configured.anything"));
        return minimumTarget > 0
                ? Component.translatable("mcaquests.objective.townstead_order_configured.target", what, minimumTarget)
                : Component.translatable("mcaquests.objective.townstead_order_configured", what);
    }
}
