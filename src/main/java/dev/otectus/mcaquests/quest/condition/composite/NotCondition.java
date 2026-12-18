package dev.otectus.mcaquests.quest.condition.composite;

import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.TriStateCondition;

import javax.annotation.Nullable;

/** Composite: inverts a child condition (spec section 13). */
public record NotCondition(QuestCondition condition) implements QuestCondition, TriStateCondition {

    @Nullable
    @Override
    public QuestConditionType<?> type() {
        return null;
    }

    @Override
    public Outcome evaluateOutcome(QuestContext context) {
        return switch (TriStateCondition.evaluate(condition, context)) {
            case TRUE -> Outcome.FALSE;
            case FALSE -> Outcome.TRUE;
            case UNKNOWN -> Outcome.UNKNOWN;
        };
    }

    @Override
    public boolean test(QuestContext context) {
        return evaluateOutcome(context) == Outcome.TRUE;
    }
}
