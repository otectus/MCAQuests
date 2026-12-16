package dev.otectus.mcaquests.narrative.dialogue;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.QuestDialogueHooks;
import dev.otectus.mcaquests.api.narrative.NarrativeApi;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicFact;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicTier;
import dev.otectus.mcaquests.narrative.npc.NpcMemoryEntry;
import dev.otectus.mcaquests.narrative.npc.NpcNarrativeProfile;
import dev.otectus.mcaquests.narrative.npc.NpcProfileSavedData;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Composes structured, knowledge-bounded, role-differentiated narrative dialogue from epistemic facts,
 * active promises, NPC motivations, world circumstances, and datapack dialogue templates (Runecraft §06).
 *
 * <p>Follows the strict 6-step priority order with per-speaker cooldowns:
 * Urgent interaction -> Applicable promise -> Recent shared event -> Ambition -> Known public development -> Ordinary greeting.
 */
public final class NarrativeDialogueComposer {

    public enum DialoguePrioritySlot {
        URGENT_INTERACTION,
        APPLICABLE_PROMISE,
        RECENT_SHARED_EVENT,
        NPC_AMBITION,
        KNOWN_PUBLIC_DEVELOPMENT,
        ORDINARY_GREETING
    }

    public record PrioritizedLine(DialoguePrioritySlot slot, Component line, @Nullable EpistemicTier epistemicTier) {
    }

    private static final java.util.Set<String> KNOWN_ROLES = java.util.Set.of(
            "guard", "artisan", "producer", "merchant", "clergy", "scholar", "resident");
    private static final java.util.Set<String> KNOWN_MOTIVATION_GOALS = java.util.Set.of(
            "seek_apprenticeship",
            "find_steady_trade",
            "craft_masterwork_and_train",
            "secure_harvest_surplus",
            "tend_community_faith",
            "protect_settlement_roads",
            "expand_venture",
            "host_community_gathering",
            "seek_reassurance"
    );
    private static final long DEFAULT_SPEAKER_COOLDOWN_TICKS = 400L;
    private static final Map<String, Long> SPEAKER_COOLDOWN_UNTIL = new LinkedHashMap<>();
    private static boolean bootstrapped;

    private NarrativeDialogueComposer() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        QuestDialogueHooks.addResolver(McaQuests.MOD_ID + ":narrative_context",
                NarrativeDialogueComposer::resolveQuestHookLine);
        NarrativeApi.wireInternalHooks(null, null, null, NarrativeDialogueComposer::onConversationTopic);
    }

    /** Handles external conversation topics pushed by MCA: Conversations 2.0.0. */
    public static void onConversationTopic(ServerPlayer player, UUID npcUuid, String topicKey) {
        if (player == null || npcUuid == null || topicKey == null || topicKey.isBlank() || player.getServer() == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        long now = server.overworld().getGameTime();
        NpcNarrativeProfile profile = NpcProfileSavedData.get(server).getOrCreate(npcUuid);
        profile.recordMemory(new NpcMemoryEntry(now, player.getUUID(), "topic:" + topicKey, 1,
                "mcaquests.dialogue.topic." + topicKey));
        NpcProfileSavedData.get(server).markDirty();
    }

    /**
     * Resolves a speaker's highest-priority contextual line strictly from what they plausibly know
     * ({@link EpistemicLedgerSavedData}), their promises/ambitions, and per-speaker cooldowns.
     */
    public static PrioritizedLine composePrioritized(
            @Nullable MinecraftServer server,
            UUID npcUuid,
            String npcName,
            String settlementId,
            @Nullable UUID playerUuid,
            boolean hasUrgentInteraction,
            @Nullable String urgentLineKey,
            @Nullable String activePromiseKey,
            long nowTick) {
        if (hasUrgentInteraction && urgentLineKey != null && !urgentLineKey.isBlank()) {
            return new PrioritizedLine(DialoguePrioritySlot.URGENT_INTERACTION,
                    Component.translatable(urgentLineKey, npcName), EpistemicTier.DIRECT_WITNESS);
        }
        String cooldownKey = npcUuid + "|" + (playerUuid == null ? "global" : playerUuid);
        Long cdUntil = SPEAKER_COOLDOWN_UNTIL.get(cooldownKey);
        if (cdUntil != null && nowTick < cdUntil) {
            return new PrioritizedLine(DialoguePrioritySlot.ORDINARY_GREETING,
                    Component.translatable("mcaquests.dialogue.narrative.ordinary_greeting", npcName), null);
        }
        SPEAKER_COOLDOWN_UNTIL.put(cooldownKey, nowTick + DEFAULT_SPEAKER_COOLDOWN_TICKS);

        if (activePromiseKey != null && !activePromiseKey.isBlank()) {
            return new PrioritizedLine(DialoguePrioritySlot.APPLICABLE_PROMISE,
                    Component.translatable(activePromiseKey, npcName), EpistemicTier.DIRECT_WITNESS);
        }

        if (server != null) {
            List<EpistemicFact> known = EpistemicLedgerSavedData.get(server)
                    .queryKnownBySpeaker(npcUuid, settlementId, nowTick);
            for (EpistemicFact fact : known) {
                if (fact.tier() == EpistemicTier.DIRECT_WITNESS || fact.tier() == EpistemicTier.ATTRIBUTED_RUMOR) {
                    return new PrioritizedLine(DialoguePrioritySlot.RECENT_SHARED_EVENT,
                            fact.renderSafeAttributionComponent(), fact.tier());
                }
            }
            Optional<NpcNarrativeProfile> profOpt = NpcProfileSavedData.get(server).get(npcUuid);
            if (profOpt.isPresent() && !profOpt.get().motivations().isEmpty()) {
                var goal = profOpt.get().motivations().get(0);
                String goalKey = KNOWN_MOTIVATION_GOALS.contains(goal.goalKey()) ? goal.goalKey() : "generic";
                return new PrioritizedLine(DialoguePrioritySlot.NPC_AMBITION,
                        Component.translatable("mcaquests.npc.motivation." + goalKey), null);
            }
            for (EpistemicFact fact : known) {
                if (fact.tier() == EpistemicTier.PUBLIC_OUTCOME) {
                    return new PrioritizedLine(DialoguePrioritySlot.KNOWN_PUBLIC_DEVELOPMENT,
                            fact.renderSafeAttributionComponent(), EpistemicTier.PUBLIC_OUTCOME);
                }
            }
        }
        return new PrioritizedLine(DialoguePrioritySlot.ORDINARY_GREETING,
                Component.translatable("mcaquests.dialogue.narrative.ordinary_greeting", npcName), null);
    }

    /**
     * Composes a role- and epistemic-scope-appropriate line for {@code ctx}.
     * Unknown facts never leak as established truth; hearsay is framed explicitly as rumor.
     */
    public static Component compose(NarrativeDialogueContext ctx) {
        if (ctx.circumstance() == null || !ctx.knowledgeScope().isKnown()) {
            return Component.translatable("mcaquests.dialogue.narrative.unknown_inquiry");
        }
        Circumstance c = ctx.circumstance();
        String category = c.category().serializedName();

        List<DialogueTemplateDefinition> matches = new ArrayList<>();
        for (DialogueTemplateDefinition tpl : NarrativeDialogueRegistry.all()) {
            if (tpl.matches(category, ctx.speakerRole(), ctx.knowledgeScope())) {
                matches.add(tpl);
            }
        }
        Component core;
        if (!matches.isEmpty()) {
            matches.sort(Comparator.comparingInt(DialogueTemplateDefinition::weight).reversed()
                    .thenComparing(d -> d.id().toString()));
            DialogueTemplateDefinition best = matches.stream()
                    .filter(d -> d.tone().equals(ctx.tone()))
                    .findFirst()
                    .orElse(matches.get(0));
            core = Component.translatable(best.lineKey(),
                    c.typeId().getPath(),
                    ctx.settlementName().isBlank() ? Component.translatable("mcaquests.ui.unknown_settlement") : ctx.settlementName(),
                    ctx.speakerRole());
            if (ctx.knowledgeScope().isUncertain()) {
                return Component.translatable(best.rumorFrameKey(), core);
            }
            return core;
        }

        // Deterministic role-differentiated translatable fallback.
        String role = KNOWN_ROLES.contains(ctx.speakerRole()) ? ctx.speakerRole() : "resident";
        String fallbackKey = "mcaquests.dialogue.narrative.role." + role + "." + category;
        core = Component.translatable(
                fallbackKey,
                ctx.settlementName().isBlank() ? Component.translatable("mcaquests.ui.unknown_settlement") : ctx.settlementName(),
                Component.translatable("mcaquests.circumstance." + c.typeId().getNamespace() + "." + c.typeId().getPath()));
        if (ctx.knowledgeScope().isUncertain()) {
            return Component.translatable("mcaquests.dialogue.narrative.rumor_frame", core);
        }
        return core;
    }

    /**
     * Computes what a speaker villager plausibly knows about a given {@link Circumstance}.
     */
    public static KnowledgeScope inferKnowledgeScope(@Nullable MinecraftServer server,
                                                     Entity villager,
                                                     @Nullable Circumstance circumstance) {
        if (circumstance == null) {
            return KnowledgeScope.UNKNOWN;
        }
        if (circumstance.affectedNpcs().contains(villager.getUUID())) {
            return KnowledgeScope.DIRECT_WITNESS;
        }
        ResourceLocation dim = villager.level().dimension().location();
        OptionalInt homeVillage = McaCompat.getHomeVillageId(villager);
        if (circumstance.settlementId().isPresent() && homeVillage.isPresent()) {
            if (dim.equals(circumstance.dimension())
                    && homeVillage.getAsInt() == circumstance.settlementId().getAsInt()) {
                return circumstance.severity() >= 40
                        ? KnowledgeScope.SETTLEMENT_COMMON
                        : KnowledgeScope.RUMOR_HEARSAY;
            }
            return KnowledgeScope.RUMOR_HEARSAY;
        }
        if (dim.equals(circumstance.dimension())) {
            return KnowledgeScope.RUMOR_HEARSAY;
        }
        return KnowledgeScope.UNKNOWN;
    }

    @Nullable
    private static Component resolveQuestHookLine(ServerPlayer player, @Nullable Entity villager,
                                                  QuestDefinition def, String lifecycleState, Component fallback) {
        if (villager == null || player.getServer() == null) {
            return null;
        }
        if (!QuestDefinition.OFFER.equals(lifecycleState) && !QuestDefinition.IN_PROGRESS.equals(lifecycleState)) {
            return null;
        }
        String circCategory = def.narrativeMetaOrNone().circumstanceCategory();
        if (circCategory.isBlank()) {
            return null;
        }
        MinecraftServer server = player.getServer();
        OptionalInt villageId = McaCompat.getHomeVillageId(villager);
        List<Circumstance> live = villageId.isPresent()
                ? CircumstanceSavedData.get(server).liveForSettlement(villager.level().dimension().location(), villageId.getAsInt())
                : CircumstanceSavedData.get(server).allLive();
        Circumstance relevant = live.stream()
                .filter(c -> c.category().serializedName().equals(circCategory))
                .findFirst()
                .orElse(null);
        if (relevant == null) {
            return null;
        }
        boolean priorHistory = QuestCapabilities.get(player)
                .map(data -> data.history().completionCountByGiver(def.id(), villager.getUUID()) > 0)
                .orElse(false);
        KnowledgeScope scope = inferKnowledgeScope(server, villager, relevant);
        if (!scope.isKnown()) {
            return null;
        }
        String villageNameStr = (villager.level() instanceof ServerLevel sl && villageId.isPresent())
                ? McaCompat.villageName(sl, villageId.getAsInt()).orElse("")
                : "";
        NarrativeDialogueContext ctx = NarrativeDialogueContext.forCircumstance(
                villager.getUUID(),
                McaCompat.getVillagerDisplayName(villager).getString(),
                McaCompat.getProfessionId(villager).orElse(null),
                villageNameStr,
                relevant,
                scope,
                McaCompat.getHearts(player, villager),
                priorHistory);
        return compose(ctx);
    }

    public static void clearCooldownsForTest() {
        SPEAKER_COOLDOWN_UNTIL.clear();
    }
}
