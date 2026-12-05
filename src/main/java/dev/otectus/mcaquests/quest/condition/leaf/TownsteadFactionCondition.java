package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFactionView;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * True when the giver's settlement is held by a Townstead faction of the kind asked for (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_faction",
 *   "kinds": ["townstead:village_council"],
 *   "minimum_legitimacy": 50
 * }
 * }</pre>
 *
 * <p>Read-only civic context: which faction holds the village, its kind, and how firmly it governs. The
 * settlement is the giver's home village, a world and an id together. A Townstead faction is not an MCA: Kingdoms
 * settlement and not an MCA: Reputation community; nothing here equates them. When politics cannot be read --
 * Townstead older than 0.8, its politics switched off in this world -- the condition takes its {@code missing}
 * answer, {@code false} by default, so civic content hides rather than guesses.
 */
public record TownsteadFactionCondition(List<ResourceLocation> kinds, Optional<Integer> minimumLegitimacy,
                                        List<String> bands, boolean missing) implements QuestCondition {

    public static final MapCodec<TownsteadFactionCondition> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(ResourceLocation.CODEC.listOf(), "kinds", List.of())
                            .forGetter(TownsteadFactionCondition::kinds),
                    StrictCodecs.strictOptional(ExtraCodecs.intRange(0, 100), "minimum_legitimacy")
                            .forGetter(TownsteadFactionCondition::minimumLegitimacy),
                    StrictCodecs.strictOptional(Codec.STRING.listOf(), "bands", List.of())
                            .forGetter(TownsteadFactionCondition::bands),
                    StrictCodecs.strictOptional(Codec.BOOL, "missing", false)
                            .forGetter(TownsteadFactionCondition::missing)
            ).apply(instance, TownsteadFactionCondition::new));

    public TownsteadFactionCondition {
        kinds = List.copyOf(kinds);
        bands = bands.stream().map(band -> band.toLowerCase(Locale.ROOT)).toList();
    }

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.TOWNSTEAD_FACTION;
    }

    @Override
    public boolean test(QuestContext context) {
        Optional<TownsteadFactionView> faction = faction(context);
        if (faction.isEmpty()) {
            return readable() ? false : missing;
        }
        TownsteadFactionView f = faction.get();
        if (!kinds.isEmpty() && !kinds.contains(f.kind())) {
            return false;
        }
        if (minimumLegitimacy.isPresent()
                && (f.legitimacy().isEmpty() || f.legitimacy().getAsInt() < minimumLegitimacy.get())) {
            return false;
        }
        return bands.isEmpty() || f.band().map(bands::contains).orElse(false);
    }

    /** True when politics can be read at all; an unreadable answer is "missing", a readable empty one "no faction". */
    static boolean readable() {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        return bridge.isAvailable() && bridge.has(TownsteadCapability.READ_POLITICS)
                && TownsteadFeatureAvailability.systemEnabled(TownsteadFeatureAvailability.POLITICS);
    }

    /** The faction holding the giver's home village. */
    static Optional<TownsteadFactionView> faction(QuestContext context) {
        if (!readable() || context.villager() == null || context.player().getServer() == null) {
            return Optional.empty();
        }
        OptionalInt home = McaCompat.getHomeVillageId(context.villager());
        if (home.isEmpty()) {
            return Optional.empty();
        }
        return TownsteadBridge.Holder.get().settlementFaction(context.player().getServer(),
                context.villager().level().dimension().location(), home.getAsInt());
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.townstead_faction");
    }
}
