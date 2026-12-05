package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two copies of one quest held at once, and the turn-in that follows a delivery to one of them (1.8.0).
 *
 * <p>Deliver &amp; complete pays a request that names its copy and then completes the quest. Completion
 * used to pick "the first complete copy of this quest id", so with two copies — two givers of the same
 * repeatable request — paying one could complete the other, taking that copy's goods and paying its
 * rewards while the copy the player had just paid stayed open.
 */
class TurnInCopySelectionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("testpack", "repeatable_errand");

    private static ActiveQuest copy() {
        return ActiveQuest.create(QUEST, UUID.randomUUID(), Component.literal("giver"),
                ResourceLocation.withDefaultNamespace("farmer"), ResourceLocation.withDefaultNamespace("overworld"),
                0L, 1, null);
    }

    @Test
    @DisplayName("a named copy is the one completed, even when another copy is also complete")
    void namedCopyWins() {
        ActiveQuest first = copy();
        ActiveQuest second = copy();
        UUID paid = second.instance();
        first.instance();

        Optional<ActiveQuest> chosen = QuestManager.selectTurnInCopy(List.of(first, second), QUEST, paid, aq -> true);

        assertSame(second, chosen.orElseThrow());
    }

    @Test
    @DisplayName("a named copy that cannot be completed is not swapped for the other one")
    void namedCopyIsNeverSubstituted() {
        ActiveQuest first = copy();
        ActiveQuest second = copy();
        UUID paid = second.instance();

        Optional<ActiveQuest> chosen = QuestManager.selectTurnInCopy(List.of(first, second), QUEST, paid,
                aq -> aq == first);

        assertTrue(chosen.isEmpty(), "the other copy's goods and rewards are not touched");
    }

    @Test
    @DisplayName("an unnamed turn-in keeps its old meaning: the first completable copy")
    void unnamedTurnInIsUnchanged() {
        ActiveQuest first = copy();
        ActiveQuest second = copy();
        second.setRewardClaimed(true);

        assertSame(first, QuestManager.selectTurnInCopy(List.of(second, first), QUEST, null, aq -> true).orElseThrow());
        assertEquals(Optional.empty(), QuestManager.selectTurnInCopy(List.of(second), QUEST, null, aq -> true),
                "a claimed copy is never chosen");
    }
}
