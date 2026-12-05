package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.TownsteadAuthorityView;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadFactionView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * True when the player may use a Townstead capability for the faction holding the giver's settlement (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_authority",
 *   "capability": "townstead:govern_faction",
 *   "allowed": true
 * }
 * }</pre>
 *
 * <p>Asks Townstead's own authority question -- does this person hold a bond with this faction, such as an office,
 * whose role gives the capability -- and nothing else: bonds with every other faction are ignored, and MCA: Quests
 * writes no politics. {@code allowed: false} is for content offered only to outsiders. Townstead's reason for its
 * answer is kept in the debug log, so a pack author can see why somebody was or was not entitled. When politics
 * cannot be read the condition takes its {@code missing} answer, {@code false} by default.
 */
public record TownsteadAuthorityCondition(ResourceLocation capability, boolean allowed, boolean missing)
        implements QuestCondition {

    public static final MapCodec<TownsteadAuthorityCondition> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    ResourceLocation.CODEC.fieldOf("capability").forGetter(TownsteadAuthorityCondition::capability),
                    StrictCodecs.strictOptional(Codec.BOOL, "allowed", true)
                            .forGetter(TownsteadAuthorityCondition::allowed),
                    StrictCodecs.strictOptional(Codec.BOOL, "missing", false)
                            .forGetter(TownsteadAuthorityCondition::missing)
            ).apply(instance, TownsteadAuthorityCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.TOWNSTEAD_AUTHORITY;
    }

    @Override
    public boolean test(QuestContext context) {
        if (!TownsteadFactionCondition.readable()) {
            return missing;
        }
        Optional<TownsteadFactionView> faction = TownsteadFactionCondition.faction(context);
        if (faction.isEmpty()) {
            return !allowed; // no faction holds the village: nobody holds its authority
        }
        Optional<TownsteadAuthorityView> decision = TownsteadBridge.Holder.get().mayAct(context.player().getServer(),
                context.player().getUUID(), faction.get().id(), capability);
        if (decision.isEmpty()) {
            return missing;
        }
        McaQuests.LOGGER.debug("[MCA: Quests] Townstead authority {} for {} in {}: {} ({}{})", capability,
                context.player().getScoreboardName(), faction.get().id(), decision.get().allowed(),
                decision.get().reason(), decision.get().grantingBond().map(b -> ", via " + b).orElse(""));
        return decision.get().allowed() == allowed;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.townstead_authority", capability.toString());
    }
}
