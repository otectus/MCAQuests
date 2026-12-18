package dev.otectus.mcaquests.quest.condition.composite;

import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.TriStateCondition;

import javax.annotation.Nullable;
import java.util.List;

/** Composite: true when at least one child condition is true (spec section 13). */
public record AnyOfCondition(List<QuestCondition> conditions) implements QuestCondition, TriStateCondition {

    @Nullable
    @Override
    public QuestConditionType<?> type() {
        return null;
    }

    @Override
    public Outcome evaluateOutcome(QuestContext context) {
        boolean sawUnknown = false;
        for (QuestCondition condition : conditions) {
            Outcome outcome = TriStateCondition.evaluate(condition, context);
            if (outcome == Outcome.TRUE) {
                return Outcome.TRUE;
            }
            if (outcome == Outcome.UNKNOWN) {
                sawUnknown = true;
            }
        }
        return sawUnknown ? Outcome.UNKNOWN : Outcome.FALSE;
    }

    @Override
    public boolean test(QuestContext context) {
        return evaluateOutcome(context) == Outcome.TRUE;
    }
}
