package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.npc.NpcMotivation;
import dev.otectus.mcaquests.narrative.npc.NpcMotivationEngine;
import dev.otectus.mcaquests.narrative.npc.NpcNarrativeProfile;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/**
 * Checks whether the offering villager's derived narrative profile holds a matching motivation.
 */
public record NpcMotivationCondition(
        String category,
        String goalKey,
        int minStrength) implements QuestCondition {

    public static final MapCodec<NpcMotivationCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "category", "").forGetter(NpcMotivationCondition::category),
            StrictCodecs.strictOptional(Codec.STRING, "goal_key", "").forGetter(NpcMotivationCondition::goalKey),
            StrictCodecs.strictOptional(Codec.INT, "min_strength", 1).forGetter(NpcMotivationCondition::minStrength)
    ).apply(instance, NpcMotivationCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.NPC_MOTIVATION;
    }

    @Override
    public boolean test(QuestContext context) {
        MinecraftServer server = context.player().getServer();
        if (server == null) {
            return false;
        }
        NpcNarrativeProfile profile = NpcMotivationEngine.observeVillager(server, context.villager());
        for (NpcMotivation m : profile.motivations()) {
            if (!category.isBlank() && !m.category().serializedName().equals(category)) {
                continue;
            }
            if (!goalKey.isBlank() && !m.goalKey().equals(goalKey)) {
                continue;
            }
            if (m.strength() < minStrength) {
                continue;
            }
            return true;
        }
        return false;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.npc_motivation");
    }
}
