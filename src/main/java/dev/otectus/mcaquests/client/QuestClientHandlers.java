package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.network.ProjectCard;
import dev.otectus.mcaquests.network.QuestMenuDataS2CPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Client-only landing point for server packets. Referenced exclusively through
 * {@code DistExecutor} so it is never classloaded on a dedicated server.
 */
public final class QuestClientHandlers {

    private QuestClientHandlers() {
    }

    /**
     * True when {@code screen} is an MCA: Quests screen that a spurious {@code containerId == 0}
     * close packet must not dismiss.
     */
    public static boolean isProtectedQuestsScreen(@Nullable Screen screen) {
        return screen instanceof McaQuestsScreen
                || screen instanceof dev.otectus.mcaquests.client.gui.cinematic.CinematicConfirmScreen;
    }

    /**
     * Opens the villager menu — but only over a screen it is allowed to replace.
     *
     * <p>This used to be an unconditional {@code setScreen}. The packet arrives whenever the server
     * decides to show a menu, and a player who had opened their inventory, a chest or another mod's
     * screen in the meantime was pulled straight out of it. The three cases below are the ones where
     * the menu is what the player asked for: nothing open, one of our own screens, or MCA's interact
     * screen, whose Quests button is what sent the request.
     */
    public static void openMenu(QuestMenuDataS2CPacket data) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        Screen screen = minecraft.screen;
        if (screen instanceof QuestMenuScreen open && open.villagerUuid().equals(data.villagerUuid())) {
            open.refresh(data);
            return;
        }
        if (screen == null || screen instanceof QuestMenuScreen
                || McaScreenButtons.isMcaInteractScreen(screen)
                || ConversationsUiBridge.isConversationsScreen(screen)) {
            boolean replacingConversation = McaScreenButtons.isMcaInteractScreen(screen)
                    || ConversationsUiBridge.isConversationsScreen(screen);
            Screen returnParent = null;
            if (screen instanceof QuestMenuScreen prev) {
                returnParent = prev.returnParent();
            } else {
                returnParent = ConversationsUiBridge.consumeReturnScreen(data.villagerUuid());
                if (returnParent == null
                        && replacingConversation
                        && GuiTheme.returnToConversation()
                        && ConversationsUiBridge.isVillagerLive(data.villagerUuid())) {
                    returnParent = screen;
                }
            }
            QuestMenuScreen menuScreen = new QuestMenuScreen(data, returnParent);
            if (returnParent != null) {
                ConversationsUiBridge.registerChildScreen(menuScreen, data.villagerUuid());
                minecraft.setScreen(menuScreen);
                if (minecraft.screen != menuScreen) {
                    ConversationsUiBridge.unregisterChildScreen(menuScreen);
                }
            } else {
                minecraft.setScreen(menuScreen);
                if (minecraft.screen == menuScreen && replacingConversation) {
                    ConversationsUiBridge.closeParkedConversation(screen);
                }
            }
            if (!data.notice().getString().isBlank()) {
                QuestAudio.play(QuestAudio.Cue.HAND_IN_SETTLED, null);
            }
        }
    }

    /**
     * Caches the latest project menu for a villager and live-refreshes the project screen if it's open.
     *
     * <p>Refreshed <b>in place</b> rather than reopened. The server pushes the whole menu again after
     * every contribution, and replacing the screen threw away the player's scroll position each time —
     * so giving to a project several entries down bounced you back to the top of the list.
     */
    public static void onProjectMenuData(UUID villagerUuid, List<ProjectCard> cards) {
        cards = ClientProjectData.newestOf(villagerUuid, cards);
        ClientProjectData.cacheMenu(villagerUuid, cards);
        if (Minecraft.getInstance().screen instanceof ProjectMenuScreen open && open.villagerUuid().equals(villagerUuid)) {
            open.refresh(cards);
        }
    }

    /** The server's answer to Show build area: outline it and describe it (1.7.0). */
    public static void onBuildArea(Component title, Component summary,
                                   dev.otectus.mcaquests.project.scope.ScopeGeometry geometry,
                                   List<Component> materials) {
        BuildAreaClient.show(title, summary, geometry, materials);
    }

    /**
     * Opens the project screen for a villager from the cached menu (the "View Project" button).
     *
     * <p>The screen it opens over becomes its parent, so Back returns to the conversation the player
     * left rather than closing everything.
     */
    public static void openProjectMenu(UUID villagerUuid) {
        List<ProjectCard> cards = ClientProjectData.menuFor(villagerUuid);
        if (!cards.isEmpty()) {
            Minecraft minecraft = Minecraft.getInstance();
            Screen previous = minecraft.screen;
            ProjectMenuScreen projectScreen = new ProjectMenuScreen(villagerUuid, cards, previous);
            boolean keepConversation = (previous instanceof QuestMenuScreen qm && qm.returnParent() != null)
                    || McaScreenButtons.isMcaInteractScreen(previous)
                    || ConversationsUiBridge.isConversationsScreen(previous);
            if (keepConversation) {
                ConversationsUiBridge.registerChildScreen(projectScreen, villagerUuid);
                minecraft.setScreen(projectScreen);
                if (minecraft.screen != projectScreen) {
                    ConversationsUiBridge.unregisterChildScreen(projectScreen);
                }
            } else {
                minecraft.setScreen(projectScreen);
            }
        }
    }

    /**
     * Asks for a fresh copy of the Quests menu this client has open, if any (1.7.0): the server reloaded
     * its catalogue, and the offers on screen may name quests that no longer exist.
     */
    public static void refreshOpenQuestMenu() {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof QuestMenuScreen menu) {
            dev.otectus.mcaquests.network.QuestNetwork.CHANNEL.sendToServer(
                    new dev.otectus.mcaquests.network.OpenQuestMenuC2SPacket(menu.villagerUuid()));
        }
    }

    public static void showReadyToast(Component questTitle) {
        Minecraft minecraft = Minecraft.getInstance();
        if (McaQuestsConfig.CLIENT.showQuestToasts.get()) {
            minecraft.getToasts().addToast(new QuestToast(questTitle));
        }
        if (playToastFanfare()) {
            minecraft.getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F));
        }
    }

    public static void showReputationTierToast(Component tierName) {
        Minecraft minecraft = Minecraft.getInstance();
        if (McaQuestsConfig.CLIENT.showQuestToasts.get()) {
            minecraft.getToasts().addToast(new ReputationTierToast(tierName));
        }
        if (playToastFanfare()) {
            minecraft.getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F));
        }
    }

    public static void showProjectToast(Component projectTitle, Component phaseLabel) {
        Minecraft minecraft = Minecraft.getInstance();
        if (McaQuestsConfig.CLIENT.showQuestToasts.get()) {
            minecraft.getToasts().addToast(new ProjectToast(projectTitle, phaseLabel));
        }
        if (playToastFanfare()) {
            minecraft.getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F));
        }
    }

    public static void showSituationToast(Component title, java.util.UUID instanceId,
                                          net.minecraft.resources.ResourceLocation defId) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean shown = McaQuestsConfig.CLIENT.showSituationToast.get();
        // One DEBUG line per receipt (debug.log only) so a report can be matched with the server's
        // "[trace] toast sent" lines by instance id (2.0.5).
        McaQuests.LOGGER.debug("[MCA: Quests][trace] situation toast received instance={} def={} title='{}' shown={}",
                instanceId, defId, title.getString(), shown);
        if (shown) {
            minecraft.getToasts().addToast(new SituationToast(title));
            QuestAudio.play(QuestAudio.Cue.SIGNIFICANT_GATHERING, null);
        }
    }

    public static void showNarrativeToast(Component title, Component body, String kind) {
        var mode = McaQuestsConfig.CLIENT.narrativeNotificationsMode.get();
        if (mode == McaQuestsConfig.Client.NarrativeNotificationMode.OFF) {
            return;
        }
        if (mode == McaQuestsConfig.Client.NarrativeNotificationMode.IMPORTANT_ONLY
                && !"urgent".equals(kind) && !"outcome".equals(kind) && !"choice".equals(kind)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.getToasts().addToast(new NarrativeToast(title, body));
        if (playToastFanfare()) {
            minecraft.getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F));
        }
    }

    private static boolean playToastFanfare() {
        return McaQuestsConfig.CLIENT.playQuestSounds.get() && !McaQuestsConfig.CLIENT.quietMode.get();
    }

    /** The full set of villagers this player's active quests want outlined; replaces whatever was set. */
    public static void setHighlights(int[] entityIds) {
        ClientHighlightData.update(entityIds);
    }

    /** Where this player's quests are sending them, or an empty snapshot to take the marker away. */
    public static void setGuidance(dev.otectus.mcaquests.quest.guidance.GuidanceSnapshot snapshot) {
        java.util.Optional<dev.otectus.mcaquests.quest.guidance.TaskGuide> before = ClientGuidanceData.primaryTask();
        ClientGuidanceData.update(snapshot);
        // Narrate the followed task's action when it changes, and only then: a snapshot arrives about
        // once a second while a target moves, and reading out a distance every second is a flood.
        if (McaQuestsConfig.CLIENT.narrateGuidance.get()) {
            java.util.Optional<dev.otectus.mcaquests.quest.guidance.TaskGuide> after = ClientGuidanceData.primaryTask();
            if (after.isPresent() && (before.isEmpty()
                    || !before.get().instanceKey().equals(after.get().instanceKey())
                    || !before.get().action().getString().equals(after.get().action().getString()))) {
                Minecraft.getInstance().getNarrator().sayNow(Component.translatable("mcaquests.narrate.action",
                        after.get().title(), after.get().action()));
            }
        }
    }

    public static void setGuideDetail(dev.otectus.mcaquests.quest.guidance.GuideDetail detail) {
        ClientGuidanceData.setDetail(detail);
    }

    public static void showProgress(List<Component> lines) {
        ProgressFeedback.show(lines);
    }

    public static void setLensResult(int sequence, dev.otectus.mcaquests.quest.guidance.ActionLens.Result result) {
        ActionLensClient.accept(sequence, result);
    }

    public static void openNoticeBoard(dev.otectus.mcaquests.network.S2COpenNoticeBoardPacket data) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.level != null) {
            minecraft.setScreen(new NoticeBoardScreen(data));
        }
    }

    public static void openReturnSummary(dev.otectus.mcaquests.network.S2CReturnSummaryPacket data) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.level != null && minecraft.screen == null) {
            minecraft.setScreen(new ReturnSummaryScreen(data));
        }
    }
}
