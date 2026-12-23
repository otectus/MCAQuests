package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.McaConditionCodecs;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;

import java.util.List;

/** Offered only when the giver's MCA personality is one of {@code personalities} (v0.3.0). */
public record PersonalityCondition(List<String> personalities) implements QuestCondition {

    public static final MapCodec<PersonalityCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            McaConditionCodecs.personalityNonEmptyList()
                    .fieldOf("personalities").forGetter(PersonalityCondition::personalities)
    ).apply(instance, PersonalityCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.PERSONALITY;
    }

    @Override
    public boolean test(QuestContext context) {
        return context.mca().personality().map(this::matchesPersonality).orElse(false);
    }

    /** Matches {@code actual} against {@link #personalities} with canonical MCA 7.7+/7.8+ alias normalization. */
    public boolean matchesPersonality(String actual) {
        if (actual == null || actual.isBlank()) {
            return false;
        }
        String canonicalActual = McaConditionCodecs.normalizePersonality(actual);
        for (String configured : personalities) {
            if (canonicalActual.equals(McaConditionCodecs.normalizePersonality(configured))) {
                return true;
            }
        }
        return false;
    }
}
