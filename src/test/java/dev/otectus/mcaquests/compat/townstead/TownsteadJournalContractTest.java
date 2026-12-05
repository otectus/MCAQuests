package dev.otectus.mcaquests.compat.townstead;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The surface Townstead 0.8.0's own MCA: Quests journal provider reaches by reflection (1.8.2). Townstead is not
 * ours to change, so these names are a contract with an already-released mod: renaming one breaks its journal
 * silently. Checked by name, without initialising anything.
 */
class TownsteadJournalContractTest {

    private static Class<?> load(String name) throws ClassNotFoundException {
        return Class.forName(name, false, TownsteadJournalContractTest.class.getClassLoader());
    }

    @Test
    @DisplayName("ClientQuestData.active() is the list the provider reads and its change token")
    void activeList() throws Exception {
        Method active = load("dev.otectus.mcaquests.client.ClientQuestData").getMethod("active");
        assertTrue(Modifier.isStatic(active.getModifiers()));
        assertEquals(List.class, active.getReturnType());
    }

    @Test
    @DisplayName("each log entry answers the accessors the provider calls, description() included")
    void entryAccessors() throws Exception {
        Class<?> entry = load("dev.otectus.mcaquests.quest.QuestLogEntry");
        for (String accessor : List.of("questId", "villagerUuid", "tracked", "objectives", "chainLabel", "giverName",
                "ready", "suspended", "title", "description")) {
            entry.getMethod(accessor);
        }
        Class<?> objective = load("dev.otectus.mcaquests.network.CardObjective");
        for (String accessor : List.of("state", "text", "current", "required", "icon")) {
            objective.getMethod(accessor);
        }
        assertEquals(List.of("PENDING", "DONE", "UNAVAILABLE", "LOST"),
                java.util.Arrays.stream(load("dev.otectus.mcaquests.network.CardObjective$State").getEnumConstants())
                        .map(Object::toString).toList(), "the provider switches on these names");
    }

    @Test
    @DisplayName("the archive, the log screen and the tracking packet are where the provider looks")
    void archiveScreenAndTracking() throws Exception {
        Method archive = load("dev.otectus.mcaquests.client.ClientJournalData").getMethod("archive");
        assertTrue(Modifier.isStatic(archive.getModifiers()));
        Class<?> line = load("dev.otectus.mcaquests.network.JournalArchiveEntry");
        line.getMethod("questTitle");
        line.getMethod("count");
        load("dev.otectus.mcaquests.client.QuestLogScreen").getConstructor();
        Class<?> packet = load("dev.otectus.mcaquests.network.QuestTrackC2SPacket");
        assertTrue(Modifier.isStatic(packet.getMethod("none").getModifiers()));
        assertTrue(Modifier.isStatic(packet.getMethod("of", UUID.class,
                net.minecraft.resources.ResourceLocation.class).getModifiers()));
    }

    @Test
    @DisplayName("NeoForge: the provider sends the tracking packet through PacketDistributor.sendToServer")
    void neoForgePayloadPath() throws Exception {
        Class<?> payload = load("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
        Method send = load("net.neoforged.neoforge.network.PacketDistributor")
                .getMethod("sendToServer", payload, payload.arrayType());
        assertTrue(Modifier.isStatic(send.getModifiers()));
        assertTrue(payload.isAssignableFrom(load("dev.otectus.mcaquests.network.QuestTrackC2SPacket")),
                "the tracking packet is a payload the distributor accepts");
    }
}
