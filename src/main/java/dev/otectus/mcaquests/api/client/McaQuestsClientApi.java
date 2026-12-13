package dev.otectus.mcaquests.api.client;

import dev.otectus.mcaquests.client.ClientJournalData;
import dev.otectus.mcaquests.client.ClientProjectData;
import dev.otectus.mcaquests.client.ClientQuestData;
import dev.otectus.mcaquests.client.ClientRevision;
import dev.otectus.mcaquests.client.ClientWorldAffairsData;
import dev.otectus.mcaquests.client.QuestLogScreen;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.JournalArchiveEntry;
import dev.otectus.mcaquests.network.ProjectObjectiveLine;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.network.QuestTrackC2SPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChronicleSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.OpportunitySummary;
import dev.otectus.mcaquests.project.ProjectLogEntry;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * MCA: Quests' supported read model for another mod's quest journal, on the client (1.8.2).
 *
 * <p>Everything here is a snapshot of what the server last synchronised to this client: immutable views, keyed
 * by identities that survive a resync -- an accepted copy's {@code instanceKey}, an archive line's quest id, a
 * project instance's key. Nothing here authors progress; a view is what the server said, and the only actions
 * are the ones MCA: Quests' own log offers.
 *
 * <h2>Refreshing</h2>
 *
 * <p>{@link #revision()} is one token for every view: the same object until the active quests, the archive or
 * the projects change, then a new one, once. Compare it by identity to decide whether to rebuild;
 * {@link #revisionNumber()} is the same revision as a number for a consumer that compares values.
 *
 * <h2>Ownership</h2>
 *
 * <p>MCA: Quests stays the owner of its quests: the one tracked quest and its world guidance are this mod's,
 * claims and hand-ins happen at the villager, and none of that is offered here. {@link #track} asks the server
 * to follow a quest and returns as soon as the request is sent; the server's answer is the next sync.
 *
 * <p>Client-only: call it from client code, on the client thread. It is reached by name or through this mod's
 * API jar, never needed on a dedicated server.
 */
public final class McaQuestsClientApi {

    /** This read model's version. Raised only when a view changes incompatibly, which 1 never will. */
    public static final int VERSION = 1;

    private static Object cachedFor;
    private static List<ClientQuestView> quests = List.of();
    private static List<ClientArchiveView> archive = List.of();
    private static List<ClientProjectView> projects = List.of();
    private static List<ClientOpportunityView> opportunities = List.of();
    private static List<ClientChronicleView> chronicle = List.of();

    private McaQuestsClientApi() {
    }

    /** The change token: the same object until anything the views show changes. */
    public static Object revision() {
        return ClientRevision.token();
    }

    /** The same revision as a number, rising by one per change. */
    public static long revisionNumber() {
        return ClientRevision.number();
    }

    /** True while the client is in a world. */
    public static boolean available() {
        return Minecraft.getInstance().player != null;
    }

    /** Every accepted quest, in the log's order. */
    public static List<ClientQuestView> activeQuests() {
        refresh();
        return quests;
    }

    /** The completion archive, most-completed first, as the server caps it. */
    public static List<ClientArchiveView> archive() {
        refresh();
        return archive;
    }

    /** Every community project the player takes part in. */
    public static List<ClientProjectView> projects() {
        refresh();
        return projects;
    }

    /** Emergent opportunities currently synced for the player's known settlements and personal leads. */
    public static List<ClientOpportunityView> opportunities() {
        refresh();
        return opportunities;
    }

    /** Bounded historical chronicle entries (facts and rumors) synced from the server. */
    public static List<ClientChronicleView> chronicle() {
        refresh();
        return chronicle;
    }

    /** Pending interactive branching choices for an active quest instance, if any. */
    public static List<ClientChoiceView> pendingChoices(String instanceKey) {
        if (!available() || instanceKey == null || instanceKey.isEmpty()) {
            return List.of();
        }
        return ClientWorldAffairsData.choicesFor(instanceKey).stream()
                .map(McaQuestsClientApi::choice)
                .toList();
    }

    /** The quest MCA: Quests' marker and tracker are following, if any. */
    public static Optional<ClientQuestView> tracked() {
        return activeQuests().stream().filter(ClientQuestView::tracked).findFirst();
    }

    /** One accepted quest by its key. */
    public static Optional<ClientQuestView> quest(String instanceKey) {
        return activeQuests().stream().filter(view -> view.instanceKey().equals(instanceKey)).findFirst();
    }

    /** Asks the server to follow this quest with MCA: Quests' marker and tracker. */
    public static ClientActionResult track(String instanceKey) {
        if (!available()) {
            return ClientActionResult.refused(Component.translatable("mcaquests.client_api.not_in_world"));
        }
        Optional<QuestLogEntry> entry = entry(instanceKey);
        if (entry.isEmpty()) {
            return ClientActionResult.refused(Component.translatable("mcaquests.client_api.unknown_quest"));
        }
        send(QuestTrackC2SPacket.focus(entry.get().villagerUuid(), entry.get().questId()));
        return ClientActionResult.ok(Component.translatable("mcaquests.client_api.tracking", entry.get().title()));
    }

    /** Asks the server to stop following any quest. */
    public static ClientActionResult untrack() {
        if (!available()) {
            return ClientActionResult.refused(Component.translatable("mcaquests.client_api.not_in_world"));
        }
        send(QuestTrackC2SPacket.none());
        return ClientActionResult.ok(Component.translatable("mcaquests.client_api.untracked"));
    }

    /**
     * Opens MCA: Quests' own log over the current screen, scrolled to and focused on {@code instanceKey} when it
     * names an active quest. Closing the log returns to the screen that was open, so a journal that calls this
     * gets its own screen back.
     */
    public static ClientActionResult openQuestLog(@Nullable String instanceKey) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return ClientActionResult.refused(Component.translatable("mcaquests.client_api.not_in_world"));
        }
        minecraft.setScreen(new QuestLogScreen(minecraft.screen, instanceKey));
        return ClientActionResult.ok(Component.translatable("mcaquests.client_api.opened"));
    }

    // --- conversion --------------------------------------------------------------------------------

    private static Optional<QuestLogEntry> entry(String instanceKey) {
        if (instanceKey == null) {
            return Optional.empty();
        }
        return ClientQuestData.active().stream().filter(e -> e.instanceKey().equals(instanceKey)).findFirst();
    }

    /** The loader's send. */
    private static void send(QuestTrackC2SPacket packet) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(packet);
    }

    /** Rebuilds the views once per revision, never per call. */
    private static synchronized void refresh() {
        Object token = ClientRevision.token();
        if (token == cachedFor) {
            return;
        }
        quests = ClientQuestData.active().stream().map(McaQuestsClientApi::quest).toList();
        archive = ClientJournalData.archive().stream().map(McaQuestsClientApi::archiveLine).toList();
        projects = ClientProjectData.projects().stream().map(McaQuestsClientApi::project).toList();
        opportunities = ClientWorldAffairsData.opportunities().stream().map(McaQuestsClientApi::opportunity).toList();
        chronicle = ClientWorldAffairsData.chronicle().stream().map(McaQuestsClientApi::chronicleEntry).toList();
        cachedFor = token;
    }

    private static ClientQuestView quest(QuestLogEntry e) {
        List<ClientObjectiveView> objectives = new ArrayList<>(e.objectives().size());
        boolean lost = false;
        for (CardObjective o : e.objectives()) {
            ClientObjectiveView.Status status = switch (o.state()) {
                case DONE -> ClientObjectiveView.Status.DONE;
                case UNAVAILABLE -> ClientObjectiveView.Status.UNAVAILABLE;
                case LOST -> ClientObjectiveView.Status.LOST;
                default -> ClientObjectiveView.Status.PENDING;
            };
            lost |= status == ClientObjectiveView.Status.LOST;
            objectives.add(new ClientObjectiveView(o.text(), o.current(), o.required(), status, o.icon(),
                    handover(o.delivery()), o.delivered(), o.available(), o.reason()));
        }
        ClientQuestView.State state = lost ? ClientQuestView.State.TARGET_LOST
                : e.suspended() ? ClientQuestView.State.SUSPENDED
                : e.ready() ? ClientQuestView.State.READY
                : ClientQuestView.State.ACTIVE;
        List<Component> help = new ArrayList<>(e.notes());
        help.addAll(e.townsteadContext());
        return new ClientQuestView(e.instanceKey(), e.questId(), e.villagerUuid(), e.title(), e.description(),
                e.giverName(), e.chainLabel(), state,
                e.suspended() ? e.suspensionReason() : Optional.empty(), e.deadlineGameTime(), help, objectives,
                e.rewards(), e.tracked());
    }

    private static ClientObjectiveView.Handover handover(CardObjective.Delivery delivery) {
        return switch (delivery) {
            case DELIVER_HERE -> ClientObjectiveView.Handover.DELIVER_HERE;
            case DELIVER_BLOCKED -> ClientObjectiveView.Handover.DELIVER_ELSEWHERE;
            case SHOW_HERE -> ClientObjectiveView.Handover.SHOW_HERE;
            case SHOW_BLOCKED -> ClientObjectiveView.Handover.SHOW_ELSEWHERE;
            case SETTLED -> ClientObjectiveView.Handover.DELIVERED;
            case SHOWN -> ClientObjectiveView.Handover.SHOWN;
            default -> ClientObjectiveView.Handover.NONE;
        };
    }

    private static ClientArchiveView archiveLine(JournalArchiveEntry e) {
        return new ClientArchiveView(e.questId().toString(), e.questId(), e.questTitle(), e.count());
    }

    private static ClientProjectView project(ProjectLogEntry e) {
        List<ClientProjectView.Line> lines = new ArrayList<>(e.objectives().size());
        for (ProjectObjectiveLine line : e.objectives()) {
            lines.add(new ClientProjectView.Line(line.label(), line.sharedCurrent(), line.required(),
                    line.yourContribution(), line.status().name().toLowerCase(Locale.ROOT)));
        }
        return new ClientProjectView(e.instanceKey(), e.projectId(), e.title(), e.phaseLabel(), e.scopeLabel(),
                e.pausedReason(), lines);
    }

    private static ClientOpportunityView opportunity(OpportunitySummary s) {
        return new ClientOpportunityView(
                s.opportunityId(), s.circumstanceId(), s.questId(), s.title(), s.contextLine(),
                s.ownership(), s.discoveryChannel(), s.informalInvitation(), s.status(),
                s.dimension(), s.settlementId(), s.settlementName(), s.urgency(), s.expiresTick(),
                s.claimedByMe(), s.claimCount(), s.maxParticipants());
    }

    private static ClientChronicleView chronicleEntry(ChronicleSummary c) {
        return new ClientChronicleView(
                c.recordId(), c.gameTime(), c.dimension(), c.settlementId(), c.settlementName(),
                c.significance(), c.reliability(), c.category(), c.summary(), c.sourceModId());
    }

    private static ClientChoiceView choice(ChoiceEntry c) {
        return new ClientChoiceView(c.choiceId(), c.label(), c.tooltip(), c.available(), c.unavailableReason());
    }
}
