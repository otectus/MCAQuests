package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.quest.condition.HistoryScope;
import dev.otectus.mcaquests.quest.condition.leaf.HeartsCondition;
import dev.otectus.mcaquests.quest.condition.leaf.KnowledgeFlagCondition;
import dev.otectus.mcaquests.quest.condition.leaf.QuestCompletedCondition;
import dev.otectus.mcaquests.quest.objective.DeliveryDestination;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.reward.HeartsReward;
import dev.otectus.mcaquests.quest.reward.XpReward;
import dev.otectus.mcaquests.quest.target.EntityTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies unified opportunity eligibility, giverless vs actor-bound classification, deterministic
 * villager offer tie-breaking, and legacy placeholder issuer recovery (HIGH-03, HIGH-04, HIGH-05, MED-04).
 */
class OpportunityEligibilityTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static QuestDefinition def(ResourceLocation id, GiverSpec giver, TurnInSpec turnIn,
                                       List<dev.otectus.mcaquests.quest.objective.QuestObjective> objectives,
                                       List<dev.otectus.mcaquests.quest.reward.QuestReward> rewards,
                                       Optional<dev.otectus.mcaquests.quest.condition.QuestCondition> condition) {
        return new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(), RepeatRule.DEFAULT,
                giver, Map.of(), objectives, rewards, turnIn, condition,
                Optional.empty(), Optional.empty(), Optional.empty(), OfferShaping.NONE,
                QuestReputationBlock.NONE);
    }

    @Test
    @DisplayName("requiresIssuer distinguishes strictly self-contained giverless quests from actor-bound ones (HIGH-04)")
    void requiresIssuerClassification() {
        GiverSpec openGiver = new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE);
        KillEntityObjective killZombie = new KillEntityObjective(
                new EntityTarget(Optional.of(EntityType.ZOMBIE), Optional.empty()), 5);

        QuestDefinition selfContained = def(
                ResourceLocation.fromNamespaceAndPath("test", "self_contained"),
                openGiver,
                new TurnInSpec(TurnInMode.SELF_COMPLETE, List.of()),
                List.of(killZombie),
                List.of(new XpReward(50)),
                Optional.of(new KnowledgeFlagCondition("scout_note")));
        assertFalse(OpportunityEligibility.requiresIssuer(selfContained),
                "self-complete kill quest with global/player-only condition and XP reward is giverless");

        QuestDefinition originalGiverTurnIn = def(
                ResourceLocation.fromNamespaceAndPath("test", "orig_giver"),
                openGiver,
                new TurnInSpec(TurnInMode.ORIGINAL_GIVER, List.of()),
                List.of(killZombie),
                List.of(new XpReward(50)),
                Optional.empty());
        assertTrue(OpportunityEligibility.requiresIssuer(originalGiverTurnIn),
                "ORIGINAL_GIVER turn-in strictly requires a real MCA issuer");

        QuestDefinition farmerGiver = def(
                ResourceLocation.fromNamespaceAndPath("test", "farmer_req"),
                new GiverSpec(List.of(ResourceLocation.fromNamespaceAndPath("minecraft", "farmer")), true, Integer.MIN_VALUE, Integer.MAX_VALUE),
                new TurnInSpec(TurnInMode.SELF_COMPLETE, List.of()),
                List.of(killZombie),
                List.of(new XpReward(50)),
                Optional.empty());
        assertTrue(OpportunityEligibility.requiresIssuer(farmerGiver),
                "giver profession restriction strictly requires a real MCA issuer");

        QuestDefinition heartsReward = def(
                ResourceLocation.fromNamespaceAndPath("test", "hearts_req"),
                openGiver,
                new TurnInSpec(TurnInMode.SELF_COMPLETE, List.of()),
                List.of(killZombie),
                List.of(new HeartsReward(5)),
                Optional.empty());
        assertTrue(OpportunityEligibility.requiresIssuer(heartsReward),
                "HeartsReward requires a real MCA villager");

        QuestDefinition transferDelivery = def(
                ResourceLocation.fromNamespaceAndPath("test", "transfer_del"),
                openGiver,
                new TurnInSpec(TurnInMode.SELF_COMPLETE, List.of()),
                List.of(new ItemDeliveryObjective(Items.WHEAT, 8, true,
                        new DeliveryDestination(DeliveryDestination.Kind.TOWNSTEAD_VILLAGER_INVENTORY,
                                dev.otectus.mcaquests.compat.TownsteadTarget.GIVER))),
                List.of(new XpReward(20)),
                Optional.empty());
        assertTrue(OpportunityEligibility.requiresIssuer(transferDelivery),
                "transfer delivery to villager inventory requires a real issuer");

        assertTrue(OpportunityEligibility.requiresActorCondition(new HeartsCondition(Optional.of(10), Optional.empty())));
        assertTrue(OpportunityEligibility.requiresActorCondition(
                new QuestCompletedCondition(ResourceLocation.fromNamespaceAndPath("test", "a"), HistoryScope.GIVER)));
        assertFalse(OpportunityEligibility.requiresActorCondition(
                new QuestCompletedCondition(ResourceLocation.fromNamespaceAndPath("test", "a"), HistoryScope.GLOBAL)));
    }

    @Test
    @DisplayName("villagerOfferComparator prefers assigned villager, then priority, oldest creation, then UUID (HIGH-05)")
    void villagerOfferComparatorOrder() {
        UUID villager = UUID.randomUUID();
        UUID idA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID idB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        ResourceLocation dim = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        ResourceLocation q = ResourceLocation.fromNamespaceAndPath("test", "q");

        QuestOpportunity unassignedHigh = new QuestOpportunity(
                idA, ResourceLocation.fromNamespaceAndPath("test", "arch"), UUID.randomUUID(), q, "a", "",
                OpportunityOwnership.PERSONAL, DiscoveryChannel.DIRECT_OFFER, false, OpportunityStatus.AVAILABLE,
                dim, OptionalInt.of(1), null, null, BlockPos.ZERO, 100, 50, 10L, 10L, 1000L, 1);
        QuestOpportunity assignedLow = new QuestOpportunity(
                idB, ResourceLocation.fromNamespaceAndPath("test", "arch"), UUID.randomUUID(), q, "b", "",
                OpportunityOwnership.PERSONAL, DiscoveryChannel.DIRECT_OFFER, false, OpportunityStatus.AVAILABLE,
                dim, OptionalInt.of(1), null, villager, BlockPos.ZERO, 1, 50, 200L, 200L, 1000L, 1);
        QuestOpportunity unassignedOlder = new QuestOpportunity(
                idB, ResourceLocation.fromNamespaceAndPath("test", "arch"), UUID.randomUUID(), q, "c", "",
                OpportunityOwnership.PERSONAL, DiscoveryChannel.DIRECT_OFFER, false, OpportunityStatus.AVAILABLE,
                dim, OptionalInt.of(1), null, null, BlockPos.ZERO, 100, 50, 5L, 5L, 1000L, 1);

        List<QuestOpportunity> list = new ArrayList<>(List.of(unassignedHigh, assignedLow, unassignedOlder));
        list.sort(OpportunityEligibility.villagerOfferComparator(villager));
        assertEquals(assignedLow, list.get(0), "explicitly assigned villager wins over unassigned settlement row");
        assertEquals(unassignedOlder, list.get(1), "equal priority prefers older creation tick");
        assertEquals(unassignedHigh, list.get(2));
    }

    @Test
    @DisplayName("legacy player-UUID placeholder board copy detects and cleanly rebinds without losing frozen rolls")
    void legacyPlaceholderBoardCopyRebindsCleanly() {
        UUID playerId = UUID.randomUUID();
        UUID realNpc = UUID.randomUUID();
        ActiveQuest legacy = new ActiveQuest(ResourceLocation.fromNamespaceAndPath("test", "wheat"),
                playerId, Component.literal("Board"), null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 100L, List.of(), null, null);
        legacy.setOpportunityId(UUID.randomUUID());
        legacy.freezeReward(0, 18);

        assertTrue(legacy.hasLegacyPlaceholderIssuer(playerId));
        assertFalse(legacy.isBoardGiverless());
        assertTrue(legacy.rebindLegacyBoardIssuer(realNpc, Component.literal("Anna"),
                ResourceLocation.fromNamespaceAndPath("minecraft", "farmer")));
        assertFalse(legacy.hasLegacyPlaceholderIssuer(playerId));
        assertEquals(realNpc, legacy.villagerUuid());
        assertEquals("Anna", legacy.villagerName().getString());
        assertEquals(OptionalInt.of(18), legacy.frozenReward(0), "rebind must preserve frozen rolls");
        assertEquals(100L, legacy.startGameTime(), "rebind must preserve original timestamp");
    }

    @Test
    @DisplayName("EXPLORATION discovery channel is excluded from the Opportunities board (HIGH-03)")
    void explorationExcludedFromBoard() {
        assertFalse(DiscoveryChannel.EXPLORATION.surfacesInOpportunitiesBoard());
        assertTrue(DiscoveryChannel.NOTICEBOARD.surfacesInOpportunitiesBoard());
        assertTrue(DiscoveryChannel.DIRECT_OFFER.surfacesInOpportunitiesBoard());
    }
}
