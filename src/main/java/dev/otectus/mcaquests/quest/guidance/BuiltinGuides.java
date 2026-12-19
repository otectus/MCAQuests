package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideContext;
import dev.otectus.mcaquests.api.guide.GuideProfile;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.api.guide.ObjectiveGuideProvider;
import dev.otectus.mcaquests.api.guide.ObservationQuality;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import dev.otectus.mcaquests.api.guide.ProgressUnit;
import dev.otectus.mcaquests.api.guide.TargetRole;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.event.QuestWorkFeedback;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.objective.AreaObjective;
import dev.otectus.mcaquests.quest.objective.BountifulBountiesObjective;
import dev.otectus.mcaquests.quest.objective.BreakBlockObjective;
import dev.otectus.mcaquests.quest.objective.BreedAnimalsObjective;
import dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.CureVillagerObjective;
import dev.otectus.mcaquests.quest.objective.DefendLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendVillagerObjective;
import dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective;
import dev.otectus.mcaquests.quest.objective.EnterStructureObjective;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.FindMissingRelativeObjective;
import dev.otectus.mcaquests.quest.objective.FishItemObjective;
import dev.otectus.mcaquests.quest.objective.FtbqCompleteQuestObjective;
import dev.otectus.mcaquests.quest.objective.HealEntityObjective;
import dev.otectus.mcaquests.quest.objective.InteractBlockObjective;
import dev.otectus.mcaquests.quest.objective.InventoryTransfer;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.ObtainItemObjective;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.ProtectEntityObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjectiveType;
import dev.otectus.mcaquests.quest.objective.ReachLocationObjective;
import dev.otectus.mcaquests.quest.objective.RedeemCharacterObjective;
import dev.otectus.mcaquests.quest.objective.SleepOrRestObjective;
import dev.otectus.mcaquests.quest.objective.SurrenderMobObjective;
import dev.otectus.mcaquests.quest.objective.TalkToProfessionObjective;
import dev.otectus.mcaquests.quest.objective.TameAnimalObjective;
import dev.otectus.mcaquests.quest.objective.TradeWithVillagerObjective;
import dev.otectus.mcaquests.quest.objective.UseItemObjective;
import dev.otectus.mcaquests.quest.objective.VisitBiomeObjective;
import dev.otectus.mcaquests.quest.objective.VisitDimensionObjective;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.KnownPlaces;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The guides for the objective types MCA: Quests ships, apart from the Townstead ones
 * ({@link TownsteadGuides}).
 *
 * <p>Each provider states the rule the objective's own code applies, in the player's words: which
 * event earns credit, what does not, whether the number can fall. The statements were written against
 * the handlers in {@code QuestProgressEvents} and each objective's own poll, and
 * {@code BuiltinGuideProfileTest} holds every registered type to having one.
 *
 * <p>Nothing here grants, binds or moves anything. Where a guide needs to know where an escort stands
 * or whether a journey has begun, it reads what the objective's poll already recorded.
 */
public final class BuiltinGuides {

    private static volatile boolean registered;

    private BuiltinGuides() {
    }

    /** Registers the built-in providers once. Safe to call from anywhere, any number of times. */
    public static void bootstrap() {
        if (registered) {
            return;
        }
        synchronized (BuiltinGuides.class) {
            if (registered) {
                return;
            }
            registerAll();
            TownsteadGuides.registerAll();
            registered = true;
        }
    }

    /** The live half of a provider. */
    @FunctionalInterface
    interface Live<T extends QuestObjective> {
        void enrich(GuideContext context, T objective, ObjectiveGuide.Builder guide);
    }

    static <T extends QuestObjective> void reg(QuestObjectiveType<T> type, Function<T, GuideProfile> profile) {
        reg(type, profile, (context, objective, guide) -> { });
    }

    static <T extends QuestObjective> void reg(QuestObjectiveType<T> type, Function<T, GuideProfile> profile,
                                               Live<T> live) {
        ObjectiveGuides.register(type, new ObjectiveGuideProvider<T>() {
            @Override
            public GuideProfile profile(T objective) {
                return profile.apply(objective);
            }

            @Override
            public void enrich(GuideContext context, T objective, ObjectiveGuide.Builder guide) {
                live.enrich(context, objective, guide);
            }
        });
    }

    static Component t(String key, Object... args) {
        return Component.translatable(key, args);
    }

    private static void registerAll() {
        // ---------------------------------------------------------------- materials and commerce
        reg(ObjectiveTypes.ITEM_DELIVERY, o -> {
            boolean proof = proofOnly(o);
            return GuideProfile.anywhere(proof ? GuideVerb.SHOW : GuideVerb.DELIVER, ProgressUnit.ITEMS,
                    ProgressKind.POSSESSION,
                    t(proof ? "mcaquests.guide.item_delivery.how.show" : "mcaquests.guide.item_delivery.how",
                            o.count(), o.item().getDescription()),
                    t(proof ? "mcaquests.guide.counts.shown" : "mcaquests.guide.counts.handed_over"),
                    t("mcaquests.guide.counts.exact_item", o.item().getDescription()),
                    t("mcaquests.rule.hand_in"));
        }, BuiltinGuides::itemDelivery);

        reg(ObjectiveTypes.DELIVER_TO_VILLAGER, o -> {
            boolean proof = DeliveryLedger.isProofOnly(o);
            return GuideProfile.at(proof ? GuideVerb.SHOW : GuideVerb.DELIVER, ProgressUnit.ITEMS,
                    proof ? ProgressKind.ONCE : ProgressKind.ACCUMULATED,
                    t(proof ? "mcaquests.guide.deliver_to_villager.how.show" : "mcaquests.guide.deliver_to_villager.how",
                            o.itemCount(), o.item().describe(), o.recipient().describe()),
                    t(proof ? "mcaquests.guide.counts.shown" : "mcaquests.guide.counts.handed_over"),
                    t("mcaquests.guide.deliver_to_villager.counts.recipient"),
                    t("mcaquests.rule.hand_in"));
        }, BuiltinGuides::deliverToVillager);

        reg(ObjectiveTypes.OBTAIN_ITEM, o -> GuideProfile.anywhere(GuideVerb.GATHER, ProgressUnit.ITEMS,
                ProgressKind.POSSESSION,
                t("mcaquests.guide.obtain_item.how", o.count(), o.target().describe()),
                t("mcaquests.guide.obtain_item.counts"),
                t("mcaquests.rule.possession")),
                (context, o, guide) -> {
                    suggestedSource(guide, o.source());
                    guide.supply(t("mcaquests.guide.supply.carrying", guide.current(), guide.required()));
                });

        reg(ObjectiveTypes.CRAFT_ITEM, o -> GuideProfile.anywhere(GuideVerb.CRAFT, ProgressUnit.ITEMS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.craft_item.how", o.count(), o.target().describe()),
                t("mcaquests.guide.craft_item.counts"),
                t("mcaquests.guide.craft_item.counts.station")),
                (context, o, guide) -> {
                    suggestedSource(guide, o.source());
                    if (context.detail()) {
                        RecipeHelp.lines(context.level(), o.target(), 2).forEach(guide::supply);
                    }
                });

        reg(ObjectiveTypes.FISH_ITEM, o -> GuideProfile.anywhere(GuideVerb.FISH, ProgressUnit.ITEMS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.fish_item.how", o.count(), o.target().describe()),
                t("mcaquests.guide.fish_item.counts"),
                t("mcaquests.guide.counts.chance")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.USE_ITEM, o -> GuideProfile.anywhere(GuideVerb.USE, ProgressUnit.STEPS,
                ProgressKind.ACCUMULATED,
                t(o.requireSuccess() ? "mcaquests.guide.use_item.how.finish" : "mcaquests.guide.use_item.how",
                        DisplayNames.name(o.item()), o.count()),
                t(o.requireSuccess() ? "mcaquests.guide.use_item.counts.finish" : "mcaquests.guide.use_item.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.INTERACT_BLOCK, o -> GuideProfile.at(GuideVerb.INTERACT, ProgressUnit.BLOCKS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.interact_block.how", blockName(o), o.count()),
                t("mcaquests.guide.interact_block.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.BREAK_BLOCK, o -> GuideProfile.anywhere(GuideVerb.BREAK, ProgressUnit.BLOCKS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.break_block.how", o.count(), o.target().describe()),
                t("mcaquests.guide.break_block.counts"),
                t("mcaquests.guide.break_block.counts.block")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.PLACE_BLOCK, o -> GuideProfile.anywhere(GuideVerb.PLACE, ProgressUnit.PLACEMENTS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.place_block.how", o.count(), o.target().describe()),
                t("mcaquests.guide.place_block.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.TRADE_WITH_VILLAGER, o -> GuideProfile.at(GuideVerb.TRADE, ProgressUnit.TRADES,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.trade_with_villager.how", o.count(), tradePartner(o)),
                t("mcaquests.guide.trade_with_villager.counts")));

        reg(ObjectiveTypes.BOUNTIFUL_BOUNTIES, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.bountiful_bounties.counts"));
            o.minRarity().ifPresent(rarity -> counts.add(t("mcaquests.guide.bountiful_bounties.counts.rarity",
                    t(rarity.translationKey()))));
            return new GuideProfile(GuideVerb.DO, ProgressUnit.BOUNTIES, ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.bountiful_bounties.how", o.count()), counts, true);
        }, (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.WORKSTATION_CRAFT, o -> GuideProfile.anywhere(GuideVerb.CRAFT, ProgressUnit.ITEMS,
                ProgressKind.ACCUMULATED, o.describe(), t("mcaquests.guide.workstation_craft.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.FTBQ_COMPLETE_QUEST, o -> GuideProfile.anywhere(GuideVerb.DO, ProgressUnit.STEPS,
                ProgressKind.ONCE,
                t("mcaquests.guide.ftbq_complete_quest.how", o.describe()),
                t("mcaquests.guide.ftbq_complete_quest.counts")));

        reg(ObjectiveTypes.PROFESSION_COMMISSION, o -> GuideProfile.anywhere(
                o.consume() ? GuideVerb.DELIVER : GuideVerb.CRAFT,
                ProgressUnit.ITEMS,
                ProgressKind.POSSESSION,
                t("mcaquests.guide.profession_commission.how", o.count(), o.target().describe()),
                t("mcaquests.guide.profession_commission.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.INVESTIGATE_CLUE, o -> GuideProfile.at(
                GuideVerb.TALK, ProgressUnit.CLUES, ProgressKind.ACCUMULATED,
                t("mcaquests.guide.investigate_clue.how", o.count(), o.clueTag()),
                t("mcaquests.guide.investigate_clue.counts")));

        reg(ObjectiveTypes.SOCIAL_ACTIVITY, o -> GuideProfile.at(
                GuideVerb.TALK, ProgressUnit.CONVERSATIONS, ProgressKind.ACCUMULATED,
                t("mcaquests.guide.social_activity.how", o.count(), o.activityTag()),
                t("mcaquests.guide.social_activity.counts")));

        reg(ObjectiveTypes.NEGOTIATE_AGREEMENT, o -> GuideProfile.at(
                GuideVerb.TALK, ProgressUnit.CONVERSATIONS, ProgressKind.ACCUMULATED,
                t("mcaquests.guide.negotiate_agreement.how", o.topicTag(), o.counterparty().describe()),
                t("mcaquests.guide.negotiate_agreement.counts")));

        reg(ObjectiveTypes.CRAFT_COMMISSION, o -> GuideProfile.anywhere(
                o.consume() ? GuideVerb.DELIVER : GuideVerb.CRAFT,
                ProgressUnit.ITEMS,
                ProgressKind.POSSESSION,
                t("mcaquests.guide.craft_commission.how", o.count(), o.target().describe()),
                t("mcaquests.guide.craft_commission.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.INSTALL_AT_SITE, o -> GuideProfile.at(GuideVerb.BUILD, ProgressUnit.PLACEMENTS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.install_at_site.how", o.count(), o.block().describe(), o.location().describe()),
                t("mcaquests.guide.install_at_site.counts"),
                t("mcaquests.guide.build_near_location.counts.block", o.block().describe())),
                BuiltinGuides::workArea);

        reg(ObjectiveTypes.FIELDWORK_STUDY, o -> GuideProfile.at(
                GuideVerb.SEARCH, ProgressUnit.STEPS, ProgressKind.ONCE,
                t("mcaquests.guide.fieldwork_study.how", o.discoveryId()),
                t("mcaquests.guide.fieldwork_study.counts")));

        // ---------------------------------------------------------------- travel, places, building
        reg(ObjectiveTypes.VISIT_BIOME, o -> GuideProfile.at(GuideVerb.ENTER, ProgressUnit.VISITS,
                ProgressKind.ONCE,
                t("mcaquests.guide.visit_biome.how", o.target().describe()),
                t("mcaquests.guide.visit_biome.counts"),
                t("mcaquests.guide.visit_biome.counts.height")),
                (context, o, guide) -> {
                    if (guide.target().isPresent()) {
                        guide.role(TargetRole.APPROACH);
                        if (arrived(context, guide)) {
                            guide.instruction(t("mcaquests.guide.visit_biome.arrived", o.target().describe()));
                        }
                    }
                });

        reg(ObjectiveTypes.VISIT_DIMENSION, o -> GuideProfile.at(GuideVerb.TRAVEL, ProgressUnit.VISITS,
                ProgressKind.ONCE,
                t("mcaquests.guide.visit_dimension.how", DisplayNames.name(o.dimension())),
                t("mcaquests.guide.visit_dimension.counts")),
                (context, o, guide) -> route(context, guide,
                        ResourceKey.create(Registries.DIMENSION, o.dimension())));

        reg(ObjectiveTypes.ENTER_STRUCTURE, o -> GuideProfile.at(GuideVerb.ENTER, ProgressUnit.VISITS,
                ProgressKind.ONCE,
                t("mcaquests.guide.enter_structure.how", o.structure().describe()),
                t("mcaquests.guide.enter_structure.counts"),
                t("mcaquests.guide.enter_structure.counts.marker")),
                (context, o, guide) -> {
                    if (guide.target().isPresent()) {
                        guide.role(TargetRole.APPROACH);
                        if (arrived(context, guide)) {
                            guide.verb(GuideVerb.SEARCH)
                                    .instruction(t("mcaquests.guide.enter_structure.arrived", o.structure().describe()));
                        }
                    }
                });

        reg(ObjectiveTypes.REACH_LOCATION, o -> GuideProfile.at(GuideVerb.REACH, ProgressUnit.VISITS,
                ProgressKind.ONCE,
                t("mcaquests.guide.reach_location.how", o.location().describe()),
                t("mcaquests.guide.reach_location.counts", o.radius()),
                t("mcaquests.guide.counts.journey")),
                (context, o, guide) -> {
                    guide.role(TargetRole.SUCCESS_REGION);
                    if (o.location().residentSite()) {
                        Component visit = o.describe(context.player(), context.active(), context.progress(), context.level());
                        guide.instruction(visit);
                        if (ObjectiveSupport.journeyPending(context.progress())
                                || o.location().binding(context.player(), context.active()).location().isEmpty()) {
                            guide.execution(ExecutionStatus.BLOCKED).blocker(visit);
                        }
                    } else if (ObjectiveSupport.journeyPending(context.progress())) {
                        guide.execution(ExecutionStatus.BLOCKED)
                                .blocker(t("mcaquests.guide.blocker.journey"));
                    }
                });

        reg(ObjectiveTypes.BUILD_NEAR_LOCATION, o -> GuideProfile.at(GuideVerb.BUILD, ProgressUnit.PLACEMENTS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.build_near_location.how", o.count(), o.block().describe(), o.location().describe()),
                t("mcaquests.guide.build_near_location.counts"),
                t("mcaquests.guide.build_near_location.counts.block", o.block().describe())),
                BuiltinGuides::workArea);

        reg(ObjectiveTypes.DEFEND_LOCATION, o -> GuideProfile.at(GuideVerb.DEFEND, ProgressUnit.DEFEATS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.defend_location.how", o.count(), o.threat().describe(), o.location().describe()),
                t("mcaquests.guide.defend_location.counts"),
                t("mcaquests.guide.counts.kill_credit")),
                BuiltinGuides::workArea);

        reg(ObjectiveTypes.SLEEP_OR_REST, o -> GuideProfile.at(GuideVerb.REST, ProgressUnit.STEPS,
                ProgressKind.ONCE,
                t(o.requireMorning() ? "mcaquests.guide.sleep_or_rest.how.morning" : "mcaquests.guide.sleep_or_rest.how"),
                t(o.requireMorning() ? "mcaquests.guide.sleep_or_rest.counts.morning" : "mcaquests.guide.sleep_or_rest.counts"),
                t("mcaquests.guide.sleep_or_rest.counts.bed")));

        // ---------------------------------------------------------------- people, animals, protection
        reg(ObjectiveTypes.KILL_ENTITY, o -> GuideProfile.anywhere(GuideVerb.DEFEAT, ProgressUnit.DEFEATS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.kill_entity.how", o.count(), o.target().describe()),
                t("mcaquests.guide.kill_entity.counts"),
                t("mcaquests.guide.counts.kill_credit")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.SURRENDER_MOB, o -> GuideProfile.anywhere(GuideVerb.DEFEAT, ProgressUnit.PEOPLE,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.surrender_mob.how", o.count(), o.describeTarget()),
                t("mcaquests.guide.surrender_mob.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.REDEEM_CHARACTER, o -> GuideProfile.anywhere(GuideVerb.HELP, ProgressUnit.PEOPLE,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.redeem_character.how", o.count(), o.describeTarget()),
                t("mcaquests.guide.redeem_character.counts")),
                (context, o, guide) -> suggestedSource(guide, o.source()));

        reg(ObjectiveTypes.TALK_TO_PROFESSION, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.talk_to_profession.counts.distinct"));
            counts.add(t("mcaquests.guide.talk_to_profession.counts.conversation"));
            if (o.atLocationOf().isPresent()) {
                counts.add(t("mcaquests.guide.talk_to_profession.counts.there"));
            }
            return new GuideProfile(GuideVerb.TALK, ProgressUnit.PEOPLE, ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.talk_to_profession.how", o.count(), DisplayNames.name(o.profession())),
                    counts, true);
        }, BuiltinGuides::talk);

        reg(ObjectiveTypes.ESCORT_ENTITY, o -> GuideProfile.at(GuideVerb.ESCORT, ProgressUnit.STEPS,
                ProgressKind.ONCE,
                t(o.lead() ? "mcaquests.guide.escort_entity.how.lead" : "mcaquests.guide.escort_entity.how",
                        o.villager().describe(), o.destination().describe()),
                t("mcaquests.guide.escort_entity.counts.arrival", o.radius()),
                t(o.lead() ? "mcaquests.guide.escort_entity.counts.lead" : "mcaquests.guide.escort_entity.counts.follow",
                        o.waitDistance()),
                t("mcaquests.guide.counts.journey")),
                BuiltinGuides::escort);

        reg(ObjectiveTypes.PROTECT_ENTITY, o -> GuideProfile.at(GuideVerb.PROTECT, ProgressUnit.SECONDS,
                ProgressKind.MAINTAINED,
                t("mcaquests.guide.protect_entity.how", o.villager().describe(), o.durationTicks() / 20),
                t(o.requireNearPlayer() ? "mcaquests.guide.protect_entity.counts.near"
                        : "mcaquests.guide.protect_entity.counts", o.nearRadius()),
                t(o.failOnDeath() ? "mcaquests.guide.protect_entity.counts.fail" : "mcaquests.guide.protect_entity.counts.reset")),
                BuiltinGuides::protect);

        reg(ObjectiveTypes.DEFEND_VILLAGER, o -> GuideProfile.at(GuideVerb.DEFEND, ProgressUnit.DEFEATS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.defend_villager.how", o.count(), o.threat().describe(), o.radius(),
                        o.villager().describe()),
                t("mcaquests.guide.defend_villager.counts", o.radius()),
                t("mcaquests.guide.defend_villager.counts.grace"),
                t("mcaquests.guide.counts.kill_credit")));

        reg(ObjectiveTypes.HEAL_ENTITY, o -> GuideProfile.at(GuideVerb.TEND, ProgressUnit.STEPS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.heal_entity.how", o.villager().describe(), o.item().describe()),
                t("mcaquests.guide.heal_entity.counts", (int) Math.round(o.belowHealthFraction() * 100.0D)),
                t(o.consume() ? "mcaquests.guide.heal_entity.counts.consumed" : "mcaquests.guide.heal_entity.counts.kept"),
                t("mcaquests.guide.heal_entity.counts.tending")),
                BuiltinGuides::heal);

        reg(ObjectiveTypes.CURE_VILLAGER, o -> GuideProfile.at(GuideVerb.CURE, ProgressUnit.STEPS,
                ProgressKind.ONCE,
                t("mcaquests.guide.cure_villager.how", o.villager().describe(), o.cureItem().describe()),
                t("mcaquests.guide.cure_villager.counts"),
                t("mcaquests.guide.cure_villager.counts.wait")),
                (context, o, guide) -> {
                    if (context.progress().extra().getBoolean("seen_infected")) {
                        guide.verb(GuideVerb.WAIT).execution(ExecutionStatus.WAITING)
                                .instruction(t("mcaquests.guide.cure_villager.waiting"));
                    }
                });

        reg(ObjectiveTypes.FIND_MISSING_RELATIVE, o -> GuideProfile.at(GuideVerb.FIND, ProgressUnit.STEPS,
                ProgressKind.ONCE,
                t("mcaquests.guide.find_missing_relative.how", o.relative().describe(), o.minDistance()),
                t("mcaquests.guide.find_missing_relative.counts", o.discoverRadius()),
                t("mcaquests.guide.find_missing_relative.counts.identity")),
                (context, o, guide) -> {
                    if (guide.target().isEmpty()) {
                        return;
                    }
                    if (guide.location() == LocationState.LIVE) {
                        guide.role(TargetRole.ACTION_TARGET)
                                .instruction(t("mcaquests.guide.find_missing_relative.found", o.discoverRadius()));
                    } else {
                        guide.verb(GuideVerb.SEARCH).role(TargetRole.SEARCH_REGION);
                    }
                });

        reg(ObjectiveTypes.BREED_ANIMALS, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.breed_animals.counts"));
            o.near().ifPresent(anchor -> counts.add(t("mcaquests.guide.counts.near", o.radius(), anchor.describe())));
            return new GuideProfile(GuideVerb.BREED, ProgressUnit.ANIMALS, ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.breed_animals.how", o.count(), o.animal().describe()), counts,
                    o.near().isPresent());
        }, (context, o, guide) -> regionWhen(guide, o.near()));

        reg(ObjectiveTypes.TAME_ANIMAL, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.tame_animal.counts"));
            o.near().ifPresent(anchor -> counts.add(t("mcaquests.guide.counts.near", o.radius(), anchor.describe())));
            return new GuideProfile(GuideVerb.TAME, ProgressUnit.ANIMALS, ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.tame_animal.how", o.count(), o.animal().describe()), counts,
                    o.near().isPresent());
        }, (context, o, guide) -> regionWhen(guide, o.near()));
    }

    // ---------------------------------------------------------------------------------- shared

    static boolean proofOnly(ItemDeliveryObjective objective) {
        return !objective.consume() && !objective.destination().isTransfer();
    }

    private static Component blockName(InteractBlockObjective objective) {
        return objective.block().map(DisplayNames::name)
                .orElseGet(() -> objective.tag().map(tag -> DisplayNames.tagName(tag.location()))
                        .orElse(Component.literal("?")));
    }

    private static Component tradePartner(TradeWithVillagerObjective objective) {
        if (objective.villager().isPresent()) {
            return objective.villager().get().describe();
        }
        return objective.profession().map(DisplayNames::name)
                .orElseGet(() -> t("mcaquests.guide.trade_with_villager.anyone"));
    }

    /**
     * Marks a place that came from an authored {@code source} as what it is: a suggestion for where to
     * look, or the next leg of the way there. It never becomes a requirement.
     */
    static void suggestedSource(ObjectiveGuide.Builder guide, Optional<SourceHint> source) {
        if (source.isEmpty() || guide.target().isEmpty()) {
            return;
        }
        GuidanceTarget target = guide.target().get();
        if (target.kind() == GuidanceKind.PORTAL) {
            guide.role(TargetRole.TRAVEL_LEG);
        } else if (target.kind() != GuidanceKind.INSTRUCTION) {
            guide.role(TargetRole.SUGGESTED_SOURCE);
        }
    }

    private static void regionWhen(ObjectiveGuide.Builder guide, Optional<LocationAnchor> near) {
        if (near.isPresent() && guide.target().isPresent()) {
            guide.role(TargetRole.SUCCESS_REGION);
        }
    }

    /** Whether the player is standing at the guide's place, in its own dimension. */
    static boolean arrived(GuideContext context, ObjectiveGuide.Builder guide) {
        if (guide.target().isEmpty()) {
            return false;
        }
        GuidanceTarget target = guide.target().get();
        if (target.kind() == GuidanceKind.INSTRUCTION
                || !target.dimension().equals(context.level().dimension())) {
            return false;
        }
        double dx = target.pos().getX() + 0.5D - context.player().getX();
        double dz = target.pos().getZ() + 0.5D - context.player().getZ();
        double reach = target.arriveRadius() + 2.0D;
        return dx * dx + dz * dz <= reach * reach;
    }

    static Optional<KnownPlaces> known(ServerPlayer player) {
        return QuestCapabilities.get(player).map(data -> data.knownPlaces());
    }

    /**
     * Sets the next leg toward {@code destination}, or says what is known about the way when there is
     * no leg to point at. One route answer for a dimension objective and a dimension-qualified source
     * alike, so they can no longer differ in how much help they give.
     */
    static void route(GuideContext context, ObjectiveGuide.Builder guide, ResourceKey<Level> destination) {
        Portals.Route route = Portals.route(context.level(), context.player().blockPosition(), destination,
                known(context.player()).orElse(null));
        Component name = DisplayNames.name(destination.location());
        if (route.found()) {
            route.target(context.level(), 8).ifPresent(guide::target);
            guide.role(TargetRole.TRAVEL_LEG);
            switch (route.leg()) {
                case STRONGHOLD -> guide.verb(GuideVerb.SEARCH).location(LocationState.APPROXIMATE)
                        .instruction(t("mcaquests.guide.route.stronghold"));
                case REMEMBERED_PORTAL -> guide.location(LocationState.LAST_KNOWN)
                        .observation(ObservationQuality.AGED)
                        .instruction(t("mcaquests.guide.route.remembered", DisplayNames.name(route.via().location())));
                default -> guide.location(LocationState.FIXED)
                        .instruction(t("mcaquests.guide.route.portal", DisplayNames.name(route.via().location())));
            }
            if (route.indirect()) {
                guide.after(t("mcaquests.guide.after.continue", name));
            }
            return;
        }
        guide.noTarget().blocker(route.explanation());
        switch (route.status()) {
            case SEARCHING -> guide.location(LocationState.SEARCHING);
            case DEFERRED -> guide.location(LocationState.DEFERRED);
            case UNSUPPORTED -> guide.location(LocationState.UNSUPPORTED);
            default -> guide.location(LocationState.UNKNOWN);
        }
    }

    // ---------------------------------------------------------------------------------- deliveries

    private static void itemDelivery(GuideContext context, ItemDeliveryObjective o, ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        ObjectiveProgress progress = context.progress();
        boolean proof = proofOnly(o);
        int delivered = o.deliveredUnits(progress);
        int owed = proof ? o.count() : o.outstandingUnits(progress);
        int carried = InventoryTransfer.countIn(player.getInventory(),
                proof ? null : InventoryTransfer.defaultSourceSlots(player.getInventory()),
                stack -> stack.is(o.item()));
        int missing = Math.max(0, owed - carried);
        Component item = o.item().getDescription();
        guide.clearSupplies().supply(t("mcaquests.guide.supply.status", carried, delivered, o.count()));
        if (missing > 0) {
            // Still preparing: who will take the goods is named, but nobody is looked for yet. The scan
            // for a recipient is only worth its cost once there is something to hand over.
            Component who = TurnInCandidates.who(context.active(), context.definition());
            // Preparation first. Where the goods will eventually be handed over is said as what comes
            // afterwards; it is not the place to be while they are still missing.
            Optional<GuidanceTarget> hinted = o.source().flatMap(hint ->
                    hint.guidance(player, context.active(), progress, context.level()));
            guide.verb(GuideVerb.GATHER)
                    .instruction(t("mcaquests.guide.gather.missing", missing, item))
                    .supply(t("mcaquests.guide.supply.missing", missing, item))
                    .after(t(proof ? "mcaquests.guide.after.show" : "mcaquests.guide.after.deliver", who));
            if (o.source().isPresent()) {
                ObjectiveGuides.applyTarget(guide, hinted, ObjectiveGuides.profile(o), progress);
                if (hinted.isPresent()) {
                    suggestedSource(guide, o.source());
                }
            } else {
                guide.noTarget().location(LocationState.NONE);
            }
            return;
        }
        TurnInCandidates.HandIn handIn = TurnInCandidates.locate(player, context.active(), context.definition(),
                context.level(), known(player).orElse(null));
        guide.verb(proof ? GuideVerb.SHOW : GuideVerb.DELIVER)
                .instruction(t(proof ? "mcaquests.guide.show.now" : "mcaquests.guide.deliver.now",
                        owed, item, handIn.who()))
                .role(TargetRole.ACTION_TARGET);
        placeHandIn(guide, handIn);
    }

    private static void deliverToVillager(GuideContext context, DeliverToVillagerObjective o,
                                          ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        ObjectiveProgress progress = context.progress();
        boolean proof = DeliveryLedger.isProofOnly(o);
        int delivered = proof ? 0 : DeliveryLedger.units(o, progress);
        int owed = proof ? o.itemCount() : Math.max(0, o.itemCount() - delivered);
        int carried = ObjectiveSupport.countMatching(player, o.item());
        int missing = Math.max(0, owed - carried);
        Component item = o.item().describe();
        Component recipient = ObjectiveSupport.describeLocked(o.recipient(), player, context.active(), progress,
                context.level());
        guide.clearSupplies().supply(t("mcaquests.guide.supply.status", carried, delivered, o.itemCount()));
        guide.person(t(guide.location() == LocationState.LIVE ? "mcaquests.guide.people.recipient.live"
                : guide.location() == LocationState.LAST_KNOWN ? "mcaquests.guide.people.recipient.last_known"
                : "mcaquests.guide.people.recipient.unknown", recipient));
        if (missing > 0) {
            guide.verb(GuideVerb.GATHER)
                    .instruction(t("mcaquests.guide.gather.missing", missing, item))
                    .supply(t("mcaquests.guide.supply.missing", missing, item))
                    .after(t(proof ? "mcaquests.guide.after.show" : "mcaquests.guide.after.deliver", recipient))
                    .noTarget().location(LocationState.NONE);
            return;
        }
        guide.verb(proof ? GuideVerb.SHOW : GuideVerb.DELIVER).role(TargetRole.ACTION_TARGET)
                .instruction(t(proof ? "mcaquests.guide.show.now" : "mcaquests.guide.deliver.now",
                        owed, item, recipient));
        if (guide.target().isEmpty()) {
            guide.blocker(t("mcaquests.guide.blocker.recipient_unknown", recipient));
        } else if (guide.location() == LocationState.LAST_KNOWN) {
            guide.blocker(t("mcaquests.guide.blocker.last_known", recipient));
        }
    }

    /** Applies a hand-in's place to a guide, with the sentence that goes with how well it is known. */
    static void placeHandIn(ObjectiveGuide.Builder guide, TurnInCandidates.HandIn handIn) {
        guide.location(handIn.location());
        if (handIn.target().isPresent()) {
            guide.target(handIn.target().get());
            if (handIn.location() == LocationState.LAST_KNOWN) {
                guide.observation(ObservationQuality.AGED)
                        .blocker(t("mcaquests.guide.blocker.last_known", handIn.who()));
            }
        } else {
            guide.noTarget().blocker(t("mcaquests.guide.blocker.nobody_nearby", handIn.who()));
        }
    }

    // ---------------------------------------------------------------------------------- people

    private static void talk(GuideContext context, TalkToProfessionObjective o, ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        ObjectiveProgress progress = context.progress();
        Component profession = DisplayNames.name(o.profession());
        Optional<TalkToProfessionObjective.Destination> destination = o.destination(player, context.active(), level);
        int counted = Math.min(progress.count(), o.count());
        List<LivingEntity> eligible;
        if (context.detail()) {
            // The same test the credit path applies: profession, the destination village if there is
            // one, and not somebody already counted. A person shown here is a person who will count.
            eligible = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(64.0D),
                    entity -> McaCompat.isMcaVillager(entity) && entity.isAlive()
                            && !progress.hasTalkedTo(entity.getUUID())
                            && o.matches(McaCompat.getProfessionId(entity).orElse(null))
                            && (o.atLocationOf().isEmpty()
                            || destination.map(place -> place.accepts(level, entity)).orElse(false)));
            eligible.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(player)));
        } else {
            // The summary needs only the next person, whom the objective's own guidance already found
            // with the same test (profession, destination, not yet counted, nearest first); the full
            // roster is built for the detail page.
            eligible = guide.target().flatMap(target -> target.entityId().stream().boxed().findFirst())
                    .map(level::getEntity)
                    .filter(entity -> entity instanceof LivingEntity living && living.isAlive())
                    .map(entity -> List.of((LivingEntity) entity))
                    .orElse(List.of());
        }
        guide.person(t("mcaquests.guide.people.counted", counted, o.count(), profession));
        if (!eligible.isEmpty()) {
            MutableComponent names = Component.empty();
            for (int i = 0; i < Math.min(4, eligible.size()); i++) {
                if (i > 0) {
                    names.append(Component.literal(", "));
                }
                names.append(McaCompat.getVillagerDisplayName(eligible.get(i)));
            }
            guide.person(t("mcaquests.guide.people.eligible", names));
            LivingEntity next = eligible.get(0);
            guide.target(GuidanceTarget.ofEntity(next, GuidanceKind.VILLAGER, McaCompat.getVillagerDisplayName(next)))
                    .location(LocationState.LIVE).role(TargetRole.ACTION_TARGET)
                    .instruction(t("mcaquests.guide.talk.next", McaCompat.getVillagerDisplayName(next), counted, o.count()));
            return;
        }
        // Nobody eligible is loaded nearby. That is a statement about what is loaded, not about the
        // world: nobody is promised to be just out of sight, and nobody already counted is offered again.
        guide.noTarget().location(LocationState.UNKNOWN)
                .blocker(t("mcaquests.guide.blocker.no_candidate", profession, counted, o.count()))
                .instruction(t("mcaquests.guide.talk.find_another", profession));
        if (o.atLocationOf().isPresent() && destination.isPresent()) {
            TalkToProfessionObjective.Destination place = destination.get();
            guide.target(GuidanceTarget.ofPos(place.pos(), level, GuidanceKind.VILLAGE,
                            t("mcaquests.guide.talk.destination"), Math.max(place.radius(), 24), false)
                            .asHorizontal(place.pos()))
                    .location(LocationState.FIXED).role(TargetRole.APPROACH);
        } else if (o.atLocationOf().isPresent()) {
            guide.blocker(t("mcaquests.guide.blocker.destination_unknown"));
        }
    }

    private static void escort(GuideContext context, EscortEntityObjective o, ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        Optional<LivingEntity> escortee = o.highlightTarget(player, context.active(), context.progress(), context.level());
        Component who = ObjectiveSupport.describeLocked(o.villager(), player, context.active(), context.progress(),
                context.level());
        Component where = o.destination().describe(player, context.active(), context.level());
        EscortEntityObjective.Stage stage = o.stage(player, context.progress(), escortee.orElse(null));
        switch (stage) {
            case FIND -> {
                guide.verb(GuideVerb.FIND).instruction(t("mcaquests.guide.escort.find", who));
                if (guide.target().isEmpty()) {
                    guide.blocker(t("mcaquests.guide.blocker.not_loaded", who));
                }
            }
            case APPROACH -> guide.verb(GuideVerb.TALK).role(TargetRole.ACTION_TARGET)
                    .instruction(t("mcaquests.guide.escort.approach", who, o.waitDistance()));
            case SET_OUT -> guide.execution(ExecutionStatus.BLOCKED)
                    .blocker(t("mcaquests.guide.blocker.journey"))
                    .instruction(t("mcaquests.guide.escort.travel", who, where));
            case WAITING -> guide.instruction(t("mcaquests.guide.escort.waiting", who, o.waitDistance()))
                    .blocker(t("mcaquests.guide.blocker.escort_waiting", who));
            default -> guide.instruction(t(o.lead() ? "mcaquests.guide.escort.lead" : "mcaquests.guide.escort.travel",
                    who, where, o.waitDistance()));
        }
        if (stage != EscortEntityObjective.Stage.FIND && stage != EscortEntityObjective.Stage.APPROACH
                && guide.target().isPresent() && guide.location() != LocationState.LIVE) {
            guide.role(TargetRole.SUCCESS_REGION);
        }
        guide.person(t(escortee.isPresent() ? "mcaquests.guide.people.escortee.live"
                : "mcaquests.guide.people.escortee.unknown", who));
        guide.person(t("mcaquests.guide.people.destination", where));
    }

    private static void protect(GuideContext context, ProtectEntityObjective o, ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        Component who = ObjectiveSupport.describeLocked(o.villager(), player, context.active(), context.progress(),
                context.level());
        Optional<LivingEntity> subject = o.highlightTarget(player, context.active(), context.progress(), context.level());
        int seconds = Math.max(0, (int) ((o.durationTicks() - context.progress().elapsedTicks()) / 20L));
        if (subject.isEmpty()) {
            guide.execution(ExecutionStatus.BLOCKED)
                    .blocker(t("mcaquests.guide.blocker.timer_unobserved", who))
                    .instruction(t("mcaquests.guide.protect.find", who));
        } else if (o.requireNearPlayer() && !ObjectiveSupport.withinRadius(subject.get(), player, o.nearRadius())) {
            guide.execution(ExecutionStatus.BLOCKED)
                    .blocker(t("mcaquests.guide.blocker.timer_far", who, o.nearRadius()))
                    .instruction(t("mcaquests.guide.protect.closer", who, o.nearRadius()));
        } else {
            guide.execution(ExecutionStatus.WAITING)
                    .instruction(t("mcaquests.guide.protect.running", who, seconds));
        }
    }

    private static void heal(GuideContext context, HealEntityObjective o, ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        Component who = ObjectiveSupport.describeLocked(o.villager(), player, context.active(), context.progress(),
                context.level());
        int carried = ObjectiveSupport.countMatching(player, o.item());
        guide.supply(t("mcaquests.guide.supply.remedy", carried, o.item().describe()));
        Optional<LivingEntity> subject = o.highlightTarget(player, context.active(), context.progress(), context.level());
        if (subject.isPresent() && subject.get().getMaxHealth() > 0.0F
                && subject.get().getHealth() / subject.get().getMaxHealth() >= o.belowHealthFraction()) {
            // Not hurt enough for the interaction to count. Said plainly, so nobody stands there
            // spending remedies on a healthy villager wondering why the counter does not move.
            guide.execution(ExecutionStatus.WAITING)
                    .blocker(t("mcaquests.guide.blocker.not_hurt", who,
                            (int) Math.round(o.belowHealthFraction() * 100.0D)));
        } else if (carried <= 0) {
            guide.execution(ExecutionStatus.BLOCKED)
                    .blocker(t("mcaquests.guide.blocker.no_remedy", o.item().describe()));
        }
    }

    // ---------------------------------------------------------------------------------- work areas

    /** A build or defence area: the live rule lines, the area as a success region, and the last refusal. */
    private static <T extends QuestObjective & AreaObjective> void workArea(GuideContext context, T o,
                                                                              ObjectiveGuide.Builder guide) {
        ServerPlayer player = context.player();
        guide.role(TargetRole.SUCCESS_REGION);
        for (Component rule : o.rules(player, context.active())) {
            guide.counts(rule);
        }
        LocationAnchor.Binding binding = o.location().binding(player, context.active());
        if (!binding.isBound()) {
            guide.execution(ExecutionStatus.BLOCKED);
            guide.location(binding.status() == LocationAnchor.Binding.Status.PENDING
                    ? LocationState.SEARCHING : LocationState.UNKNOWN);
            return;
        }
        if (arrived(context, guide)) {
            guide.instruction(t("mcaquests.guide.work.here", o.workLine()));
        }
        boolean revealExactOutside = ObjectiveGuides.effectiveReveal(context.definition().guidanceMeta(),
                context.index()) == GuidanceMeta.Reveal.STANDARD;
        context.active().instanceIfPresent().flatMap(instance ->
                        QuestWorkFeedback.lastRejection(player.getUUID(), instance, context.index()))
                .filter(rejection -> context.level().getGameTime() - rejection.gameTime() < 1200L)
                .ifPresent(rejection -> guide.blocker(switch (rejection.reason()) {
                    case OUTSIDE_AREA -> revealExactOutside
                            ? t("mcaquests.guide.blocker.last.outside", rejection.blocksOutside())
                            : t("mcaquests.guide.blocker.last.other");
                    case ALREADY_COUNTED -> t("mcaquests.guide.blocker.last.already_counted");
                    case WRONG_DIMENSION -> t("mcaquests.guide.blocker.last.dimension");
                    default -> t("mcaquests.guide.blocker.last.other");
                }));
    }
}
