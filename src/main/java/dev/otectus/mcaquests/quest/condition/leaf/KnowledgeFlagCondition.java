package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;

/**
 * Checks whether the player has unlocked a specific narrative knowledge flag.
 */
public record KnowledgeFlagCondition(String flagId) implements QuestCondition {

    public static final MapCodec<KnowledgeFlagCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("flag").forGetter(KnowledgeFlagCondition::flagId)
    ).apply(instance, KnowledgeFlagCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.KNOWLEDGE_FLAG;
    }

    @Override
    public boolean test(QuestContext context) {
        return context.data().hasKnowledgeFlag(flagId);
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.knowledge_flag", flagId);
    }
}
