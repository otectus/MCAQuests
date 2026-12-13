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
 * Checks whether the player holds an apprenticeship in {@code categoryId}.
 */
public record ApprenticeshipCondition(String categoryId, String requiredRank) implements QuestCondition {

    public static final MapCodec<ApprenticeshipCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("category").forGetter(ApprenticeshipCondition::categoryId),
            StrictCodecs.strictOptional(Codec.STRING, "rank", "").forGetter(ApprenticeshipCondition::requiredRank)
    ).apply(instance, ApprenticeshipCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.APPRENTICESHIP;
    }

    @Override
    public boolean test(QuestContext context) {
        if (!context.data().hasApprenticeship(categoryId)) {
            return false;
        }
        if (requiredRank.isBlank()) {
            return true;
        }
        return requiredRank.equalsIgnoreCase(context.data().apprenticeships().getOrDefault(categoryId, ""));
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.apprenticeship", categoryId);
    }
}
