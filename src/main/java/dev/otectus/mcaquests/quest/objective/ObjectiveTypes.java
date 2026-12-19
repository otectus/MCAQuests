package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import dev.otectus.mcaquests.McaQuests;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registry of objective types and the dispatch {@link Codec} that parses a JSON objective by its
 * {@code "type"} field (spec section 14). Built-ins register here; add-ons call
 * {@link #register(ResourceLocation, MapCodec)} (re-exported through the public API in Phase 6).
 */
public final class ObjectiveTypes {

    private static final Map<ResourceLocation, QuestObjectiveType<?>> BY_ID = new LinkedHashMap<>();

    public static final QuestObjectiveType<ItemDeliveryObjective> ITEM_DELIVERY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "item_delivery"), ItemDeliveryObjective.CODEC);

    // Townstead (Townstead spec 5.2). Registered unconditionally so a datapack parses identically with
    // or without Townstead; what is gated is evaluation, via TownsteadObjective's capability check.
    public static final QuestObjectiveType<TownsteadStateObjective> TOWNSTEAD_STATE =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_state"), TownsteadStateObjective.CODEC);
    public static final QuestObjectiveType<TownsteadChangeObjective> TOWNSTEAD_CHANGE =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_change"), TownsteadChangeObjective.CODEC);
    public static final QuestObjectiveType<TownsteadProfessionProgressObjective> TOWNSTEAD_PROFESSION_PROGRESS =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_profession_progress"),
                    TownsteadProfessionProgressObjective.CODEC);
    public static final QuestObjectiveType<TownsteadBuildingRegisteredObjective> TOWNSTEAD_BUILDING_REGISTERED =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_building_registered"),
                    TownsteadBuildingRegisteredObjective.CODEC);
    public static final QuestObjectiveType<TownsteadSpiritProgressObjective> TOWNSTEAD_SPIRIT_PROGRESS =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_spirit_progress"),
                    TownsteadSpiritProgressObjective.CODEC);
    public static final QuestObjectiveType<TownsteadHealthyResidentsObjective> TOWNSTEAD_HEALTHY_RESIDENTS =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_healthy_residents"),
                    TownsteadHealthyResidentsObjective.CODEC);
    /**
     * Spec §5.3. Counts whole shifts the villager completed, which is what a multi-day work story
     * actually means -- and what a long {@code hold_ticks} could only fake by asking the player to
     * stand and watch.
     */
    public static final QuestObjectiveType<TownsteadScheduleStreakObjective> TOWNSTEAD_SCHEDULE_STREAK =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_schedule_streak"),
                    TownsteadScheduleStreakObjective.CODEC);
    /** 1.8.2: units of work Townstead reports, after acceptance, by a bound worker or the village's residents. */
    public static final QuestObjectiveType<TownsteadWorkCompletedObjective> TOWNSTEAD_WORK_COMPLETED =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_work_completed"),
                    TownsteadWorkCompletedObjective.CODEC);
    /** 1.8.2: a worksite of the village has a production order set up as asked. Configuration, not production. */
    public static final QuestObjectiveType<TownsteadOrderConfiguredObjective> TOWNSTEAD_ORDER_CONFIGURED =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_order_configured"),
                    TownsteadOrderConfiguredObjective.CODEC);
    /** 1.8.2: the village's recognised storage holds enough of an item for a stretch. Observed, never taken. */
    public static final QuestObjectiveType<TownsteadStockObjective> TOWNSTEAD_STOCK =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_stock"), TownsteadStockObjective.CODEC);
    /** 1.8.2: a villager's need held in one of Townstead's named bands; two-sided, so comfort is in the middle. */
    public static final QuestObjectiveType<TownsteadNeedBandObjective> TOWNSTEAD_NEED_BAND =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_need_band"), TownsteadNeedBandObjective.CODEC);
    /** 1.8.2: hangout visits Townstead reports as successful, after acceptance. */
    public static final QuestObjectiveType<TownsteadHangoutVisitObjective> TOWNSTEAD_HANGOUT_VISIT =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_hangout_visit"),
                    TownsteadHangoutVisitObjective.CODEC);
    /** 1.8.2: conversations villagers hold with each other. Never a player's conversation. */
    public static final QuestObjectiveType<TownsteadVillagerConversationObjective> TOWNSTEAD_VILLAGER_CONVERSATION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_villager_conversation"),
                    TownsteadVillagerConversationObjective.CODEC);
    /** 1.8.2: the player's own Townstead career, read from its stored progress. */
    public static final QuestObjectiveType<TownsteadPlayerCareerObjective> TOWNSTEAD_PLAYER_CAREER =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "townstead_player_career"),
                    TownsteadPlayerCareerObjective.CODEC);
    public static final QuestObjectiveType<ObtainItemObjective> OBTAIN_ITEM =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "obtain_item"), ObtainItemObjective.CODEC);
    public static final QuestObjectiveType<KillEntityObjective> KILL_ENTITY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "kill_entity"), KillEntityObjective.CODEC);
    /**
     * Use an item. Registered unconditionally like every other type, even though the content that
     * needs it today is an optional mod's: the id in the JSON is tolerant, so a pack parses the same
     * whether or not the item exists here.
     */
    public static final QuestObjectiveType<UseItemObjective> USE_ITEM =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "use_item"), UseItemObjective.CODEC);
    /**
     * Right-click a block. Registered unconditionally like every other type: the block id in the JSON
     * is tolerant, so a pack naming a bounty board parses identically without Bountiful installed.
     */
    public static final QuestObjectiveType<InteractBlockObjective> INTERACT_BLOCK =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "interact_block"),
                    InteractBlockObjective.CODEC);
    /**
     * Cash in Bountiful bounties. Registered unconditionally like every other type; what is gated is
     * evaluation, through the objective's own capability check -- so a pack using it parses the same
     * with or without Bountiful and the quest suspends rather than disappearing.
     */
    public static final QuestObjectiveType<BountifulBountiesObjective> BOUNTIFUL_BOUNTIES =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "bountiful_bounties"),
                    BountifulBountiesObjective.CODEC);
    /** Finish work at an Immersive workstation. Registered unconditionally, gated by its own check, like the one above. */
    public static final QuestObjectiveType<WorkstationCraftObjective> WORKSTATION_CRAFT =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "workstation_craft"), WorkstationCraftObjective.CODEC);
    public static final QuestObjectiveType<BreakBlockObjective> BREAK_BLOCK =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "break_block"), BreakBlockObjective.CODEC);
    public static final QuestObjectiveType<VisitBiomeObjective> VISIT_BIOME =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "visit_biome"), VisitBiomeObjective.CODEC);
    public static final QuestObjectiveType<VisitDimensionObjective> VISIT_DIMENSION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "visit_dimension"), VisitDimensionObjective.CODEC);
    public static final QuestObjectiveType<CraftItemObjective> CRAFT_ITEM =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "craft_item"), CraftItemObjective.CODEC);
    public static final QuestObjectiveType<PlaceBlockObjective> PLACE_BLOCK =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "place_block"), PlaceBlockObjective.CODEC);
    public static final QuestObjectiveType<FishItemObjective> FISH_ITEM =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "fish_item"), FishItemObjective.CODEC);
    public static final QuestObjectiveType<TalkToProfessionObjective> TALK_TO_PROFESSION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "talk_to_profession"), TalkToProfessionObjective.CODEC);

    // NPC/village-centered objective types (escort, protect, trade, heal, …).
    public static final QuestObjectiveType<EscortEntityObjective> ESCORT_ENTITY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "escort_entity"), EscortEntityObjective.CODEC);
    public static final QuestObjectiveType<ProtectEntityObjective> PROTECT_ENTITY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "protect_entity"), ProtectEntityObjective.CODEC);
    public static final QuestObjectiveType<DefendVillagerObjective> DEFEND_VILLAGER =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "defend_villager"), DefendVillagerObjective.CODEC);
    public static final QuestObjectiveType<TradeWithVillagerObjective> TRADE_WITH_VILLAGER =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "trade_with_villager"), TradeWithVillagerObjective.CODEC);
    public static final QuestObjectiveType<HealEntityObjective> HEAL_ENTITY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "heal_entity"), HealEntityObjective.CODEC);
    public static final QuestObjectiveType<CureVillagerObjective> CURE_VILLAGER =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "cure_villager"), CureVillagerObjective.CODEC);
    public static final QuestObjectiveType<BreedAnimalsObjective> BREED_ANIMALS =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "breed_animals"), BreedAnimalsObjective.CODEC);
    public static final QuestObjectiveType<TameAnimalObjective> TAME_ANIMAL =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "tame_animal"), TameAnimalObjective.CODEC);
    public static final QuestObjectiveType<SleepOrRestObjective> SLEEP_OR_REST =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "sleep_or_rest"), SleepOrRestObjective.CODEC);
    public static final QuestObjectiveType<BuildNearLocationObjective> BUILD_NEAR_LOCATION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "build_near_location"), BuildNearLocationObjective.CODEC);
    public static final QuestObjectiveType<EnterStructureObjective> ENTER_STRUCTURE =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "enter_structure"), EnterStructureObjective.CODEC);
    public static final QuestObjectiveType<DeliverToVillagerObjective> DELIVER_TO_VILLAGER =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "deliver_to_villager"), DeliverToVillagerObjective.CODEC);
    public static final QuestObjectiveType<FindMissingRelativeObjective> FIND_MISSING_RELATIVE =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "find_missing_relative"), FindMissingRelativeObjective.CODEC);

    // Travel + place-anchored combat objectives.
    public static final QuestObjectiveType<ReachLocationObjective> REACH_LOCATION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "reach_location"), ReachLocationObjective.CODEC);
    public static final QuestObjectiveType<DefendLocationObjective> DEFEND_LOCATION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "defend_location"), DefendLocationObjective.CODEC);

    // FTB Quests bridge objective (spec section 18) — registered unconditionally, zero FTB imports.
    public static final QuestObjectiveType<FtbqCompleteQuestObjective> FTBQ_COMPLETE_QUEST =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "ftbq_complete_quest"), FtbqCompleteQuestObjective.CODEC);

    // 2.0.0 — Emergent professional commissions, investigation, social activity, and negotiation.
    public static final QuestObjectiveType<ProfessionCommissionObjective> PROFESSION_COMMISSION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "profession_commission"),
                    ProfessionCommissionObjective.CODEC);
    public static final QuestObjectiveType<InvestigateClueObjective> INVESTIGATE_CLUE =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "investigate_clue"),
                    InvestigateClueObjective.CODEC);
    public static final QuestObjectiveType<SocialActivityObjective> SOCIAL_ACTIVITY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "social_activity"),
                    SocialActivityObjective.CODEC);
    public static final QuestObjectiveType<NegotiateAgreementObjective> NEGOTIATE_AGREEMENT =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "negotiate_agreement"),
                    NegotiateAgreementObjective.CODEC);

    // 2.0.0 Runecraft Alignment — 4D Commissions & Physical Site Installations
    public static final QuestObjectiveType<CraftCommissionObjective> CRAFT_COMMISSION =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "craft_commission"),
                    CraftCommissionObjective.CODEC);
    public static final QuestObjectiveType<InstallAtSiteObjective> INSTALL_AT_SITE =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "install_at_site"),
                    InstallAtSiteObjective.CODEC);
    public static final QuestObjectiveType<dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective> FIELDWORK_STUDY =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "fieldwork_study"),
                    dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective.CODEC);

    // MCA: Mob Compatibility 0.4.0 — Surrender & Redemption objectives.
    public static final QuestObjectiveType<SurrenderMobObjective> SURRENDER_MOB =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "surrender_mob"),
                    SurrenderMobObjective.CODEC);
    public static final QuestObjectiveType<RedeemCharacterObjective> REDEEM_CHARACTER =
            register(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "redeem_character"),
                    RedeemCharacterObjective.CODEC);

    /** Maps a type id to/from its registry entry, failing parsing on an unknown id. */
    public static final Codec<QuestObjectiveType<?>> TYPE_CODEC = ResourceLocation.CODEC.flatXmap(
            id -> {
                QuestObjectiveType<?> type = BY_ID.get(id);
                return type != null
                        ? DataResult.success(type)
                        : DataResult.error(() -> "Unknown objective type: " + id);
            },
            type -> DataResult.success(type.id()));

    public static final Codec<QuestObjective> CODEC =
            TYPE_CODEC.dispatch("type", QuestObjective::type, QuestObjectiveType::codec);

    private ObjectiveTypes() {
    }

    public static <T extends QuestObjective> QuestObjectiveType<T> register(ResourceLocation id, MapCodec<T> codec) {
        QuestObjectiveType<T> type = new QuestObjectiveType<>(id, codec);
        if (BY_ID.putIfAbsent(id, type) != null) {
            throw new IllegalArgumentException("Duplicate objective type id: " + id);
        }
        return type;
    }

    public static boolean exists(ResourceLocation id) {
        return BY_ID.containsKey(id);
    }

    /** Forces class-load so the built-in types register before first use. */
    public static void bootstrap() {
    }
}
