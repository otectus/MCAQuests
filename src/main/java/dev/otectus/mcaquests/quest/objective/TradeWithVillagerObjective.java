package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.profession.ProfessionMatcher;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;

/**
 * Complete a number of trades with a villager. Credited on Forge's {@code TradeWithVillagerEvent},
 * which fires for MCA villagers (they inherit vanilla {@code AbstractVillager.notifyTrade}). With no
 * {@code villager}/{@code profession} given, any MCA villager trade counts.
 */
public record TradeWithVillagerObjective(Optional<VillagerTarget> villager,
                                         Optional<ResourceLocation> profession, int count) implements QuestObjective {

    public static final Codec<TradeWithVillagerObjective> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(VillagerTarget.CODEC, "villager")
                    .forGetter(TradeWithVillagerObjective::villager),
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "profession").forGetter(TradeWithVillagerObjective::profession),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(TradeWithVillagerObjective::count)
    ).apply(instance, TradeWithVillagerObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TRADE_WITH_VILLAGER;
    }

    @Override
    public Component describe() {
        Component who = villager.map(VillagerTarget::describe)
                .or(() -> profession.map(DisplayNames::name))
                .orElseGet(() -> Component.translatable("mcaquests.target.villager.someone"));
        return Component.translatable("mcaquests.objective.trade_with_villager", count, who);
    }


    /**
     * The merchant to trade with, when the objective names one it can find.
     *
     * <p>Three shapes, and only two of them have an honest answer. A named {@code villager} is a
     * person and points at them. A {@code profession} means "any blacksmith will do", so it points at
     * the nearest loaded one, exactly as {@code talk_to_profession} does — the marker is a suggestion
     * of who to walk to, not a claim that this particular villager is the one. With neither field the
     * quest asks for a trade with anybody at all, and there is nothing to point at that would not be
     * arbitrary.
     *
     * <p>Scans loaded entities only. A villager outside render distance cannot be traded with either,
     * so there is nothing to point at and nothing is pointed at.
     */
    @Override
    public Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        if (villager.isPresent()) {
            // The same binding credit uses (1.8.1): a family or named merchant is the person the quest
            // bound, never whichever relative happens to be loaded; "self" and "uuid" name one already.
            return ObjectiveSupport.resolveLocked(villager.get(), player, active, progress, level)
                    .map(TradeWithVillagerObjective::mark);
        }
        if (profession.isEmpty()) {
            return Optional.empty();
        }
        return level.getEntitiesOfClass(LivingEntity.class,
                        player.getBoundingBox().inflate(MERCHANT_SEARCH_RADIUS),
                        e -> McaCompat.isMcaVillager(e)
                                && matchesProfession(McaCompat.getProfessionId(e).orElse(null)))
                .stream()
                .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player)))
                .map(TradeWithVillagerObjective::mark);
    }

    private static dev.otectus.mcaquests.quest.guidance.GuidanceTarget mark(LivingEntity merchant) {
        return dev.otectus.mcaquests.quest.guidance.GuidanceTarget.ofEntity(merchant,
                dev.otectus.mcaquests.quest.guidance.GuidanceKind.VILLAGER,
                McaCompat.getVillagerDisplayName(merchant));
    }

    /** Blocks around the player to look in. Beyond loaded range there is nobody to trade with anyway. */
    private static final double MERCHANT_SEARCH_RADIUS = 64.0D;

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return villager.flatMap(target -> VillagerTargeted.unofferableReason(target, context));
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                ObjectiveProgress progress, ServerLevel level) {
        if (progress != null && isSatisfied(player, progress)) {
            return Optional.empty();
        }
        return villager.flatMap(target -> ObjectiveSupport.boundTargetLost(target, active, progress, level));
    }

    /**
     * Credit one completed trade with {@code merchant} if it matches the configured filter.
     *
     * <p>Since 1.8.1 a {@code villager} is matched through the same locked binding as the marker and
     * every other villager objective, so the merchant the log names is the one whose trade counts, and a
     * {@code profession} is matched under {@code professionMatchingMode} exactly as
     * {@code talk_to_profession} matches it — a normalised profession that counts for talking counts for
     * trading too. A profession with no villager named stays deliberately open: any such merchant will do.
     */
    public void onTrade(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                        LivingEntity merchant, ServerLevel level) {
        if (progress.count() >= count || !McaCompat.isMcaVillager(merchant)) {
            return;
        }
        if (villager.isPresent()) {
            if (!ObjectiveSupport.matchesLocked(villager.get(), merchant, player, active, progress, level)) {
                return;
            }
        } else if (profession.isPresent() && !matchesProfession(McaCompat.getProfessionId(merchant).orElse(null))) {
            return;
        }
        progress.add(1);
    }

    /** The profession filter under the configured matching mode; true when none is set. */
    public boolean matchesProfession(@javax.annotation.Nullable ResourceLocation actual) {
        return profession.isEmpty() || ProfessionMatcher.matches(profession.get(), actual);
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        String prefix = "Quest '" + questId + "': objective[" + index + "]";
        if (villager.isPresent() && profession.isPresent()) {
            errors.add(prefix + " sets both 'villager' and 'profession'; use only one.");
        }
        villager.ifPresent(v -> v.validate(prefix + " villager", errors));
    }
}
