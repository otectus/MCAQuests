package dev.otectus.mcaquests.compat.mobcompat;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.narrative.graph.BranchTransition;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.NarrativeConsequenceSpec;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.graph.TransitionTrigger;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.leaf.MobCompatCharacterCondition;
import dev.otectus.mcaquests.quest.objective.DefendLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendVillagerObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.MobCompatObjectiveDedupe;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.RedeemCharacterObjective;
import dev.otectus.mcaquests.quest.objective.SurrenderMobObjective;
import dev.otectus.mcaquests.quest.reward.XpReward;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests MCA: Mob Compatibility 0.4.0 Surrender and Redemption mechanics: identity tracking,
 * {@link MobCompatCharacterCondition} filtering, UUID deduplication anti-exploit guards,
 * target UUID remapping, {@code allow_non_lethal} objectives, and branching quest graph nodes.
 */
class MobCompatSurrenderRedemptionTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    @BeforeEach
    void enableSurrenderIntegration() {
        MobCompatBridge.setSurrenderIntegrationOverrideForTest(true);
    }

    @AfterEach
    void resetSurrenderIntegration() {
        MobCompatBridge.setSurrenderIntegrationOverrideForTest(null);
    }

    private static MobCompatBridge.ProxyCharacterInfo info(
            UUID uuid, String actorType, String standing, MobCompatArchetype arch,
            String surrenderStage, boolean redeemed, UUID redeemedBy, long redeemedAt) {
        return new MobCompatBridge.ProxyCharacterInfo(
                uuid, uuid, uuid,
                "mcamobcompat:vanilla_outlaws", actorType, standing, "active",
                false, false, redeemed, true, "", arch,
                surrenderStage, redeemed, redeemedBy, redeemedAt);
    }

    @Test
    @DisplayName("ProxyCharacterInfo distinguishes active outlaws, surrendered, retaliating, and redeemed states")
    void proxyCharacterInfoLifecycleStates() {
        UUID actorUuid = UUID.randomUUID();
        UUID playerUuid = UUID.randomUUID();

        MobCompatBridge.ProxyCharacterInfo activeOutlaw = info(
                actorUuid, "minecraft:pillager", "hostile", MobCompatArchetype.PILLAGER,
                "none", false, null, 0L);
        assertTrue(activeOutlaw.isActiveOutlaw());
        assertFalse(activeOutlaw.isSurrendered());
        assertFalse(activeOutlaw.isRetaliating());
        assertFalse(activeOutlaw.isResidentReleased());

        MobCompatBridge.ProxyCharacterInfo surrendered = info(
                actorUuid, "minecraft:pillager", "hostile", MobCompatArchetype.PILLAGER,
                "surrendered", false, null, 0L);
        assertTrue(surrendered.isActiveOutlaw());
        assertTrue(surrendered.isSurrendered());
        assertTrue(surrendered.isSurrenderedOrRetaliating());
        assertFalse(surrendered.isRetaliating());
        assertFalse(surrendered.isResidentReleased());

        MobCompatBridge.ProxyCharacterInfo retaliating = info(
                actorUuid, "minecraft:pillager", "hostile", MobCompatArchetype.PILLAGER,
                "retaliating", false, null, 0L);
        assertTrue(retaliating.isRetaliating());
        assertTrue(retaliating.isSurrenderedOrRetaliating());
        assertFalse(retaliating.isSurrendered());

        MobCompatBridge.ProxyCharacterInfo redeemed = info(
                actorUuid, "minecraft:pillager", "resident", MobCompatArchetype.PILLAGER,
                "none", true, playerUuid, 12345L);
        assertFalse(redeemed.isActiveOutlaw());
        assertTrue(redeemed.isFormerOutlaw());
        assertTrue(redeemed.isResidentReleased());
        assertEquals("mcaquests.mobcompat.role.redeemed.pillager", redeemed.archetype().redeemedRoleKey());
    }

    @Test
    @DisplayName("mobcompat_character filters redeemed status, surrender_stages, and redeemed_by_player safely")
    void characterConditionFiltersRedeemedAndSurrendered() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID charId = UUID.randomUUID();

        String raw = """
                {
                  "type": "mcaquests:mobcompat_character",
                  "archetypes": ["pillager", "witch"],
                  "redeemed": true,
                  "redeemed_by_player": true
                }
                """;
        QuestCondition parsed = ConditionTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(raw))
                .result().orElseThrow();
        MobCompatCharacterCondition cond = assertInstanceOf(MobCompatCharacterCondition.class, parsed);

        MobCompatBridge.ProxyCharacterInfo redeemedByA = info(
                charId, "minecraft:pillager", "resident", MobCompatArchetype.PILLAGER,
                "", true, playerA, 500L);
        MobCompatBridge.ProxyCharacterInfo unredeemed = info(
                charId, "minecraft:pillager", "outlaw", MobCompatArchetype.PILLAGER,
                "", false, null, 0L);

        assertTrue(cond.matches(redeemedByA, playerA));
        assertFalse(cond.matches(redeemedByA, playerB));
        assertFalse(cond.matches(unredeemed, playerA));

        // Outlaw-targeted condition omitting "redeemed" and without "resident" standing must NOT offer on redeemed residents
        MobCompatCharacterCondition outlawOnly = new MobCompatCharacterCondition(
                List.of(), List.of("pillager"), List.of(), List.of(), List.of(), true);
        assertTrue(outlawOnly.matches(unredeemed, playerA));
        assertFalse(outlawOnly.matches(redeemedByA, playerA));

        // Explicit "resident" standing opts back in cleanly
        MobCompatCharacterCondition residentOptIn = new MobCompatCharacterCondition(
                List.of(), List.of("pillager"), List.of(), List.of(), List.of("resident"), true);
        assertTrue(residentOptIn.matches(redeemedByA, playerA));

        // surrender_stages filter
        MobCompatCharacterCondition stageCond = new MobCompatCharacterCondition(
                List.of(), List.of("witch"), List.of(), List.of(), List.of(), true,
                Optional.of(false), List.of("surrendered", "retaliating"), Optional.empty());
        MobCompatBridge.ProxyCharacterInfo calmWitch = info(
                charId, "minecraft:witch", "hostile", MobCompatArchetype.WITCH,
                "surrendered", false, null, 0L);
        MobCompatBridge.ProxyCharacterInfo activeWitch = info(
                charId, "minecraft:witch", "hostile", MobCompatArchetype.WITCH,
                "none", false, null, 0L);
        assertTrue(stageCond.matches(calmWitch, playerA));
        assertFalse(stageCond.matches(activeWitch, playerA));
    }

    @Test
    @DisplayName("MobCompatObjectiveDedupe prevents retaliation replays, kill+surrender double counting, and tx duplicates")
    void antiExploitDeduplicationBlocksDoubleCounting() {
        ObjectiveProgress progress = new ObjectiveProgress();
        UUID canonicalUuid = UUID.randomUUID();
        UUID formerActorUuid = UUID.randomUUID();
        UUID tx1 = UUID.randomUUID();
        UUID tx2 = UUID.randomUUID();

        // 1) Initial surrender claims canonical + actor UUID
        assertTrue(MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, formerActorUuid, null));
        MobCompatObjectiveDedupe.recordResolution(progress, "surrender");

        // 2) Same mob breaks surrender -> retaliates -> surrenders again: rejected
        assertFalse(MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, formerActorUuid, null));

        // 3) Killing or redeeming same actor afterward cannot claim the same elimination/defense objective twice
        assertFalse(MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, null, null));
        assertFalse(MobCompatObjectiveDedupe.tryClaim(progress, null, formerActorUuid, tx1));
        assertEquals(1, MobCompatObjectiveDedupe.resolutionCount(progress, "surrender"));

        // 4) Duplicate transaction ID for a distinct character claim is also blocked
        ObjectiveProgress redeemProgress = new ObjectiveProgress();
        UUID otherChar = UUID.randomUUID();
        assertTrue(MobCompatObjectiveDedupe.tryClaim(redeemProgress, canonicalUuid, formerActorUuid, tx1));
        assertFalse(MobCompatObjectiveDedupe.tryClaim(redeemProgress, otherChar, UUID.randomUUID(), tx1));
        assertTrue(MobCompatObjectiveDedupe.tryClaim(redeemProgress, otherChar, UUID.randomUUID(), tx2));
    }

    @Test
    @DisplayName("remapTargetBindings migrates retired native actor UUIDs to canonical MCA character UUIDs")
    void remapTargetBindingsPreservesIdentityAcrossRedemption() {
        UUID formerActorUuid = UUID.randomUUID();
        UUID canonicalUuid = UUID.randomUUID();
        UUID untouchedUuid = UUID.randomUUID();

        ObjectiveProgress boundToActor = new ObjectiveProgress();
        boundToActor.setTargetUuid(formerActorUuid);
        ObjectiveProgress boundElsewhere = new ObjectiveProgress();
        boundElsewhere.setTargetUuid(untouchedUuid);

        ActiveQuest active = new ActiveQuest(
                ResourceLocation.fromNamespaceAndPath("mcaquests", "test_escort"),
                UUID.randomUUID(),
                Component.literal("Guard"),
                null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                100L,
                List.of(boundToActor, boundElsewhere),
                null,
                null);

        PlayerQuestData data = new PlayerQuestData();
        data.add(active);

        int remapped = MobCompatSurrenderProgress.remapTargetBindings(data, formerActorUuid, canonicalUuid);
        assertEquals(1, remapped);
        assertEquals(canonicalUuid, boundToActor.targetUuid());
        assertEquals(untouchedUuid, boundElsewhere.targetUuid());
    }

    @Test
    @DisplayName("surrender_mob, redeem_character, and allow_non_lethal objectives round-trip cleanly")
    void objectiveCodecsRoundTrip() {
        String surrenderJson = """
                {
                  "type": "mcaquests:surrender_mob",
                  "entity": "minecraft:pillager",
                  "archetypes": ["pillager"],
                  "count": 2,
                  "radius": 24
                }
                """;
        SurrenderMobObjective surrender = assertInstanceOf(SurrenderMobObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(surrenderJson)).result().orElseThrow());
        assertEquals(2, surrender.count());
        assertEquals(List.of("pillager"), surrender.archetypes());
        assertEquals(24, surrender.radius());

        String redeemJson = """
                {
                  "type": "mcaquests:redeem_character",
                  "target": { "entity": "minecraft:witch" },
                  "archetypes": ["witch"],
                  "count": 1,
                  "radius": 40
                }
                """;
        RedeemCharacterObjective redeem = assertInstanceOf(RedeemCharacterObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(redeemJson)).result().orElseThrow());
        assertEquals(1, redeem.count());
        assertEquals(List.of("witch"), redeem.archetypes());
        assertTrue(redeem.target().isPresent());

        KillEntityObjective lethalOnly = assertInstanceOf(KillEntityObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                        { "type": "mcaquests:kill_entity", "entity": "minecraft:pillager", "count": 1, "allow_non_lethal": false }
                        """)).result().orElseThrow());
        assertFalse(lethalOnly.acceptsNonLethal());

        KillEntityObjective nonLethalAllowed = assertInstanceOf(KillEntityObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                        { "type": "mcaquests:kill_entity", "entity": "minecraft:pillager", "count": 1, "allow_non_lethal": true }
                        """)).result().orElseThrow());
        assertTrue(nonLethalAllowed.acceptsNonLethal());

        KillEntityObjective defaultNonLethal = assertInstanceOf(KillEntityObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                        { "type": "mcaquests:kill_entity", "entity": "minecraft:pillager", "count": 1 }
                        """)).result().orElseThrow());
        assertTrue(defaultNonLethal.acceptsNonLethal());

        DefendLocationObjective defLoc = assertInstanceOf(DefendLocationObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                        {
                          "type": "mcaquests:defend_location",
                          "location": { "anchor": "home_village" },
                          "threat": { "entity": "minecraft:pillager" },
                          "radius": 32,
                          "count": 3,
                          "allow_non_lethal": false
                        }
                        """)).result().orElseThrow());
        assertFalse(defLoc.acceptsNonLethal());

        DefendVillagerObjective defVil = assertInstanceOf(DefendVillagerObjective.class,
                ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                        {
                          "type": "mcaquests:defend_villager",
                          "threat": { "entity": "minecraft:witch" },
                          "radius": 24,
                          "count": 2,
                          "allow_non_lethal": true
                        }
                        """)).result().orElseThrow());
        assertTrue(defVil.acceptsNonLethal());
    }

    @Test
    @DisplayName("BranchTransition OBJECTIVE_COMPLETE and QuestGraphNode outcome_rewards/complete_dialogue_key round-trip")
    void branchingGraphExtensionsCodecAndValidation() {
        BranchTransition toSlain = new BranchTransition(
                "slain", "objective_complete", 10, 0L, Optional.empty(), "",
                List.of(new NarrativeConsequenceSpec(0L, "slain", 0, 0, "", 4, "", "flag:slain", "")), 0);
        BranchTransition toMercy = new BranchTransition(
                "mercy", "objective_complete", 5, 0L, Optional.empty(), "", List.of(), 1);
        BranchTransition toRedeemed = new BranchTransition(
                "redeemed", "objective_complete", 10, 0L, Optional.empty(), "", List.of(), 2);

        QuestGraphNode hunt = new QuestGraphNode(
                "hunt", "t.hunt", "s.hunt", "parallel", "any", 0, List.of(0, 1),
                List.of(), List.of(toSlain, toMercy), List.of(), "none", List.of(), List.of(), "");
        QuestGraphNode mercy = new QuestGraphNode(
                "mercy", "t.mercy", "s.mercy", "sequential", "all", 0, List.of(2),
                List.of(new NarrativeChoice("spare", "c.spare", "", Optional.empty(), Optional.empty(),
                        "spared", "partial_success", List.of())),
                List.of(toRedeemed), List.of(), "none", List.of(), List.of(), "");
        QuestGraphNode slain = new QuestGraphNode(
                "slain", "t.slain", "s.slain", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "success", List.of(),
                List.of(new XpReward(50)), "complete_slain");
        QuestGraphNode spared = new QuestGraphNode(
                "spared", "t.spared", "s.spared", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "partial_success", List.of(),
                List.of(new XpReward(40)), "complete_spared");
        QuestGraphNode redeemed = new QuestGraphNode(
                "redeemed", "t.redeemed", "s.redeemed", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "negotiated", List.of(),
                List.of(new XpReward(80)), "complete_redeemed");

        QuestGraphDefinition graph = new QuestGraphDefinition(
                "hunt", List.of(hunt, mercy, slain, spared, redeemed), false);
        assertEquals(List.of(), graph.validate(3));

        var encoded = QuestGraphDefinition.CODEC.encodeStart(JsonOps.INSTANCE, graph).result().orElseThrow();
        QuestGraphDefinition decoded = QuestGraphDefinition.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();

        QuestGraphNode decodedSlain = decoded.node("slain").orElseThrow();
        assertEquals("complete_slain", decodedSlain.completeDialogueKey());
        assertEquals(1, decodedSlain.outcomeRewards().size());
        assertEquals(TransitionTrigger.OBJECTIVE_COMPLETE, decoded.node("hunt").orElseThrow().transitions().get(0).trigger());
        assertEquals(0, decoded.node("hunt").orElseThrow().transitions().get(0).objectiveIndex());
    }
}
