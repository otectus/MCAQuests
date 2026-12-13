package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.profession.ProfessionEligibility;
import dev.otectus.mcaquests.quest.GiverSpec;
import dev.otectus.mcaquests.quest.OfferSessionService;
import dev.otectus.mcaquests.quest.OfferShaping;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.RepeatRule;
import dev.otectus.mcaquests.quest.TurnInSpec;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for Symptom 1 (accepted active quests surviving a villager's profession change),
 * offline/world-restart ledger propagation, multi-villager/multi-player scoping, older saves, and
 * external-contract preservation.
 */
class ProfessionChangeReconcileTest {

    private static final UUID VILLAGER_ONE = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID VILLAGER_TWO = UUID.fromString("22222222-3333-4444-5555-666666666666");

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation FARMER = ResourceLocation.fromNamespaceAndPath("minecraft", "farmer");
    private static final ResourceLocation CLERIC = ResourceLocation.fromNamespaceAndPath("minecraft", "cleric");
    private static final ResourceLocation NITWIT = ResourceLocation.fromNamespaceAndPath("minecraft", "nitwit");
    private static final ResourceLocation NONE = ResourceLocation.fromNamespaceAndPath("minecraft", "none");

    private static final ResourceLocation ACCEPTED_FARMER = ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer_active");
    private static final ResourceLocation OFFERED_FARMER = ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer_offer");
    private static final ResourceLocation SHARED_QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "shared_quest");
    private static final ResourceLocation GENERIC_QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "generic_quest");
    private static final ResourceLocation ARCHER_QUEST = ResourceLocation.fromNamespaceAndPath("mcaquests", "archer_cull_from_afar");
    private static final ResourceLocation EXTERNAL_ID = ResourceLocation.fromNamespaceAndPath("mcaquests", "external/contract");

    private static final Map<ResourceLocation, QuestDefinition> CATALOGUE = Map.of(
            ACCEPTED_FARMER, quest(ACCEPTED_FARMER, new RepeatRule(RepeatRule.RepeatType.ONCE, 0), FARMER),
            OFFERED_FARMER, quest(OFFERED_FARMER, RepeatRule.DEFAULT, FARMER),
            SHARED_QUEST, quest(SHARED_QUEST, RepeatRule.DEFAULT, FARMER, CLERIC),
            GENERIC_QUEST, quest(GENERIC_QUEST, RepeatRule.DEFAULT),
            ARCHER_QUEST, quest(ARCHER_QUEST, RepeatRule.DEFAULT, ResourceLocation.fromNamespaceAndPath("mca", "archer")),
            EXTERNAL_ID, quest(EXTERNAL_ID, new RepeatRule(RepeatRule.RepeatType.REPEATABLE, 0), NITWIT));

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

    private static ActiveQuest active(ResourceLocation questId, UUID villagerUuid,
                                      ResourceLocation startProf, long startTime, UUID situation) {
        return ActiveQuest.create(questId, villagerUuid, Component.literal("Villager"), startProf,
                OVERWORLD, startTime, 1, null, situation);
    }

    private static OfferSession.Slot slot(ResourceLocation questId) {
        return new OfferSession.Slot(questId, null, Component.literal(questId.getPath()));
    }

    private static void simulateCleanup(PlayerQuestData data, UUID villagerUuid,
                                        ResourceLocation actual, VillagerProfessionsData.Entry entry,
                                        long now) {
        List<ActiveQuest> invalidated = ProfessionEligibility.findInvalidatedQuests(
                data, villagerUuid, actual, entry, now, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        invalidated.forEach(data::remove);
        OfferSessionService.reconcileProfession(
                data, villagerUuid, actual, entry, now, ProfessionMatchingMode.NORMALIZED, RESOLVER);
    }

    @Test
    @DisplayName("accepted quest with progress and unaccepted offer on same villager both clear cleanly with history intact")
    void bothReportedCasesClearWithoutRewardOrPenalty() {
        PlayerQuestData data = new PlayerQuestData();
        // Existing prior completion history and a frozen reward on the held quest.
        data.history().recordCompletion(SHARED_QUEST, VILLAGER_ONE);
        ActiveQuest farmerActive = active(ACCEPTED_FARMER, VILLAGER_ONE, FARMER, 100L, null);
        farmerActive.progress(0).setCount(3);
        farmerActive.freezeReward(0, 25);
        ActiveQuest sharedActive = active(SHARED_QUEST, VILLAGER_ONE, FARMER, 100L, null);
        sharedActive.progress(0).setCount(4);
        ActiveQuest genericActive = active(GENERIC_QUEST, VILLAGER_ONE, FARMER, 100L, null);
        genericActive.progress(0).setCount(2);

        data.add(farmerActive);
        data.add(sharedActive);
        data.add(genericActive);
        data.setTracked(farmerActive);
        data.offers().get(VILLAGER_ONE).redraw(
                List.of(slot(OFFERED_FARMER), slot(SHARED_QUEST)), 100L, 1, 7L);

        // Profession A (farmer) -> B (cleric).
        simulateCleanup(data, VILLAGER_ONE, CLERIC, null, 200L);

        assertFalse(data.hasActive(ACCEPTED_FARMER, VILLAGER_ONE));
        assertTrue(data.hasActive(SHARED_QUEST, VILLAGER_ONE));
        assertEquals(4, sharedActive.progress(0).count(), "shared quest progress stays intact");
        assertTrue(data.hasActive(GENERIC_QUEST, VILLAGER_ONE));
        assertEquals(2, genericActive.progress(0).count(), "generic quest progress stays intact");
        assertTrue(data.trackedQuest().isEmpty(), "tracking on removed quest must clear cleanly");

        // Unaccepted farmer offer left the villager's list while shared offer remained.
        assertEquals(List.of(SHARED_QUEST),
                data.offers().find(VILLAGER_ONE).orElseThrow().slots().stream()
                        .map(OfferSession.Slot::questId).toList());

        // No reward, no completion/failure/abandonment, no ONCE consumption, and prior history stays intact.
        assertEquals(0, data.history().completionCount(ACCEPTED_FARMER));
        assertEquals(0, data.history().outcomeCount(ACCEPTED_FARMER, QuestHistory.Outcome.FAILED));
        assertEquals(0, data.history().outcomeCount(ACCEPTED_FARMER, QuestHistory.Outcome.ABANDONED));
        assertFalse(data.history().onCooldown(ACCEPTED_FARMER, VILLAGER_ONE, 200L));
        assertEquals(1, data.history().completionCountByGiver(SHARED_QUEST, VILLAGER_ONE));

        // Profession loss (cleric -> none): shared now becomes invalid too, while generic stays intact.
        simulateCleanup(data, VILLAGER_ONE, NONE, null, 300L);
        assertFalse(data.hasActive(SHARED_QUEST, VILLAGER_ONE));
        assertTrue(data.hasActive(GENERIC_QUEST, VILLAGER_ONE));
        assertEquals(2, genericActive.progress(0).count());
    }

    @Test
    @DisplayName("two villagers with the same quest id scope cleanup strictly to the villager that changed")
    void twoVillagersOfferingSameQuestIdAreIsolated() {
        PlayerQuestData data = new PlayerQuestData();
        ActiveQuest v1 = active(ACCEPTED_FARMER, VILLAGER_ONE, FARMER, 100L, null);
        v1.progress(0).setCount(2);
        ActiveQuest v2 = active(ACCEPTED_FARMER, VILLAGER_TWO, FARMER, 100L, null);
        v2.progress(0).setCount(5);
        data.add(v1);
        data.add(v2);
        data.offers().get(VILLAGER_ONE).redraw(List.of(slot(OFFERED_FARMER)), 100L, 1, 1L);
        data.offers().get(VILLAGER_TWO).redraw(List.of(slot(OFFERED_FARMER)), 100L, 1, 2L);

        simulateCleanup(data, VILLAGER_ONE, CLERIC, null, 200L);

        assertFalse(data.hasActive(ACCEPTED_FARMER, VILLAGER_ONE));
        assertTrue(data.hasActive(ACCEPTED_FARMER, VILLAGER_TWO));
        assertEquals(5, v2.progress(0).count());
        assertTrue(data.offers().find(VILLAGER_ONE).orElseThrow().slots().isEmpty());
        assertEquals(List.of(OFFERED_FARMER),
                data.offers().find(VILLAGER_TWO).orElseThrow().slots().stream()
                        .map(OfferSession.Slot::questId).toList());
    }

    @Test
    @DisplayName("two players, world restart, offline A -> B -> A, and post-return/situation acceptances work safely")
    void offlinePlayersAndWorldRestartLedger() {
        // Player 1 accepted ACCEPTED_FARMER at tick 100; Player 2 left OFFERED_FARMER unaccepted.
        PlayerQuestData p1 = new PlayerQuestData();
        p1.add(active(ACCEPTED_FARMER, VILLAGER_ONE, FARMER, 100L, null));
        PlayerQuestData p2 = new PlayerQuestData();
        p2.offers().get(VILLAGER_ONE).redraw(List.of(slot(OFFERED_FARMER), slot(GENERIC_QUEST)), 100L, 1, 9L);

        // Villager changed farmer -> cleric at 120, then returned cleric -> farmer at 150, then world restarted.
        VillagerProfessionsData ledger = new VillagerProfessionsData();
        ledger.record(VILLAGER_ONE, FARMER, 50L);
        ledger.record(VILLAGER_ONE, CLERIC, 120L);
        ledger.record(VILLAGER_ONE, FARMER, 150L);
        VillagerProfessionsData reloadedLedger = VillagerProfessionsData.load(
                ledger.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);

        VillagerProfessionsData.Entry entry = reloadedLedger.entryOf(VILLAGER_ONE).orElseThrow();
        simulateCleanup(p1, VILLAGER_ONE, null, entry, 200L);
        simulateCleanup(p2, VILLAGER_ONE, null, entry, 200L);

        assertFalse(p1.hasActive(ACCEPTED_FARMER, VILLAGER_ONE),
                "offline player 1 must lose stale quest even after A -> B -> A and world restart");
        assertEquals(List.of(GENERIC_QUEST),
                p2.offers().find(VILLAGER_ONE).orElseThrow().slots().stream()
                        .map(OfferSession.Slot::questId).toList(),
                "offline player 2 must lose pre-change unaccepted A-only offer after A -> B -> A");

        // Now after returning to A at 150, Player 1 accepts a new copy at tick 210, plus a backdated
        // situation quest (start=50, situationInstance != null) while villager is currently FARMER.
        ActiveQuest fresh = active(ACCEPTED_FARMER, VILLAGER_ONE, FARMER, 210L, null);
        ActiveQuest situation = active(SHARED_QUEST, VILLAGER_ONE, FARMER, 50L, UUID.randomUUID());
        p1.add(fresh);
        p1.add(situation);

        simulateCleanup(p1, VILLAGER_ONE, FARMER, entry, 300L);
        assertTrue(p1.hasActive(ACCEPTED_FARMER, VILLAGER_ONE), "post-return quest must not be wiped");
        assertTrue(p1.hasActive(SHARED_QUEST, VILLAGER_ONE),
                "situation quests with backdated startGameTime must not be wiped by pre-accept history");
    }

    @Test
    @DisplayName("older saves identify the issuer via villager UUID cleanly and fail safe when unloaded")
    void olderSaveIdentificationAndFailSafeWhenUnloaded() throws Exception {
        CompoundTag raw;
        try (InputStream in = ProfessionChangeReconcileTest.class
                .getResourceAsStream("/migration/omit_new_fields.snbt")) {
            assertNotNull(in);
            raw = TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        PlayerQuestData oldSave = new PlayerQuestData();
        oldSave.load(raw);
        ActiveQuest quest = oldSave.active().get(0);
        assertNull(quest.villagerProfession(), "pre-1.5 fixture omits active profession snapshot");
        UUID issuer = quest.villagerUuid();

        // When villager is unloaded and unrecorded: fail safe, keep quest untouched.
        assertTrue(ProfessionEligibility.findInvalidatedQuests(
                oldSave, issuer, null, null, 1000L, ProfessionMatchingMode.NORMALIZED, RESOLVER).isEmpty());

        // When villager is known eligible (mca:archer): keep quest with its progress intact.
        assertTrue(ProfessionEligibility.findInvalidatedQuests(
                oldSave, issuer, ResourceLocation.fromNamespaceAndPath("mca", "archer"), null,
                1000L, ProfessionMatchingMode.NORMALIZED, RESOLVER).isEmpty());

        // When villager is known changed to cleric: identify via issuer UUID, invalidate, keep prior history.
        List<ActiveQuest> invalidated = ProfessionEligibility.findInvalidatedQuests(
                oldSave, issuer, CLERIC, null, 1000L, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        assertEquals(1, invalidated.size());
        invalidated.forEach(oldSave::remove);
        assertEquals(0, oldSave.activeCount());
        assertEquals(1, oldSave.history().completionCount(ARCHER_QUEST),
                "prior completion history in older save must remain preserved");
    }

    @Test
    @DisplayName("external contracts with placeholder nitwit profession are never invalidated by profession changes")
    void externalContractsAreExempt() {
        PlayerQuestData data = new PlayerQuestData();
        QuestDefinition placeholder = CATALOGUE.get(EXTERNAL_ID);
        ActiveQuest ext = active(EXTERNAL_ID, VILLAGER_ONE, FARMER, 100L, null);
        assertTrue(ext.bindExternal("mcakingdoms", "contract-1", placeholder).isPresent());
        assertTrue(ext.isExternal());
        data.add(ext);

        assertFalse(ProfessionEligibility.isEligible(placeholder, CLERIC, ProfessionMatchingMode.NORMALIZED));
        List<ActiveQuest> invalidated = ProfessionEligibility.findInvalidatedQuests(
                data, VILLAGER_ONE, CLERIC, null, 200L, ProfessionMatchingMode.NORMALIZED, RESOLVER);
        assertTrue(invalidated.isEmpty());
    }

    @Test
    @DisplayName("VillagerProfessionsData avoids redundant writes and evicts oldest entry past cap")
    void ledgerIdempotencyAndCapEviction() {
        VillagerProfessionsData ledger = new VillagerProfessionsData();
        assertTrue(ledger.record(VILLAGER_ONE, FARMER, 10L));
        ledger.setDirty(false);
        assertFalse(ledger.record(VILLAGER_ONE, FARMER, 20L), "unchanged profession must not rewrite state");
        assertFalse(ledger.isDirty());

        for (int i = 0; i < VillagerProfessionsData.MAX_ENTRIES + 5; i++) {
            ledger.record(new UUID(1000L, i), FARMER, 100L + i);
        }
        assertEquals(VillagerProfessionsData.MAX_ENTRIES, ledger.size());
        assertTrue(ledger.entryOf(VILLAGER_ONE).isEmpty(), "oldest entry is evicted first");
    }
}
