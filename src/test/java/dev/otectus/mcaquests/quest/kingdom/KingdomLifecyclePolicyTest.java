package dev.otectus.mcaquests.quest.kingdom;

import dev.otectus.mcaquests.state.KingdomBindingSnapshot;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KingdomLifecyclePolicyTest {
    @Test
    void reassignmentComparisonIgnoresRevisionButNotPoliticalIdentity() {
        UUID settlement = UUID.randomUUID();
        ResourceLocation dimension = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        KingdomBindingSnapshot accepted = new KingdomBindingSnapshot(settlement,
                ResourceLocation.fromNamespaceAndPath("mcakingdoms", "lunari"), 1L, dimension);
        assertTrue(KingdomQuestLifecycle.samePoliticalContext(accepted,
                new KingdomBindingSnapshot(settlement, accepted.kingdomId(), 99L, dimension)),
                "unrelated settlement edits must not fail an accepted quest");
        assertFalse(KingdomQuestLifecycle.samePoliticalContext(accepted,
                new KingdomBindingSnapshot(settlement, ResourceLocation.fromNamespaceAndPath("mcakingdoms", "madera"),
                        100L, dimension)));
        assertTrue(KingdomQuestLifecycle.compareChange(Optional.of(accepted), Optional.empty())
                        == KingdomQuestLifecycle.ActiveStatus.WAIT,
                "an unloaded giver or temporarily absent optional API must suspend, never cancel");
        assertTrue(KingdomQuestLifecycle.compareChange(Optional.of(accepted), Optional.of(
                        new KingdomBindingSnapshot(settlement,
                                ResourceLocation.fromNamespaceAndPath("mcakingdoms", "madera"), 100L, dimension)))
                        == KingdomQuestLifecycle.ActiveStatus.FAIL_KINGDOM,
                "a positively resolved reassignment must fail an opted-in quest");
    }

    @Test
    void aMergeThatRetiresTheGiversSettlementKeepsTheQuest() {
        UUID retired = UUID.randomUUID();
        UUID survivor = UUID.randomUUID();
        ResourceLocation dimension = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        ResourceLocation serenum = ResourceLocation.fromNamespaceAndPath("mcakingdoms", "serenum");
        KingdomBindingSnapshot accepted = new KingdomBindingSnapshot(retired, serenum, 4L, dimension);
        KingdomBindingSnapshot current = new KingdomBindingSnapshot(survivor, serenum, 9L, dimension);
        UnaryOperator<UUID> merged = id -> id.equals(retired) ? survivor : id;
        assertEquals(KingdomQuestLifecycle.ActiveStatus.ALLOW,
                KingdomQuestLifecycle.compareChange(Optional.of(accepted), Optional.of(current), merged),
                "one village split in two and merged back is the same political context");
        assertEquals(KingdomQuestLifecycle.ActiveStatus.FAIL_KINGDOM,
                KingdomQuestLifecycle.compareChange(Optional.of(accepted), Optional.of(current)),
                "without Kingdoms' resolution the two ids are different settlements");
        assertEquals(KingdomQuestLifecycle.ActiveStatus.FAIL_KINGDOM,
                KingdomQuestLifecycle.compareChange(Optional.of(accepted), Optional.of(new KingdomBindingSnapshot(survivor,
                        ResourceLocation.fromNamespaceAndPath("mcakingdoms", "yew"), 9L, dimension)), merged),
                "a merge into a village of another kingdom is a real change of political context");
        assertEquals(retired, dev.otectus.mcaquests.compat.KingdomIntegration.resolveSettlementId(null, retired),
                "without a running Kingdoms the id is compared as it is");
    }

    @Test
    void boundStandingPersistsTheCapturedSettlementCommunity() {
        KingdomBindingSnapshot captured = new KingdomBindingSnapshot(UUID.randomUUID(),
                ResourceLocation.fromNamespaceAndPath("mcakingdoms", "lunari"), 3L,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                Optional.of(ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether")),
                OptionalInt.of(7));
        KingdomBindingSnapshot restored = KingdomBindingSnapshot.load(captured.save()).orElseThrow();
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"),
                restored.localDimension().orElseThrow());
        assertEquals(7, restored.localVillageId().orElseThrow());
    }
}
