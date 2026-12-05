package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** G51: the guidance choice of a fresh player, of an old save, and its round trip (1.9.0). */
class GuidanceSelectionStateTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "nether_relay");
    private static final UUID GIVER = UUID.fromString("00000000-0000-0000-0000-00000000abcd");

    private static ActiveQuest quest() {
        return ActiveQuest.create(QUEST, GIVER, Component.literal("Rowan"), ResourceLocation.withDefaultNamespace("cleric"),
                ResourceLocation.withDefaultNamespace("overworld"), 100L, 3, null);
    }

    @Test
    @DisplayName("a new player starts on recommendations")
    void freshPlayerIsAuto() {
        PlayerQuestData data = new PlayerQuestData();
        assertEquals(GuidanceMode.AUTO, data.selection().mode());
        assertFalse(data.consumeGuidanceNotice());
    }

    @Test
    @DisplayName("an old save's followed quest stays followed, and binds to that copy")
    void legacyTrackedBecomesFocus() {
        PlayerQuestData old = new PlayerQuestData();
        ActiveQuest quest = quest();
        old.add(quest);
        CompoundTag tag = old.save();
        tag.remove("guidance");
        tag.put("tracked", new TrackedQuest(QUEST, GIVER).save());

        PlayerQuestData loaded = new PlayerQuestData();
        loaded.load(tag);

        assertEquals(GuidanceMode.FOCUS, loaded.selection().mode());
        assertTrue(loaded.trackedQuest().isPresent());
        assertTrue(loaded.selection().instance() == null,
                "reading the followed quest does not mint an instance id on an untouched save");
        loaded.active().get(0).instance(); // minted by a real action, such as opening its menu
        loaded.trackedQuest();
        assertTrue(loaded.selection().instance() != null, "once the copy has an instance, the focus binds to it");
        assertFalse(loaded.consumeGuidanceNotice());
    }

    @Test
    @DisplayName("an old save with quests and nothing followed keeps guidance off, and says so once")
    void legacyUntrackedBecomesOff() {
        PlayerQuestData old = new PlayerQuestData();
        old.add(quest());
        CompoundTag tag = old.save();
        tag.remove("guidance");
        tag.remove("tracked");

        PlayerQuestData loaded = new PlayerQuestData();
        loaded.load(tag);

        assertEquals(GuidanceMode.OFF, loaded.selection().mode());
        assertTrue(loaded.consumeGuidanceNotice());
        assertFalse(loaded.consumeGuidanceNotice(), "the notice is given once");
    }

    @Test
    @DisplayName("an old save with no quests starts on recommendations, like a new player")
    void legacyEmptyBecomesAuto() {
        assertEquals(GuidanceSelection.AUTO, PlayerQuestData.migrateSelection(Optional.empty(), false));
        assertEquals(GuidanceSelection.OFF, PlayerQuestData.migrateSelection(Optional.empty(), true));
    }

    @Test
    @DisplayName("a 1.9.0 selection round-trips, and still writes the old reference for older builds")
    void roundTrip() {
        PlayerQuestData data = new PlayerQuestData();
        ActiveQuest quest = quest();
        data.add(quest);
        data.setSelection(GuidanceSelection.quest(quest, "deliver_rods"));
        CompoundTag tag = data.save();
        assertTrue(tag.contains("tracked"), "a world opened on 1.9.0 then an older build keeps its followed quest");

        PlayerQuestData loaded = new PlayerQuestData();
        loaded.load(tag);
        assertEquals(GuidanceMode.FOCUS, loaded.selection().mode());
        assertEquals("deliver_rods", loaded.selection().objectiveKey());
        assertTrue(loaded.isTracked(loaded.active().get(0)));
    }

    @Test
    @DisplayName("a focus never moves to another copy of the same quest")
    void focusIsInstanceBound() {
        PlayerQuestData data = new PlayerQuestData();
        ActiveQuest first = quest();
        data.add(first);
        data.setSelection(GuidanceSelection.quest(first, ""));
        data.remove(first);
        ActiveQuest second = quest();
        data.add(second);
        assertFalse(data.isTracked(second), "a later acceptance from the same giver is not the followed copy");
    }

    @Test
    @DisplayName("finishing the followed quest hands back to recommendations, or to off, by preference")
    void autoAdvance() {
        PlayerQuestData data = new PlayerQuestData();
        ActiveQuest quest = quest();
        data.add(quest);
        data.setSelection(GuidanceSelection.quest(quest, ""));
        data.remove(quest);
        assertEquals(GuidanceMode.AUTO, data.selection().mode());

        PlayerQuestData quiet = new PlayerQuestData();
        quiet.setAutoAdvance(false);
        ActiveQuest other = quest();
        quiet.add(other);
        quiet.setSelection(GuidanceSelection.quest(other, ""));
        quiet.remove(other);
        assertEquals(GuidanceMode.OFF, quiet.selection().mode());
    }

    @Test
    @DisplayName("a selection saved by a newer build is not misread")
    void newerVersionIgnored() {
        CompoundTag tag = GuidanceSelection.OFF.save();
        tag.putInt("v", GuidanceSelection.VERSION + 1);
        assertTrue(GuidanceSelection.load(tag).isEmpty());
    }
}
