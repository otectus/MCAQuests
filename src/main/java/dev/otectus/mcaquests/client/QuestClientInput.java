package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import net.minecraft.network.chat.Component;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.network.QuestTrackC2SPacket;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/** Opens the Quest Log when the keybind is pressed (spec section 21). */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID, value = Dist.CLIENT)
public final class QuestClientInput {

    private QuestClientInput() {
    }

    /**
     * Drops every client-side cache so none of it can survive into the next world we join.
     *
     * <p>The outlines and the marker were already cleared here; the quest log, the project log and its
     * per-villager menus, the journal and the FTB Quests editor ids were not, and each is keyed by
     * something — a quest id, a villager UUID — that means something different on another server.
     */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientHighlightData.clear();
        ClientGuidanceData.clear();
        ProgressFeedback.clear();
        ClientQuestData.clear();
        ClientProjectData.clear();
        ClientJournalData.clear();
        ClientWorldAffairsData.clear();
        ClientKnownIds.clear();
        dev.otectus.mcaquests.client.marker.QuestMarkerRenderer.clear();
    }

    /**
     * Steps guidance to the next choice: recommendations, then each quest in the log, then each
     * project, then off, then round again.
     *
     * <p>Before 1.9.0 the cycle ended on "none", which the key described as turning the beacon off and
     * the server answered by marking another quest. Auto and Off are now two named stops, and the
     * player is told which one they have landed on, since a marker that vanishes and a marker that
     * moves look alike for a moment.
     *
     * <p>The client only proposes; the server looks the task up in the player's own state and ignores
     * anything they do not actually hold.
     */
    private static void cycleTracked() {
        List<QuestLogEntry> entries = ClientQuestData.active();
        List<dev.otectus.mcaquests.project.ProjectLogEntry> projects = ClientProjectData.projects();
        GuidanceMode mode = ClientGuidanceData.mode();
        int stops = entries.size() + projects.size();
        // Position in the cycle: -1 is Auto, 0..stops-1 a task, stops is Off.
        int current = -1;
        if (mode == GuidanceMode.OFF) {
            current = stops;
        } else if (mode == GuidanceMode.FOCUS) {
            String focused = ClientGuidanceData.primaryTask().map(task -> task.instanceKey()).orElse("");
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).tracked() || entries.get(i).instanceKey().equals(focused)) {
                    current = i;
                }
            }
            for (int i = 0; i < projects.size(); i++) {
                if (projects.get(i).instanceKey().equals(focused)) {
                    current = entries.size() + i;
                }
            }
        }
        int next = current + 1;
        Minecraft minecraft = Minecraft.getInstance();
        Component said;
        if (next > stops) {
            QuestNetwork.CHANNEL.sendToServer(QuestTrackC2SPacket.auto());
            said = Component.translatable("mcaquests.guide.mode.auto");
        } else if (next == stops) {
            QuestNetwork.CHANNEL.sendToServer(QuestTrackC2SPacket.off());
            said = Component.translatable("mcaquests.guide.mode.off");
        } else if (next < entries.size()) {
            QuestLogEntry entry = entries.get(next);
            QuestNetwork.CHANNEL.sendToServer(QuestTrackC2SPacket.focus(entry.villagerUuid(), entry.questId()));
            said = Component.translatable("mcaquests.guide.mode.focus", entry.title());
        } else {
            dev.otectus.mcaquests.project.ProjectLogEntry project = projects.get(next - entries.size());
            QuestNetwork.CHANNEL.sendToServer(QuestTrackC2SPacket.project(project.instanceKey(), ""));
            said = Component.translatable("mcaquests.guide.mode.focus", project.title());
        }
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(said, true);
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean PREFERENCES_DIRTY =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** Marks client guidance preferences to be sent safely on the next client tick. */
    public static void markPreferencesDirty() {
        PREFERENCES_DIRTY.set(true);
    }

    /** Tells the server this player's auto-advance preference: on joining, and when the config changes. */
    public static void sendPreferences() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) {
            return;
        }
        QuestNetwork.CHANNEL.sendToServer(QuestTrackC2SPacket.preference(
                McaQuestsConfig.CLIENT.guidanceAutoAdvance.get()));
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        sendPreferences();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && PREFERENCES_DIRTY.getAndSet(false)) {
            sendPreferences();
        }
        while (QuestClientSetup.OPEN_LOG.consumeClick()) {
            if (minecraft.player != null && minecraft.screen == null) {
                minecraft.setScreen(new QuestLogScreen());
            }
        }
        while (QuestClientSetup.TOGGLE_HUD.consumeClick()) {
            if (minecraft.player != null && minecraft.screen == null) {
                ClientQuestData.toggleHud();
            }
        }
        while (QuestClientSetup.CYCLE_TRACKED.consumeClick()) {
            if (minecraft.player != null && minecraft.screen == null) {
                cycleTracked();
            }
        }
        while (QuestClientSetup.OPEN_DETAIL.consumeClick()) {
            if (minecraft.player != null && minecraft.screen == null) {
                ClientGuidanceData.primaryTask().ifPresentOrElse(
                        task -> minecraft.setScreen(new QuestDetailScreen(null, task.instanceKey())),
                        () -> minecraft.setScreen(new QuestLogScreen()));
            }
        }
        while (QuestClientSetup.OPEN_JOURNAL.consumeClick()) {
            if (minecraft.player != null && minecraft.screen == null) {
                minecraft.setScreen(new JournalScreen());
            }
        }
    }
}
