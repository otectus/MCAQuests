package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.quest.GiverSpec;
import dev.otectus.mcaquests.quest.OfferSessionService;
import dev.otectus.mcaquests.quest.OfferShaping;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.RepeatRule;
import dev.otectus.mcaquests.quest.TurnInSpec;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import dev.otectus.mcaquests.quest.template.ResolvedValue;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for Symptom 2 (stale unaccepted quests in a villager's offer list after a
 * profession change) across A -> B, profession loss, and A -> B -> A lifecycles.
 */
class OfferSessionProfessionChangeTest {

    private static final UUID VILLAGER_ONE = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID VILLAGER_TWO = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

    private static final ResourceLocation FARMER = ResourceLocation.fromNamespaceAndPath("minecraft", "farmer");
    private static final ResourceLocation CLERIC = ResourceLocation.fromNamespaceAndPath("minecraft", "cleric");
    private static final ResourceLocation NONE = ResourceLocation.fromNamespaceAndPath("minecraft", "none");

    private static final ResourceLocation FARMER_ONLY_1 = ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer_harvest");
    private static final ResourceLocation FARMER_ONLY_2 = ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer_once");
    private static final ResourceLocation SHARED_QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "shared_errand");
    private static final ResourceLocation GENERIC_QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "generic_help");

    private static final Map<ResourceLocation, QuestDefinition> CATALOGUE = Map.of(
            FARMER_ONLY_1, quest(FARMER_ONLY_1, RepeatRule.DEFAULT, FARMER),
            FARMER_ONLY_2, quest(FARMER_ONLY_2, new RepeatRule(RepeatRule.RepeatType.ONCE, 0), FARMER),
            SHARED_QUEST, quest(SHARED_QUEST, RepeatRule.DEFAULT, FARMER, CLERIC),
            GENERIC_QUEST, quest(GENERIC_QUEST, RepeatRule.DEFAULT));

    private static final Function<ResourceLocation, Optional<QuestDefinition>> RESOLVER =
            id -> Optional.ofNullable(CATALOGUE.get(id));

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static QuestDefinition quest(ResourceLocation id, RepeatRule repeat, ResourceLocation... professions) {
        GiverSpec giver = professions.length == 0
                ? GiverSpec.ANY
                : new GiverSpec(List.of(professions), true, Integer.MIN_VALUE, Integer.MAX_VALUE);
        return new QuestDefinition(
                id, true, 1, Optional.empty(), Optional.empty(), repeat,
                giver, Map.of(), List.of(), List.of(), TurnInSpec.DEFAULT,
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE, Optional.empty());
    }

    private static OfferSession.Slot slot(ResourceLocation id) {
        return new OfferSession.Slot(id, null, Component.literal("Offer: " + id.getPath()));
    }

    private static OfferSession.Slot frozenSlot(ResourceLocation id, String line, int count) {
        ResolvedTemplate resolved = new ResolvedTemplate(Map.of("count", new ResolvedValue.IntValue(count)));
        return new OfferSession.Slot(id, resolved, Component.literal(line));
    }

    @Test
    @DisplayName("A -> B prunes unaccepted A-only slots and forces fresh redraw when empty")
    void prunesOldProfessionOffersAndTriggersRedraw() {
        PlayerQuestData data = new PlayerQuestData();
        OfferSession session = data.offers().get(VILLAGER_ONE);
        session.redraw(List.of(slot(FARMER_ONLY_1), slot(FARMER_ONLY_2)), 1000L, 1, 10L);

        boolean changed = OfferSessionService.reconcileProfession(
                data, VILLAGER_ONE, CLERIC, null, 1200L, ProfessionMatchingMode.NORMALIZED, RESOLVER);

        assertTrue(changed);
        assertTrue(session.slots().isEmpty());
        assertTrue(session.isStale(1200L, 24000, 1),
                "emptied offer session must become stale so the next open redraws cleanly for profession B");
    }

    @Test
    @DisplayName("shared and generic slots keep their frozen template values and voiced dialogue")
    void preservesSharedAndGenericSlotsIntact() {
        OfferSession.Slot shared = frozenSlot(SHARED_QUEST, "Exact voiced line", 5);
        OfferSession.Slot generic = frozenSlot(GENERIC_QUEST, "Generic voiced line", 3);
        OfferSession session = new OfferSession(VILLAGER_ONE);
        session.redraw(List.of(slot(FARMER_ONLY_1), shared, generic), 1000L, 1, 10L);

        boolean changed = OfferSessionService.reconcileSessionProfession(
                session, CLERIC, null, 1200L, ProfessionMatchingMode.NORMALIZED, RESOLVER);

        assertTrue(changed);
        assertEquals(List.of(SHARED_QUEST, GENERIC_QUEST),
                session.slots().stream().map(OfferSession.Slot::questId).toList());
        OfferSession.Slot keptShared = session.slots().get(0);
        assertNotNull(keptShared.frozenValues());
        assertEquals("5", keptShared.frozenValues().get("count").map(ResolvedValue::plain).orElse(""));
        assertEquals(Component.literal("Exact voiced line"), keptShared.voicedOffer());
        assertFalse(session.isStale(1200L, 24000, 1));

        // Profession loss (minecraft:none): shared becomes ineligible too, generic remains intact.
        boolean lostChanged = OfferSessionService.reconcileSessionProfession(
                session, NONE, null, 1400L, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        assertTrue(lostChanged);
        assertEquals(List.of(GENERIC_QUEST),
                session.slots().stream().map(OfferSession.Slot::questId).toList());
    }

    @Test
    @DisplayName("set-scoped declines for old profession clear on A -> B while timed cooldowns and shared declines stay")
    void declinePruningAndHistoryOnReturn() {
        PlayerQuestData data = new PlayerQuestData();
        OfferSession session = data.offers().get(VILLAGER_ONE);
        session.redraw(List.of(slot(FARMER_ONLY_1), slot(SHARED_QUEST)), 1000L, 1, 10L);
        session.removeSlot(FARMER_ONLY_1);
        session.decline(FARMER_ONLY_1, 1000L, 0); // UNTIL_REFRESH for A-only quest
        session.decline(FARMER_ONLY_2, 1000L, 5000); // explicit timed decline cooldown
        assertTrue(session.hasUntilRefreshRefusals());

        OfferSessionService.reconcileSessionProfession(
                session, CLERIC, null, 1200L, ProfessionMatchingMode.NORMALIZED, RESOLVER);

        assertFalse(session.hasUntilRefreshRefusals(),
                "old-profession UNTIL_REFRESH declines must clear so B never shows a false all-declined message");
        assertFalse(session.isDeclined(FARMER_ONLY_1, 1200L));
        assertTrue(session.isDeclined(FARMER_ONLY_2, 1200L), "timed cooldowns outlive profession changes");

        // Now repeat with an UNTIL_REFRESH decline on a shared quest: it remains declined under B.
        session.redraw(List.of(slot(FARMER_ONLY_1), slot(SHARED_QUEST)), 1300L, 1, 11L);
        session.removeSlot(SHARED_QUEST);
        session.decline(SHARED_QUEST, 1300L, 0);
        OfferSessionService.reconcileSessionProfession(
                session, CLERIC, null, 1400L, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        assertTrue(session.isDeclined(SHARED_QUEST, 1400L));

        // Returning to A still respects QuestHistory cooldowns and ONCE completion limits.
        data.history().recordCompletion(FARMER_ONLY_2, VILLAGER_ONE);
        data.history().setCooldownUntil(FARMER_ONLY_2, VILLAGER_ONE, Long.MAX_VALUE);
        data.history().setCooldownUntil(FARMER_ONLY_1, VILLAGER_ONE, 3000L);
        assertTrue(data.history().onCooldown(FARMER_ONLY_2, VILLAGER_ONE, 2000L));
        assertTrue(data.history().onCooldown(FARMER_ONLY_1, VILLAGER_ONE, 2000L));
        assertFalse(data.history().onCooldown(FARMER_ONLY_1, VILLAGER_ONE, 3001L));
    }

    @Test
    @DisplayName("two villagers offering the same quest id are reconciled independently")
    void twoVillagersAreScopedIndependently() {
        PlayerQuestData data = new PlayerQuestData();
        data.offers().get(VILLAGER_ONE).redraw(List.of(slot(FARMER_ONLY_1)), 1000L, 1, 1L);
        data.offers().get(VILLAGER_TWO).redraw(List.of(slot(FARMER_ONLY_1)), 1000L, 1, 2L);

        boolean changed = OfferSessionService.reconcileProfession(
                data, VILLAGER_ONE, CLERIC, null, 1200L, ProfessionMatchingMode.NORMALIZED, RESOLVER);

        assertTrue(changed);
        assertTrue(data.offers().find(VILLAGER_ONE).orElseThrow().slots().isEmpty());
        assertEquals(List.of(FARMER_ONLY_1),
                data.offers().find(VILLAGER_TWO).orElseThrow().slots().stream()
                        .map(OfferSession.Slot::questId).toList());
    }

    @Test
    @DisplayName("offline A -> B -> A prunes pre-change A offers once without re-pruning freshly refilled A offers")
    void offlineRoundTripUsesWatermark() {
        VillagerProfessionsData ledger = new VillagerProfessionsData();
        ledger.record(VILLAGER_ONE, FARMER, 900L);
        ledger.record(VILLAGER_ONE, CLERIC, 1200L);
        ledger.record(VILLAGER_ONE, FARMER, 1500L);
        VillagerProfessionsData.Entry entry = ledger.entryOf(VILLAGER_ONE).orElseThrow();

        OfferSession session = new OfferSession(VILLAGER_ONE);
        session.redraw(List.of(slot(FARMER_ONLY_1), slot(SHARED_QUEST)), 1000L, 1, 10L);

        // First open after villager cycled A -> B -> A while offline: pre-change A-only slot is pruned,
        // shared slot keeps the session alive, and watermark advances to 1500.
        boolean firstPruned = OfferSessionService.reconcileSessionProfession(
                session, FARMER, entry, 2000L, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        assertTrue(firstPruned);
        assertEquals(List.of(SHARED_QUEST),
                session.slots().stream().map(OfferSession.Slot::questId).toList());
        assertEquals(1500L, session.professionReconciledAt());

        // Simulate revalidate filling slot 1 with a fresh A quest after returning to A, then round-trip NBT.
        session.slots().add(slot(FARMER_ONLY_2));
        OfferSession reloaded = OfferSession.load(session.save());
        assertEquals(1500L, reloaded.professionReconciledAt());

        // Reopening later must NOT re-prune the newly drawn A-only offer on account of the earlier trip through B.
        boolean secondPruned = OfferSessionService.reconcileSessionProfession(
                reloaded, FARMER, entry, 2100L, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        assertFalse(secondPruned);
        assertEquals(List.of(SHARED_QUEST, FARMER_ONLY_2),
                reloaded.slots().stream().map(OfferSession.Slot::questId).toList());
    }
}
