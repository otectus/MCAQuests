package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;

/**
 * Checks whether the player meets a profession recognition threshold in a category.
 */
public record ProfessionRecognitionCondition(String categoryId, int minScore) implements QuestCondition {

    public static final MapCodec<ProfessionRecognitionCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("category").forGetter(ProfessionRecognitionCondition::categoryId),
            StrictCodecs.strictOptional(Codec.INT, "min_score", 10)
                    .forGetter(ProfessionRecognitionCondition::minScore)
    ).apply(instance, ProfessionRecognitionCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.PROFESSION_RECOGNITION;
    }

    @Override
    public boolean test(QuestContext context) {
        return context.data().professionRecognitionScore(categoryId) >= minScore;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.profession_recognition", categoryId, minScore);
    }
}
