package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Our own payload channel (independent of MCA's "cobalt" network). Registered on the mod bus via
 * {@link RegisterPayloadHandlersEvent}. All quest packets flow through here (spec section 20).
 */
public final class QuestNetwork {

    // Bumped to 21 — 1.9.0, Wayfinder. QuestGuidanceS2CPacket carries a task guide for every active quest and
    // followed project (spatial or not), the guidance mode and the primary task, where 20 carried only the
    // quests that had a place; ActiveGuidance names its accepted copy, objective, verb and role;
    // QuestTrackC2SPacket says AUTO, FOCUS or OFF, an objective key and a project key, where 20 had a quest or
    // nothing; and GuideDetailRequestC2SPacket, GuideDetailS2CPacket, ProgressAckS2CPacket,
    // InspectTargetC2SPacket, InspectResultS2CPacket and QuestHintC2SPacket are new. A 1.8 client would read a
    // task guide as the old destination record, so client and server must match.
    // (20 was 1.8.2. QuestLogEntry carries a stable key for each accepted copy, the giver's request as
    // a description, the reward lines and the sentence a paused quest is paused with, and JournalArchiveEntry
    // carries the quest id it aggregates -- what a journal outside this mod (Townstead's) needs to show a quest
    // and keep it keyed. A 19 client would read the new fields as the start of the next entry, so client and
    // server must match.)
    // (19 was 1.8.1. GuidanceTarget says whether a destination is a horizontal area (a village's
    // build or defence area, whose Y is only a display height), QuestLogEntry carries the rule lines the
    // server applies and whether the quest has an area to outline, ScopeGeometry gains the exact
    // HORIZONTAL_RADIUS shape, and QuestAreaRequestC2SPacket is new. An 18 client would read the new
    // GuidanceTarget field as the start of the next target and the new shape ordinal as nothing it knows,
    // so client and server must match.)
    // (18 was the 1.7.0 reliability update. ProjectObjectiveLine carries a status and expanded
    // help, ProjectCard names its live instance, revision and whether it has a build area,
    // ProjectLogEntry names its instance and why it is paused, and ProjectScopeRequestC2SPacket /
    // ProjectScopeS2CPacket and QuestMenusStaleS2CPacket (a /reload refreshes an open Quests menu) are
    // new. A protocol-17 client would decode each of those as the old shape,
    // so client and server must match.)
    // (17 was item delivery. QuestDeliverC2SPacket is new, CardObjective carries what has been
    // handed over, what the player is carrying, whether this villager may take it and why not,
    // QuestCard names the active copy and its own per-card state, and the menu packet carries the
    // result line. Every one of those is a shape change in a packet a protocol-16 client would decode
    // as the old one: it would read the delivery fields as the start of the next objective and draw
    // nonsense, so client and server must match.)
    // (16 was GuidanceKind gaining INSTRUCTION, a destination that is a line of text and no
    // geometry. The kind's ordinal is on the wire, and an older client would decode the new one as
    // LOCATION and draw a marker on 0,0,0 in a world it is not standing in, so the two must match.)
    // (15 was the NeoForge payload rewrite, carrying the same logical data: the SimpleChannel is gone
    // and every packet is a CustomPacketPayload on a versioned PayloadRegistrar. A registrar-version
    // mismatch (or a client without the mod) cannot join, which is the same hard mismatch the
    // SimpleChannel handshake gave us.)
    // (14 was GuidanceTarget carrying the target entity's bounding-box height, so the marker
    // can anchor its glyph on the body of an entity the client cannot currently see rather than at
    // the transmitted feet position.)
    // (13 was a destination for every quest, not just the marked one. QuestGuidanceS2CPacket
    // now carries a GuidanceSnapshot (one ActiveGuidance per quest, plus the index of the one the
    // marker stands on) rather than a single optional target, GuidanceTarget says whether a position
    // is somebody's last known whereabouts, and QuestLogEntry.TargetHint is gone — it was a second,
    // dimensionless way of saying the same thing and only ever named a villager.)
    // (12 was objective guidance. QuestGuidanceS2CPacket and QuestTrackC2SPacket were new,
    // CardObjective carries an objective's state as an enum rather than a single "unavailable" flag,
    // and QuestLogEntry says which quest the player is following.) (11 was v1.5.0's interface: cards
    // gained per-objective progress, reward preview stacks and a difficulty band; 10 was
    // QuestLogEntry carrying whether a quest is suspended, so the log could say a quest is waiting on
    // a mod that is no longer installed instead of showing a counter that nothing can advance; 9 was
    // per-player quest-target highlighting — HighlightTargetsS2CPacket was new and QuestLogEntry
    // gained the bound target's name and position for the HUD's direction cue.
    // (8 was the journal's View Deeds link (§29.7): JournalVillageEntry gained the village's dimension
    // and id, JournalSyncS2CPacket gained whether MCA: Reputation is canonical, and
    // OpenStandingC2SPacket was new; 7 was v1.1.0: the built-in pack moved to translation keys;
    // 6 was the abandon-from-log packet and a giver UUID on QuestLogEntry; 5 was task M5.1: the FTB
    // editor known-ids sync packet; 4 was v0.8.0: the "village needs help" situation toast packet;
    // 3 was v0.7.0: the reputation tier-up toast and journal request/sync packets; 2 was v0.4.0: the
    // community-project menu/log/contribute packets.)
    // The handshake requires matching client+server (save data is unaffected).
    // Bumped to 22 — 2.0.0: emergent circumstances, opportunities, interactive branching quest choices,
    // chronicle sync and narrative notifications.
    // 25 is 2.0.3: QuestTurnInC2SPacket appends exact active instance UUID, C2SAcceptOpportunityPacket appends
    // expectedRevision, C2SSelectQuestChoicePacket inserts expectedNodeId with bounded wire lengths, and
    // S2CSyncWorldAffairsPacket.OpportunitySummary appends revision, canClaim, and reasonKey.
    // 26 is 2.0.5: SituationToastS2CPacket appends the situation instance UUID and definition id.
    private static final String PROTOCOL_VERSION = "26";

    private QuestNetwork() {
    }

    /** The channel's protocol, for operator diagnostics (1.8.1). */
    public static String protocolVersion() {
        return PROTOCOL_VERSION;
    }

    /**
     * Mod-bus listener; wired up in the {@code McaQuests} constructor. Registering late throws.
     *
     * <p>Every S2C handler is a lambda calling into {@link ClientPayloadHandlers}, never a method
     * reference: a method reference is linked when this method runs, which would resolve the
     * client-only bridge class on a dedicated server. A lambda body defers that to the first
     * invocation, which server-side never happens.
     */
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(McaQuests.MOD_ID).versioned(PROTOCOL_VERSION);

        registrar.playToServer(OpenQuestMenuC2SPacket.TYPE,
                OpenQuestMenuC2SPacket.STREAM_CODEC, OpenQuestMenuC2SPacket::handle);
        registrar.playToServer(QuestDecisionC2SPacket.TYPE,
                QuestDecisionC2SPacket.STREAM_CODEC, QuestDecisionC2SPacket::handle);
        registrar.playToServer(QuestTurnInC2SPacket.TYPE,
                QuestTurnInC2SPacket.STREAM_CODEC, QuestTurnInC2SPacket::handle);
        registrar.playToServer(QuestAbandonC2SPacket.TYPE,
                QuestAbandonC2SPacket.STREAM_CODEC, QuestAbandonC2SPacket::handle);
        registrar.playToClient(QuestMenuDataS2CPacket.TYPE, QuestMenuDataS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleQuestMenuData(payload, context));
        registrar.playToClient(QuestLogSyncS2CPacket.TYPE, QuestLogSyncS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleQuestLogSync(payload, context));
        registrar.playToClient(QuestReadyToastS2CPacket.TYPE, QuestReadyToastS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleQuestReadyToast(payload, context));

        // v0.4.0 — community projects.
        registrar.playToServer(ProjectContributeC2SPacket.TYPE,
                ProjectContributeC2SPacket.STREAM_CODEC, ProjectContributeC2SPacket::handle);
        registrar.playToClient(ProjectMenuDataS2CPacket.TYPE, ProjectMenuDataS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleProjectMenuData(payload, context));
        registrar.playToClient(ProjectLogSyncS2CPacket.TYPE, ProjectLogSyncS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleProjectLogSync(payload, context));
        registrar.playToClient(ProjectPhaseToastS2CPacket.TYPE, ProjectPhaseToastS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleProjectPhaseToast(payload, context));

        // v0.7.0 — progression: tier-up toast + journal request/sync.
        registrar.playToClient(ReputationTierToastS2CPacket.TYPE, ReputationTierToastS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleReputationTierToast(payload, context));
        registrar.playToServer(RequestJournalC2SPacket.TYPE,
                RequestJournalC2SPacket.STREAM_CODEC, RequestJournalC2SPacket::handle);
        registrar.playToClient(JournalSyncS2CPacket.TYPE, JournalSyncS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleJournalSync(payload, context));

        // v0.8.0 — Living Village: situation "needs help" toast.
        registrar.playToClient(SituationToastS2CPacket.TYPE, SituationToastS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleSituationToast(payload, context));

        // Task M5.1 — FTB Quests editor known-ids sync (registered unconditionally; only the send is
        // gated on FTB Quests being loaded + syncFtbqEditorIds, see FtbqEditorIdsSync).
        registrar.playToClient(FtbqEditorIdsS2CPacket.TYPE, FtbqEditorIdsS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleFtbqEditorIds(payload, context));

        // Abandon from the quest log — no villager interaction required, so a quest whose giver is gone
        // is still droppable.
        registrar.playToServer(QuestAbandonFromLogC2SPacket.TYPE,
                QuestAbandonFromLogC2SPacket.STREAM_CODEC, QuestAbandonFromLogC2SPacket::handle);

        // §29.7 — the journal's View Deeds link into MCA: Reputation's standing screen. Registered
        // unconditionally like every packet; the handler no-ops unless Reputation is canonical.
        registrar.playToServer(OpenStandingC2SPacket.TYPE,
                OpenStandingC2SPacket.STREAM_CODEC, OpenStandingC2SPacket::handle);

        // Per-player quest-target highlighting — the glow is drawn client-side for the quest owner only,
        // so one player's markers are never visible to everyone else on the server.
        registrar.playToClient(HighlightTargetsS2CPacket.TYPE, HighlightTargetsS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleHighlightTargets(payload, context));

        // v1.5.0 — objective guidance. The marker the player follows, and which quest they follow.
        registrar.playToClient(QuestGuidanceS2CPacket.TYPE, QuestGuidanceS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleQuestGuidance(payload, context));
        registrar.playToServer(QuestTrackC2SPacket.TYPE,
                QuestTrackC2SPacket.STREAM_CODEC, QuestTrackC2SPacket::handle);

        // v1.6.5 — the Deliver action on a quest card.
        registrar.playToServer(QuestDeliverC2SPacket.TYPE,
                QuestDeliverC2SPacket.STREAM_CODEC, QuestDeliverC2SPacket::handle);

        // v1.7.0 — a project's build area.
        registrar.playToServer(ProjectScopeRequestC2SPacket.TYPE,
                ProjectScopeRequestC2SPacket.STREAM_CODEC, ProjectScopeRequestC2SPacket::handle);
        registrar.playToClient(ProjectScopeS2CPacket.TYPE, ProjectScopeS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleProjectScope(payload, context));
        registrar.playToClient(ExternalMapPointsS2CPacket.TYPE, ExternalMapPointsS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleExternalMapPoints(payload, context));

        // v1.7.0 — a /reload refreshes an open Quests menu.
        registrar.playToClient(QuestMenusStaleS2CPacket.TYPE, QuestMenusStaleS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleQuestMenusStale(payload, context));

        // v1.8.1 — a personal quest's area, answered with ProjectScopeS2CPacket.
        registrar.playToServer(QuestAreaRequestC2SPacket.TYPE,
                QuestAreaRequestC2SPacket.STREAM_CODEC, QuestAreaRequestC2SPacket::handle);

        // v1.9.0 — Wayfinder: detail pages, acknowledgements, the Action Lens and villager directions.
        registrar.playToServer(GuideDetailRequestC2SPacket.TYPE,
                GuideDetailRequestC2SPacket.STREAM_CODEC, GuideDetailRequestC2SPacket::handle);
        registrar.playToClient(GuideDetailS2CPacket.TYPE, GuideDetailS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleGuideDetail(payload, context));
        registrar.playToClient(ProgressAckS2CPacket.TYPE, ProgressAckS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleProgressAck(payload, context));
        registrar.playToServer(InspectTargetC2SPacket.TYPE,
                InspectTargetC2SPacket.STREAM_CODEC, InspectTargetC2SPacket::handle);
        registrar.playToClient(InspectResultS2CPacket.TYPE, InspectResultS2CPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleInspectResult(payload, context));
        registrar.playToServer(QuestHintC2SPacket.TYPE,
                QuestHintC2SPacket.STREAM_CODEC, QuestHintC2SPacket::handle);

        // 2.0.0 — Emergent Narrative & World Affairs (appended, protocol 22).
        registrar.playToClient(S2CSyncWorldAffairsPacket.TYPE, S2CSyncWorldAffairsPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleSyncWorldAffairs(payload, context));
        registrar.playToServer(C2SRequestWorldAffairsPacket.TYPE,
                C2SRequestWorldAffairsPacket.STREAM_CODEC, C2SRequestWorldAffairsPacket::handle);
        registrar.playToServer(C2SAcceptOpportunityPacket.TYPE,
                C2SAcceptOpportunityPacket.STREAM_CODEC, C2SAcceptOpportunityPacket::handle);
        registrar.playToServer(C2SSelectQuestChoicePacket.TYPE,
                C2SSelectQuestChoicePacket.STREAM_CODEC, C2SSelectQuestChoicePacket::handle);
        registrar.playToClient(S2CNarrativeNotificationPacket.TYPE, S2CNarrativeNotificationPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleNarrativeNotification(payload, context));
        registrar.playToClient(S2COpenNoticeBoardPacket.TYPE, S2COpenNoticeBoardPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleOpenNoticeBoard(payload, context));
        registrar.playToClient(S2CReturnSummaryPacket.TYPE, S2CReturnSummaryPacket.STREAM_CODEC,
                (payload, context) -> ClientPayloadHandlers.handleReturnSummary(payload, context));
    }
}
