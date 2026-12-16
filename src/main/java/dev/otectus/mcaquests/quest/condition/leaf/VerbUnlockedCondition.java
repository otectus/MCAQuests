package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Condition checking whether the player has unlocked a named Runecraft §11 interaction verb.
 */
public record VerbUnlockedCondition(String verbId) implements QuestCondition {

    public static final MapCodec<VerbUnlockedCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("verb").forGetter(VerbUnlockedCondition::verbId)
    ).apply(instance, VerbUnlockedCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.VERB_UNLOCKED;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.verb_unlocked", verbId);
    }

    @Override
    public boolean test(QuestContext context) {
        if (context == null || context.player() == null) {
            return false;
        }
        return QuestCapabilities.get(context.player())
                .map(data -> data.hasUnlockedVerb(verbId))
                .orElse(false);
    }

    public void validate(ResourceLocation ownerId, int index, List<String> errors) {
        if (!DisciplineVerbRegistry.isValidVerb(verbId)) {
            errors.add("Owner '" + ownerId + "': condition[" + index
                    + "] unknown discipline interaction verb '" + verbId + "'.");
        }
    }
}
