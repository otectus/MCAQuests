package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.client.ConversationsUiBridge;
import dev.otectus.mcaquests.client.McaScreenButtons;
import dev.otectus.mcaquests.compat.bountiful.BountifulHookProbe;
import dev.otectus.mcaquests.compat.mapatlases.AtlasHookState;
import dev.otectus.mcaquests.compat.mca.McaDialogueHookProbe;
import dev.otectus.mcaquests.compat.mca.McaGiftHookProbe;
import dev.otectus.mcaquests.event.ConversationCredit;
import dev.otectus.mcaquests.event.QuestEventHandlers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies optional-hook health reporting, single-shot failure caching per provider/version,
 * fallback interact vs native dialogue hook gating, and closed/replaced screen isolation (HV-01 / T2.4).
 */
class OptionalHookIsolationTest {

    @AfterEach
    void resetProbes() {
        McaGiftHookProbe.resetForTest();
        McaDialogueHookProbe.resetForTest();
        BountifulHookProbe.resetForTest();
        AtlasHookState.loadedVersion("");
        AtlasHookState.detectedBranch("");
        AtlasHookState.failedDescriptor("");
        AtlasHookState.failed("atlas hooks not installed");
        AtlasHookState.handFailed("held atlas hook not installed");
        CompatRegistry.get().clearFailureCacheForTest();
        ConversationCredit.clearSessionState();
    }

    @Test
    @DisplayName("hookHealth reports version, failed descriptor, and active fallback for failed or absent hooks (HV-01)")
    void hookHealthReportsDiagnosticsAndFallbacks() {
        McaGiftHookProbe.mcaPresent(true);
        McaGiftHookProbe.loadedVersion("7.7.1");
        McaGiftHookProbe.failedDescriptor("handle(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/String;)Z");
        McaGiftHookProbe.failed("forge.net.conczin.mca.entity.interaction.EntityCommandHandler", "signature mismatch");

        McaDialogueHookProbe.loadedVersion("7.7.1");
        McaDialogueHookProbe.applied("forge.net.conczin.mca.entity.interaction.EntityCommandHandler");

        BountifulHookProbe.loadedVersion("6.0.4");
        BountifulHookProbe.failedDescriptor("tryCashIn(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;)Z");
        BountifulHookProbe.fail("descriptor changed");

        AtlasHookState.loadedVersion("7.9.9");
        AtlasHookState.failedDescriptor("unsupported atlas version 7.9.9");
        AtlasHookState.failed("unsupported atlas version (7.9.9)");

        List<CompatRegistry.HookHealth> rows = CompatRegistry.get().hookHealth();
        CompatRegistry.HookHealth gift = rows.stream()
                .filter(r -> r.providerId().equals("mca") && r.hookId().equals("gift_delivery"))
                .findFirst().orElseThrow();
        assertEquals("FAILED", gift.status());
        assertEquals("7.7.1", gift.loadedVersion());
        assertEquals("quest_menu_deliver", gift.activeFallback());
        assertTrue(gift.failedDescriptor().contains("handle("));
        assertTrue(gift.formatLine().contains("fallback=quest_menu_deliver"));

        CompatRegistry.HookHealth dialogue = rows.stream()
                .filter(r -> r.providerId().equals("mca") && r.hookId().equals("dialogue_signal"))
                .findFirst().orElseThrow();
        assertEquals("APPLIED", dialogue.status());
        assertEquals("none", dialogue.activeFallback());
        assertEquals("", dialogue.failedDescriptor());

        CompatRegistry.HookHealth bountiful = rows.stream()
                .filter(r -> r.providerId().equals("bountiful") && r.hookId().equals("cash_in"))
                .findFirst().orElseThrow();
        assertEquals("FAILED", bountiful.status());
        assertEquals("6.0.4", bountiful.loadedVersion());
        assertEquals("data_only", bountiful.activeFallback());
        assertTrue(bountiful.failedDescriptor().contains("tryCashIn("));

        CompatRegistry.HookHealth atlas = rows.stream()
                .filter(r -> r.providerId().equals("map_atlases") && r.hookId().equals("screen_overlay"))
                .findFirst().orElseThrow();
        assertEquals("DISABLED", atlas.status());
        assertEquals("7.9.9", atlas.loadedVersion());
        assertEquals("vanilla_waypoint_fallback", atlas.activeFallback());
        assertTrue(atlas.failedDescriptor().contains("7.9.9"));
    }

    @Test
    @DisplayName("CompatRegistry caches a single failure report per provider and version (HV-01)")
    void singleFailureReportPerProviderAndVersion() {
        CompatRegistry reg = CompatRegistry.get();
        reg.clearFailureCacheForTest();

        assertTrue(reg.reportFailureOnce("bountiful", "6.0.4", "cash_in descriptor mismatch", null));
        assertFalse(reg.reportFailureOnce("bountiful", "6.0.4", "cash_in descriptor mismatch again", null),
                "duplicate failure for same provider + version must be suppressed");
        assertEquals("cash_in descriptor mismatch",
                reg.cachedFailure("bountiful", "6.0.4").orElse(""));

        assertTrue(reg.reportFailureOnce("bountiful", "6.0.5", "new version failure", null),
                "a different mod version gets its own report slot");
    }

    @Test
    @DisplayName("fallback interact path yields to native dialogue hook and rejects sneaking, held items, or canceled clicks")
    void fallbackInteractAndNativeDialogueGating() {
        assertFalse(ConversationCredit.dialogueHookActive(), "before hook applies, fallback is active");
        assertTrue(QuestEventHandlers.shouldCreditFallbackInteract(false, true, true, false, false, true));
        assertFalse(QuestEventHandlers.shouldCreditFallbackInteract(false, false, true, false, false, true),
                "offhand must not credit");
        assertFalse(QuestEventHandlers.shouldCreditFallbackInteract(false, true, false, false, false, true),
                "non-MCA villager must not credit");
        assertFalse(QuestEventHandlers.shouldCreditFallbackInteract(false, true, true, true, false, true),
                "canceled interact must not credit");
        assertFalse(QuestEventHandlers.shouldCreditFallbackInteract(false, true, true, false, true, true),
                "sneaking opens trading, not conversation");
        assertFalse(QuestEventHandlers.shouldCreditFallbackInteract(false, true, true, false, false, false),
                "held item cannot be proven a conversation in fallback mode");

        McaDialogueHookProbe.applied("forge.net.conczin.mca.entity.interaction.EntityCommandHandler");
        assertTrue(ConversationCredit.dialogueHookActive());
        assertFalse(QuestEventHandlers.shouldCreditFallbackInteract(true, true, true, false, false, true),
                "once native dialogue hook is active, interact fallback must stand down to avoid double credit");
    }

    @Test
    @DisplayName("closed or replaced screens are rejected safely by McaScreenButtons and ConversationsUiBridge")
    void closedOrReplacedScreensRejectedSafely() {
        Object openScreen = new Object();
        Object replacementScreen = new Object();
        assertTrue(McaScreenButtons.isActionableScreen(openScreen, openScreen));
        assertFalse(McaScreenButtons.isActionableScreen(openScreen, null), "closed screen must not fire");
        assertFalse(McaScreenButtons.isActionableScreen(openScreen, replacementScreen),
                "replaced screen must not fire stale button callback");

        UUID villager = UUID.randomUUID();
        UUID otherVillager = UUID.randomUUID();
        assertTrue(ConversationsUiBridge.shouldRestoreReturnScreen(openScreen, villager, villager, true, true));
        assertFalse(ConversationsUiBridge.shouldRestoreReturnScreen(null, villager, villager, true, true),
                "closed/GC'd screen must not be restored");
        assertFalse(ConversationsUiBridge.shouldRestoreReturnScreen(openScreen, villager, otherVillager, true, true),
                "mismatched villager must not restore another villager's screen");
        assertFalse(ConversationsUiBridge.shouldRestoreReturnScreen(openScreen, villager, villager, false, true),
                "disabled return-to-conversation must not restore");
        assertFalse(ConversationsUiBridge.shouldRestoreReturnScreen(openScreen, villager, villager, true, false),
                "dead/unloaded villager must not restore screen");
    }
}
