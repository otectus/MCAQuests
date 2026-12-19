package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.McaVillagerSnapshot;
import dev.otectus.mcaquests.compat.TownsteadContentGate;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.profession.ProfessionEligibility;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.leaf.MobCompatCharacterCondition;
import dev.otectus.mcaquests.quest.kingdom.KingdomQuestLifecycle;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.situation.DynamicOfferSource;
import dev.otectus.mcaquests.quest.situation.SituationIds;
import dev.otectus.mcaquests.quest.village.VillageProximity;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * The one place that decides whether a villager may offer a quest to a player right now.
 *
 * <p>This used to be written out three times: the real chain inside {@code QuestManager.eligibleOffers},
 * a hand-maintained copy in {@code passesIndividualFilters} for the debug command, and a partial
 * re-implementation in {@code DynamicOfferSource} for situation offers. The third one was the expensive
 * mistake — situation offers were appended to the pool <em>after</em> the static chain had run, so they
 * skipped cooldowns, repeat rules, the trivially-satisfied check and the content gate entirely. Two of the
 * shipped situations reached players with a family objective and no gate at all because of it.
 *
 * <p>Now there is one chain, and adding a filter to it necessarily applies to every kind of offer.
 *
 * <h2>Order matters</h2>
 *
 * <p>The filters run cheapest-first, and the two most expensive ones run last on purpose:
 * {@link QuestObjective#isTriviallySatisfied} resolves anchors and targets, and
 * {@link QuestObjective#unofferableReason} walks the giver's family tree. Both only ever run on quests
 * that are eligible in every other respect, and both read through the pass's shared
 * {@link McaVillagerSnapshot} so the tree is walked once per relation rather than once per quest.
 */
public final class OfferFilters {

    private OfferFilters() {
    }

    /** Why a quest is not being offered — {@code null} in {@link Result#reason} means it is. */
    public record Result(boolean passes, @Nullable String reason) {

        private static final Result PASS = new Result(true, null);

        static Result pass() {
            return PASS;
        }

        static Result fail(String reason) {
            return new Result(false, reason);
        }
    }

    /**
     * Everything about the giver that every candidate quest in one pass shares, read once.
     *
     * <p>{@code now} is the monotonic game time, which is what cooldowns are keyed on — deliberately not
     * {@code getDayTime()}, which sleeping and {@code /time set} move backwards.
     */
    public record Pass(ServerPlayer player, Entity villager, PlayerQuestData data,
                       @Nullable ResourceLocation profession, boolean adult, int hearts,
                       long now, ProfessionMatchingMode matching, McaVillagerSnapshot snapshot) {

        public static Pass of(ServerPlayer player, Entity villager, PlayerQuestData data) {
            return new Pass(player, villager, data,
                    McaCompat.getProfessionId(villager).orElse(null),
                    McaCompat.isAdult(villager),
                    McaCompat.getHearts(player, villager),
                    ((ServerLevel) player.level()).getGameTime(),
                    McaQuestsConfig.COMMON.professionMatchingMode.get(),
                    new McaVillagerSnapshot(player, villager));
        }

        public UUID villagerUuid() {
            return villager.getUUID();
        }

        /** A context for {@code def} sharing this pass's snapshot, so MCA state is read once per pass. */
        public QuestContext contextFor(QuestDefinition def) {
            return new QuestContext(player, villager, data, def.id(), snapshot);
        }
    }

    /** Whether {@code def} may be offered in this pass. */
    public static boolean passes(Pass pass, QuestDefinition def) {
        return explain(pass, def).passes();
    }

    /**
     * As {@link #passes}, naming the first filter that refused. Drives {@code /mcaquests debug quest},
     * which previously answered from its own copy of the chain and so could disagree with the menu.
     */
    /**
     * Whether {@code def} is already held, at the scope the definition itself implies.
     *
     * <p>A quest with no {@code chain} is one job: offered by several professions or by any villager, it
     * could be accepted from two givers at once and paid twice, because a kill or a craft credits every
     * active copy. So a plain quest is "active" as soon as the player holds it anywhere. A chain stage is
     * a per-villager arc by design ({@code DATAPACK.md}), and keeps the per-giver question.
     */
    public static boolean alreadyActive(PlayerQuestData data, QuestDefinition def, UUID villagerUuid) {
        return def.chain().isEmpty()
                ? data.hasActive(def.id())
                : data.hasActive(def.id(), villagerUuid);
    }

    public static Result explain(Pass pass, QuestDefinition def) {
        UUID villagerUuid = pass.villagerUuid();
        if (!def.enabled()) {
            return Result.fail("DISABLED");
        }
        if (dev.otectus.mcaquests.quest.external.ExternalContracts.isExternalDefinition(def.id())) {
            return Result.fail("EXTERNAL (an external contract's placeholder is never offered)");
        }
        // A situation offer is only ever as live as its situation. Sessions remember a drawn card for up
        // to offerRefreshTicks, so without this a resolved situation stayed on the menu and Accept did
        // nothing at all (1.5.1).
        if (SituationIds.isSyntheticId(def.id()) && !DynamicOfferSource.isStillOpen(pass, def.id())) {
            return Result.fail("SITUATION_CLOSED (the situation this offer came from is over)");
        }
        if (!ProfessionEligibility.matchesGiver(def.giver(), pass.profession(), pass.matching())) {
            return Result.fail("PROFESSION (giver is not one of " + def.giver().professions() + ")");
        }
        Optional<MobCompatBridge.ProxyCharacterInfo> mcInfo =
                MobCompatBridge.characterInfo(pass.snapshot(), pass.villager());
        if (mcInfo.isPresent() && !MobCompatCharacterCondition.isMobCompatTargeted(def)) {
            MobCompatBridge.ProxyCharacterInfo ci = mcInfo.get();
            if (ci.isActiveOutlaw()) {
                return Result.fail("MOBCOMPAT_OUTLAW_EXCLUSIVE (outlaws only offer MobCompat quests)");
            }
            if (!ci.isResidentReleased()
                    && ci.archetype().isSpeciesExclusive()
                    && MobCompatBridge.speciesExclusiveOffersEnabled()) {
                return Result.fail("MOBCOMPAT_SPECIES_EXCLUSIVE (this species only offers MobCompat quests)");
            }
        }
        if (def.giver().adultOnly() && !pass.adult()) {
            return Result.fail("ADULT_ONLY (this villager is not an adult)");
        }
        if (!def.giver().acceptsHearts(pass.hearts())) {
            return Result.fail("HEARTS (" + pass.hearts() + " is outside the giver's band)");
        }
        if (pass.data().hasActive(def.id(), villagerUuid)) {
            return Result.fail("ALREADY_ACTIVE (with this villager)");
        }
        if (alreadyActive(pass.data(), def, villagerUuid)) {
            return Result.fail("ALREADY_ACTIVE (with another villager)");
        }
        if (pass.data().history().onCooldown(def.id(), villagerUuid, pass.now())) {
            return Result.fail("ON_COOLDOWN");
        }
        if (def.repeat().type() == RepeatRule.RepeatType.ONCE
                && QuestManager.onceCompletionCount(pass.data(), def, villagerUuid) != 0) {
            return Result.fail("COMPLETED (once-only, with this villager)");
        }
        if (QuestManager.completedThisPeriod(pass.player(), pass.data(), def, villagerUuid)) {
            return Result.fail("COMPLETED (this "
                    + def.repeat().period().map(p -> p.id()).orElse("period") + ")");
        }
        if (!TownsteadContentGate.allowsQuest(def.id(), def.category(), def.offerGroup())) {
            return Result.fail("CONTENT_DISABLED (a compat.townstead.content switch is off)");
        }
        // A Townstead system this world has switched off (1.8.2): the quest could be accepted and then never
        // advance. Checked every pass, because a world can switch systems while the server runs.
        Optional<dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.Blocker> switchedOff =
                TownsteadFeatureGates.forQuest(def);
        if (switchedOff.isPresent()) {
            return Result.fail("TOWNSTEAD_SYSTEM_OFF (" + switchedOff.get().describe() + ")");
        }
        // A capability lost after the registries loaded (1.8.2) -- Townstead API drift found mid-session. The
        // loader only judged the definition against what was bound when it was parsed.
        Optional<IntegrationRequirements.Unavailable> unbound = IntegrationRequirements.unavailable(def);
        if (unbound.isPresent()) {
            return Result.fail("INTEGRATION_UNAVAILABLE (" + unbound.get().describe() + ")");
        }
        if (!CapitalsQuestRequirements.allowsOffer(def)) {
            return Result.fail("CAPITALS_UNAVAILABLE (required capability or bundled content is disabled)");
        }
        // effectiveConditions() folds chain prerequisites into the condition gate, so a later stage can
        // never be offered before its prerequisites are completed.
        QuestContext context = pass.contextFor(def);
        if (!def.effectiveConditions().map(condition -> condition.test(context)).orElse(true)) {
            return Result.fail("LOCKED (prerequisite or condition unmet)");
        }
        if (!KingdomQuestLifecycle.allowsOffer(def, pass.player(), pass.villager())) {
            return Result.fail("KINGDOM_LIFECYCLE (kingdom, standing, or civic binding unavailable)");
        }
        // An escort is a journey out of, or back to, somewhere. A villager standing in a village asking
        // to be walked home is the case this refuses; the answer is deliberately withheld rather than
        // guessed while the (off-thread) village scan is still running.
        int minFromVillage = McaQuestsConfig.COMMON.minEscortDistanceFromVillage.get();
        if (minFromVillage > 0 && requiresVillageClearance(def)
                && pass.villager().level() instanceof ServerLevel level) {
            switch (VillageProximity.check(level, pass.villager().blockPosition(), minFromVillage)) {
                case NEAR -> {
                    return Result.fail("NEAR_VILLAGE (giver is within " + minFromVillage
                            + " blocks of a village)");
                }
                case UNKNOWN -> {
                    return Result.fail("VILLAGE_CHECK_PENDING (still checking for nearby villages)");
                }
                case FAR -> { }
            }
        }
        // Never offer a quest that is already done. An escort whose villager is standing at the
        // destination, or a reach_location the player is already inside, would otherwise be accepted and
        // handed straight back for the full reward.
        for (int index : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.initialObjectiveIndices(def)) {
            if (JourneyActivation.waiting(def, null, index)) continue;
            QuestObjective objective = def.objectives().get(index);
            if (objective.isTriviallySatisfied(context)) {
                return Result.fail("ALREADY_SATISFIED (" + objective.type().id().getPath() + ")");
            }
        }
        // Last, and most expensive: does the thing this quest names actually exist?
        Optional<String> unofferable = unofferableReason(context, def);
        return unofferable.map(reason -> Result.fail("UNRESOLVABLE_TARGET (" + reason + ")"))
                .orElseGet(Result::pass);
    }

    /** Whether {@code def} is an escort, and so subject to the distance-from-a-village gate. */
    static boolean requiresVillageClearance(QuestDefinition def) {
        return !def.offerShaping().localRoute() && dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                .initialObjectiveIndices(def).stream().anyMatch(i -> def.objectives().get(i) instanceof EscortEntityObjective);
    }

    /**
     * The first objective-level reason this quest names something that cannot be found, if any.
     *
     * <p>Kept separate from {@link #explain} because {@code accept} re-runs exactly this check — the world
     * can change between the menu being built and the player clicking the button, and binding a target
     * that no longer resolves is how a quest ends up sitting in the log forever at 0/1.
     */
    public static Optional<String> unofferableReason(QuestContext context, QuestDefinition def) {
        for (int index : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.initialObjectiveIndices(def)) {
            if (JourneyActivation.waiting(def, null, index)) continue;
            QuestObjective objective = def.objectives().get(index);
            Optional<Component> reason = objective.unofferableReason(context);
            if (reason.isPresent()) {
                return Optional.of(reason.get().getString());
            }
        }
        return Optional.empty();
    }

    /** As {@link #unofferableReason(QuestContext, QuestDefinition)}, as the {@link Component} to show. */
    public static Optional<Component> unofferableComponent(QuestContext context, QuestDefinition def) {
        for (int index : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.initialObjectiveIndices(def)) {
            if (JourneyActivation.waiting(def, null, index)) continue;
            QuestObjective objective = def.objectives().get(index);
            Optional<Component> reason = objective.unofferableReason(context);
            if (reason.isPresent()) {
                return reason;
            }
        }
        return Optional.empty();
    }
}
