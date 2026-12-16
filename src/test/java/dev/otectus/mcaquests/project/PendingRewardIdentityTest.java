package dev.otectus.mcaquests.project;

import dev.otectus.mcaquests.project.state.PendingReward;
import dev.otectus.mcaquests.project.state.ProjectState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PendingRewardIdentityTest {
    private static final ResourceLocation PROJECT = ResourceLocation.fromNamespaceAndPath("test", "project");
    private static final UUID PLAYER = UUID.randomUUID();

    private static ProjectState state(int village) {
        ProjectState state = new ProjectState(PROJECT, ProjectScope.VILLAGE, "v:" + village,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), BlockPos.ZERO,
                OptionalInt.of(village), 0, 1);
        state.addParticipant(PLAYER);
        state.tryMarkPhaseDistributed(0);
        return state;
    }

    @Test void queuedRewardsKeepTheirVillageAcrossSaveLoad() {
        ProjectState home = state(1);
        ProjectState elsewhere = state(2);
        PendingReward loaded = PendingReward.load(PendingReward.ofPhase(home, 0, 0).save()).orElseThrow();
        assertTrue(loaded.matchesInstance(home, PLAYER));
        assertFalse(loaded.matchesInstance(elsewhere, PLAYER));
    }

    @Test void legacyShapeIsPreservedAndOnlyMatchesActualParticipation() {
        PendingReward legacy = PendingReward.ofPhase(PROJECT, 0, 0);
        assertFalse(legacy.save().contains("instance"));
        assertEquals(legacy, PendingReward.load(legacy.save()).orElseThrow());
        assertTrue(legacy.matchesInstance(state(1), PLAYER));
        assertFalse(legacy.matchesInstance(state(1), UUID.randomUUID()));
    }

    @Test void replacingTheLiveInstanceCannotChangeAnAlreadyBankedPayout() {
        ProjectState original = state(1);
        original.freezeReward(0, 0, 9);
        PendingReward pending = PendingReward.load(PendingReward.ofPhase(original, 0, 0).save()).orElseThrow();
        ProjectState replacement = state(1);
        replacement.freezeReward(0, 0, 99);
        ProjectState saved = ProjectState.load(pending.instanceSnapshot());
        assertEquals(original.key(), replacement.key(), "a reset reuses the same scope key");
        assertEquals(9, saved.frozenReward(0, 0).orElseThrow());
        assertEquals(99, replacement.frozenReward(0, 0).orElseThrow());
    }

    @Test void frozenCurrencyItemAndSkippedSentinelSurviveBankedSnapshotAndReplacement() {
        ProjectState original = state(1);
        original.freezeCurrencyReward(0, 0, 5, Optional.of("minecraft:gold_ingot"));
        original.freezeCurrencyReward(0, 1, 0, Optional.of(""));
        PendingReward bankedFirst = PendingReward.load(PendingReward.ofPhase(original, 0, 0).save()).orElseThrow();
        PendingReward bankedSkipped = PendingReward.load(PendingReward.ofPhase(original, 0, 1).save()).orElseThrow();

        ProjectState replacement = state(1);
        replacement.freezeCurrencyReward(0, 0, 99, Optional.of("minecraft:diamond"));
        replacement.freezeCurrencyReward(0, 1, 12, Optional.of("minecraft:emerald"));

        ProjectState firstSnapshot = ProjectState.load(bankedFirst.instanceSnapshot());
        ProjectState skippedSnapshot = ProjectState.load(bankedSkipped.instanceSnapshot());
        assertEquals(5, firstSnapshot.frozenReward(0, 0).orElseThrow());
        assertEquals(Optional.of("minecraft:gold_ingot"), firstSnapshot.frozenRewardItem(0, 0));
        assertEquals(0, skippedSnapshot.frozenReward(0, 1).orElseThrow());
        assertEquals(Optional.of(""), skippedSnapshot.frozenRewardItem(0, 1));
        assertEquals(Optional.of("minecraft:diamond"), replacement.frozenRewardItem(0, 0));
        assertEquals(Optional.of("minecraft:emerald"), replacement.frozenRewardItem(0, 1));
    }

    @Test void legacyPendingSnapshotWithoutFrozenItemResolvesToEmptyOptional() {
        ProjectState legacy = state(1);
        legacy.freezeReward(0, 0, 7);
        PendingReward pending = PendingReward.load(PendingReward.ofPhase(legacy, 0, 0).save()).orElseThrow();
        ProjectState saved = ProjectState.load(pending.instanceSnapshot());
        assertEquals(7, saved.frozenReward(0, 0).orElseThrow());
        assertEquals(Optional.empty(), saved.frozenRewardItem(0, 0));
    }
}
