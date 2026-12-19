package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpportunityManagerTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation ARCH = ResourceLocation.fromNamespaceAndPath("mcaquests", "shortage_relief");
    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer_wheat_delivery");

    private static QuestOpportunity opportunity(OpportunityOwnership ownership, int maxParticipants) {
        return new QuestOpportunity(
                UUID.randomUUID(), ARCH, UUID.randomUUID(), QUEST,
                "supply", "food_group", ownership, DiscoveryChannel.DIRECT_OFFER,
                false, OpportunityStatus.AVAILABLE, OVERWORLD, OptionalInt.of(3),
                null, UUID.randomUUID(), new BlockPos(12, 64, -8),
                2, 65, 1000L, 1000L, 25000L, maxParticipants);
    }

    @Test
    @DisplayName("personal ownership allows one claim and increments revision")
    void personalOwnershipExclusivity() {
        QuestOpportunity opp = opportunity(OpportunityOwnership.PERSONAL, 1);
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        int initialRev = opp.revision();
        assertTrue(opp.tryClaim(p1, UUID.randomUUID(), 1200L));
        assertEquals(initialRev + 1, opp.revision());
        assertEquals(OpportunityStatus.CLAIMED, opp.status());

        assertFalse(opp.tryClaim(p2, UUID.randomUUID(), 1300L));
        assertFalse(opp.tryClaim(p1, UUID.randomUUID(), 1300L));

        assertTrue(opp.releaseClaim(p1, 1400L));
        assertEquals(OpportunityStatus.AVAILABLE, opp.status());
        assertTrue(opp.tryClaim(p2, UUID.randomUUID(), 1500L));
    }

    @Test
    @DisplayName("shared cooperative ownership caps claimants and survives NBT round-trip")
    void cooperativeOwnershipAndPersistence() {
        QuestOpportunity opp = opportunity(OpportunityOwnership.SHARED_COOPERATIVE, 2);
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();

        assertTrue(opp.tryClaim(p1, UUID.randomUUID(), 100L));
        assertEquals(OpportunityStatus.IN_PROGRESS, opp.status());
        assertTrue(opp.tryClaim(p2, UUID.randomUUID(), 200L));
        assertEquals(OpportunityStatus.CLAIMED, opp.status());
        assertFalse(opp.tryClaim(p3, UUID.randomUUID(), 300L));

        OpportunitySavedData data = new OpportunitySavedData();
        data.put(opp);
        CompoundTag saved = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        OpportunitySavedData reloaded = OpportunitySavedData.load(saved);

        assertEquals(1, reloaded.liveForSettlement(OVERWORLD, 3).size());
        QuestOpportunity loaded = reloaded.get(opp.opportunityId()).orElseThrow();
        assertEquals(2, loaded.claimedByPlayers().size());
        assertTrue(loaded.claimedByPlayers().contains(p1));
        assertTrue(loaded.claimedByPlayers().contains(p2));
    }

    @Test
    @DisplayName("failed acceptance releases only its own claim and bound instance")
    void failedAcceptanceRollbackIsScoped() {
        QuestOpportunity opp = opportunity(OpportunityOwnership.SHARED_COOPERATIVE, 2);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID firstInstance = UUID.randomUUID();
        UUID secondInstance = UUID.randomUUID();
        assertTrue(opp.tryClaim(first, firstInstance, 100L));
        assertTrue(opp.tryClaim(second, secondInstance, 101L));

        assertTrue(opp.releaseClaim(first, firstInstance, 102L));

        assertFalse(opp.claimedByPlayers().contains(first));
        assertFalse(opp.activeQuestInstances().contains(firstInstance));
        assertTrue(opp.claimedByPlayers().contains(second));
        assertTrue(opp.activeQuestInstances().contains(secondInstance));
    }

    @Test
    @DisplayName("terminal pruning removes retired opportunities past retention")
    void pruningRetired() {
        OpportunitySavedData data = new OpportunitySavedData();
        QuestOpportunity oldOpp = opportunity(OpportunityOwnership.PERSONAL, 1);
        oldOpp.transitionStatus(OpportunityStatus.RETIRED, "circumstance_closed", 500L);
        data.put(oldOpp);

        QuestOpportunity freshOpp = opportunity(OpportunityOwnership.PERSONAL, 1);
        freshOpp.transitionStatus(OpportunityStatus.RETIRED, "circumstance_closed", 19000L);
        data.put(freshOpp);

        int removed = data.pruneTerminal(20000L, 5000L);
        assertEquals(1, removed);
        assertTrue(data.get(oldOpp.opportunityId()).isEmpty());
        assertTrue(data.get(freshOpp.opportunityId()).isPresent());
    }
}
