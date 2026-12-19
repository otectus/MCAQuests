package dev.otectus.mcaquests.client.gui.cinematic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.QuestCard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Texture assets, nine-slice frames, ornament coordinates, and semantic icon atlas definitions for the
 * CINEMATIC GUI. Kept strictly isolated from CLASSIC {@link dev.otectus.mcaquests.client.gui.GuiTextures}.
 */
public final class CinematicTextures {

    public static final int ICON_ATLAS_SIZE = 256;
    public static final int ICON_SIZE = 32;
    public static final int ORNAMENT_W = 192;
    public static final int ORNAMENT_H = 96;

    // --- Nine-slice texture files --------------------------------------------------------------
    public static final ResourceLocation TEX_WINDOW_FRAME = tex("window_frame.png");
    public static final ResourceLocation TEX_HEADER_BOX = tex("header_box.png");
    public static final ResourceLocation TEX_TITLE_PLAQUE = tex("title_plaque.png");
    public static final ResourceLocation TEX_PORTRAIT_FRAME = tex("portrait_frame.png");
    public static final ResourceLocation TEX_SPEECH_RIBBON = tex("speech_ribbon.png");
    public static final ResourceLocation TEX_SPEECH_CARET = tex("speech_caret.png");
    public static final ResourceLocation TEX_PARCHMENT_SHEET = tex("parchment_sheet.png");
    public static final ResourceLocation TEX_PARCHMENT_CARD = tex("parchment_card.png");
    public static final ResourceLocation TEX_PARCHMENT_CARD_SELECTED = tex("parchment_card_selected.png");
    public static final ResourceLocation TEX_PARCHMENT_CARD_READY = tex("parchment_card_ready.png");
    public static final ResourceLocation TEX_SECTION_RIBBON = tex("section_ribbon.png");
    public static final ResourceLocation TEX_BUTTON_PRIMARY = tex("button_primary.png");
    public static final ResourceLocation TEX_BUTTON_PRIMARY_HOVER = tex("button_primary_hover.png");
    public static final ResourceLocation TEX_BUTTON_SECONDARY = tex("button_secondary.png");
    public static final ResourceLocation TEX_BUTTON_SECONDARY_HOVER = tex("button_secondary_hover.png");
    public static final ResourceLocation TEX_BUTTON_DISABLED = tex("button_disabled.png");
    public static final ResourceLocation TEX_BUTTON_DANGER = tex("button_danger.png");
    public static final ResourceLocation TEX_TAB_ACTIVE = tex("tab_active.png");
    public static final ResourceLocation TEX_TAB_INACTIVE = tex("tab_inactive.png");
    public static final ResourceLocation TEX_TAB_HOVER = tex("tab_hover.png");
    public static final ResourceLocation TEX_HUD_PLATE = tex("hud_plate.png");
    public static final ResourceLocation TEX_ORNAMENTS = tex("ornaments.png");
    public static final ResourceLocation TEX_ICONS = tex("icons.png");

    public record NineSlice(ResourceLocation texture, int width, int height, int corner) {
    }

    public record Sprite(ResourceLocation texture, int u, int v, int width, int height,
                         int texWidth, int texHeight) {
    }

    public static final NineSlice WINDOW_FRAME = new NineSlice(TEX_WINDOW_FRAME, 48, 48, 12);
    public static final NineSlice HEADER_BOX = new NineSlice(TEX_HEADER_BOX, 48, 48, 8);
    public static final NineSlice TITLE_PLAQUE = new NineSlice(TEX_TITLE_PLAQUE, 64, 24, 10);
    public static final NineSlice PORTRAIT_FRAME = new NineSlice(TEX_PORTRAIT_FRAME, 48, 48, 8);
    public static final NineSlice SPEECH_RIBBON = new NineSlice(TEX_SPEECH_RIBBON, 48, 24, 6);
    public static final NineSlice PARCHMENT_SHEET = new NineSlice(TEX_PARCHMENT_SHEET, 48, 48, 12);
    public static final NineSlice PARCHMENT_CARD = new NineSlice(TEX_PARCHMENT_CARD, 36, 36, 8);
    public static final NineSlice PARCHMENT_CARD_SELECTED = new NineSlice(TEX_PARCHMENT_CARD_SELECTED, 36, 36, 8);
    public static final NineSlice PARCHMENT_CARD_READY = new NineSlice(TEX_PARCHMENT_CARD_READY, 36, 36, 8);
    public static final NineSlice BUTTON_PRIMARY = new NineSlice(TEX_BUTTON_PRIMARY, 48, 22, 7);
    public static final NineSlice BUTTON_PRIMARY_HOVER = new NineSlice(TEX_BUTTON_PRIMARY_HOVER, 48, 22, 7);
    public static final NineSlice BUTTON_SECONDARY = new NineSlice(TEX_BUTTON_SECONDARY, 48, 22, 7);
    public static final NineSlice BUTTON_SECONDARY_HOVER = new NineSlice(TEX_BUTTON_SECONDARY_HOVER, 48, 22, 7);
    public static final NineSlice BUTTON_DISABLED = new NineSlice(TEX_BUTTON_DISABLED, 48, 22, 7);
    public static final NineSlice BUTTON_DANGER = new NineSlice(TEX_BUTTON_DANGER, 48, 22, 7);
    public static final NineSlice TAB_ACTIVE = new NineSlice(TEX_TAB_ACTIVE, 36, 22, 6);
    public static final NineSlice TAB_INACTIVE = new NineSlice(TEX_TAB_INACTIVE, 36, 22, 6);
    public static final NineSlice TAB_HOVER = new NineSlice(TEX_TAB_HOVER, 36, 22, 6);
    public static final NineSlice HUD_PLATE = new NineSlice(TEX_HUD_PLATE, 36, 36, 8);

    // --- Ornaments & sub-sprites ---------------------------------------------------------------
    public static final Sprite SPEECH_CARET = new Sprite(TEX_SPEECH_CARET, 0, 0, 12, 7, 12, 7);
    public static final Sprite SECTION_RIBBON = new Sprite(TEX_SECTION_RIBBON, 0, 0, 48, 14, 48, 14);
    public static final int SECTION_RIBBON_CAP_LEFT = 6;
    public static final int SECTION_RIBBON_CAP_RIGHT = 10;

    public static final Sprite CYAN_STUD = orn(0, 0, 9, 9);
    public static final Sprite GOLD_FINIAL = orn(10, 0, 7, 7);
    public static final Sprite NEW_PIP = orn(18, 0, 7, 7);
    public static final Sprite KEYCAP = orn(0, 12, 16, 14);
    public static final int KEYCAP_CORNER = 4;

    public static final Sprite SCROLL_TRACK = orn(18, 12, 10, 32);
    public static final int SCROLL_TRACK_CAP = 4;
    public static final Sprite SCROLL_THUMB_IDLE = orn(30, 12, 8, 24);
    public static final Sprite SCROLL_THUMB_HOVER = orn(40, 12, 8, 24);
    public static final int SCROLL_THUMB_CAP = 3;
    public static final Sprite SCROLL_UP_IDLE = orn(50, 12, 10, 10);
    public static final Sprite SCROLL_UP_HOVER = orn(60, 12, 10, 10);
    public static final Sprite SCROLL_DOWN_IDLE = orn(50, 24, 10, 10);
    public static final Sprite SCROLL_DOWN_HOVER = orn(60, 24, 10, 10);

    public static final Sprite BAR_TRACK = orn(72, 0, 48, 6);
    public static final Sprite BAR_EMERALD = orn(72, 7, 48, 6);
    public static final Sprite BAR_GOLD = orn(72, 14, 48, 6);
    public static final Sprite BAR_CYAN = orn(72, 21, 48, 6);
    public static final Sprite BAR_AMBER = orn(72, 28, 48, 6);
    public static final int BAR_CAP = 3;

    public static final Sprite SLOT_FRAME = orn(124, 0, 18, 18);
    public static final Sprite CREST_BANNER = orn(0, 48, 52, 34);
    public static final Sprite CREST_KINGDOM = orn(56, 48, 52, 34);
    public static final Sprite CREST_CRIME = orn(112, 48, 52, 34);

    /** 32x32 pixel-art icons inside {@link #TEX_ICONS} (256x256, rows 0..5). */
    public enum Icon {
        // Row 0: Core quest & header icons
        SCROLL_CREST(0, 0),
        OBJECTIVES(1, 0),
        REWARDS_GIFT(2, 0),
        CHECK(3, 0),
        CROSS(4, 0),
        BOX_EMPTY(5, 0),
        BOX_CHECKED(6, 0),
        BOX_FAILED(7, 0),

        // Row 1: Villager header & ecosystem icons
        PROFESSION(0, 1),
        HEART(1, 1),
        SETTLEMENT(2, 1),
        REPUTATION(3, 1),
        KINGDOM(4, 1),
        CRIME(5, 1),
        TITLE_STAR(6, 1),
        COMPASS(7, 1),

        // Row 2: Semantic non-item objective icons
        OBJ_COMBAT(0, 2),
        OBJ_TALK(1, 2),
        OBJ_EXPLORE(2, 2),
        OBJ_GATHER(3, 2),
        OBJ_ESCORT(4, 2),
        OBJ_CRAFT(5, 2),
        OBJ_DEFEND(6, 2),
        OBJ_TIME(7, 2),

        // Row 3: Rewards & quest states
        XP_STAR(0, 3),
        COIN(1, 3),
        READY_STAR(2, 3),
        PAUSED(3, 3),
        LOCKED(4, 3),
        CHAIN(5, 3),
        BRANCH_FORK(6, 3),
        WARNING(7, 3),

        // Row 4: Journal tabs & actions
        TAB_QUESTS(0, 4),
        TAB_OPPORTUNITIES(1, 4),
        TAB_JOURNAL(2, 4),
        TAB_CHRONICLE(3, 4),
        SEARCH(4, 4),
        ASK(5, 4),
        PROJECT(6, 4),
        NOTICE_BOARD(7, 4),

        // Row 5: Difficulty pips & integrations
        DIFF_EASY(0, 5),
        DIFF_MEDIUM(1, 5),
        DIFF_HARD(2, 5),
        MAP_PIN(3, 5),
        CONVERSATIONS(4, 5),
        TOWNSTEAD(5, 5),
        ACTIVITIES(6, 5),
        CLIPBOARD(7, 5),

        // Row 6: stable objective semantics (never guessed from translated prose)
        OBJ_WORKPLACE(0, 6),
        OBJ_SHIFT(1, 6),
        OBJ_LEAD(2, 6),
        OBJ_FOLLOW(3, 6),
        OBJ_PROTECT(4, 6),
        OBJ_HELD(5, 6),
        OBJ_DELIVERED(6, 6),
        OBJ_SHOWN(7, 6),

        // Row 7: blockers, recovery, and additional objective families
        OBJ_MISSING_ASSIGNMENT(0, 7),
        OBJ_WAITING(1, 7),
        OBJ_LOST(2, 7),
        OBJ_BUILD(3, 7),
        OBJ_TRADE(4, 7),
        OBJ_HEAL(5, 7),
        OBJ_REST(6, 7),
        OBJ_UNKNOWN(7, 7);

        private final int u;
        private final int v;

        Icon(int col, int row) {
            this.u = col * ICON_SIZE;
            this.v = row * ICON_SIZE;
        }

        public int u() {
            return u;
        }

        public int v() {
            return v;
        }
    }

    private CinematicTextures() {
    }

    private static ResourceLocation tex(String file) {
        return ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "textures/gui/cinematic/" + file);
    }

    private static Sprite orn(int u, int v, int w, int h) {
        return new Sprite(TEX_ORNAMENTS, u, v, w, h, ORNAMENT_W, ORNAMENT_H);
    }

    public static Sprite difficultyIcon(String difficulty) {
        if (difficulty == null) {
            return null;
        }
        return switch (difficulty) {
            case "easy" -> new Sprite(TEX_ICONS, Icon.DIFF_EASY.u(), Icon.DIFF_EASY.v(), ICON_SIZE, ICON_SIZE, ICON_ATLAS_SIZE, ICON_ATLAS_SIZE);
            case "medium" -> new Sprite(TEX_ICONS, Icon.DIFF_MEDIUM.u(), Icon.DIFF_MEDIUM.v(), ICON_SIZE, ICON_SIZE, ICON_ATLAS_SIZE, ICON_ATLAS_SIZE);
            case "hard" -> new Sprite(TEX_ICONS, Icon.DIFF_HARD.u(), Icon.DIFF_HARD.v(), ICON_SIZE, ICON_SIZE, ICON_ATLAS_SIZE, ICON_ATLAS_SIZE);
            default -> null;
        };
    }

    public static Sprite crestForKind(String crestKind) {
        if ("kingdom".equals(crestKind)) {
            return CREST_KINGDOM;
        }
        if ("crime".equals(crestKind)) {
            return CREST_CRIME;
        }
        return CREST_BANNER;
    }

    /**
     * Picks an objective icon from server-supplied stable metadata. Unknown add-on values are safe
     * and deliberately visible; localized prose is never parsed as an identifier.
     */
    public static Icon resolveObjectiveIcon(CardObjective objective) {
        if (objective == null) {
            return Icon.OBJ_UNKNOWN;
        }
        String semantic = normalizeSemantic(objective.semantic());
        if ("missing_assignment".equals(semantic)) {
            return Icon.OBJ_MISSING_ASSIGNMENT;
        }
        if (objective.state() == CardObjective.State.LOST) {
            return Icon.OBJ_LOST;
        }
        if (objective.state() == CardObjective.State.UNAVAILABLE) {
            return Icon.OBJ_WAITING;
        }
        if (objective.delivery().proof()) {
            return Icon.OBJ_SHOWN;
        }
        if (objective.delivery() == CardObjective.Delivery.SETTLED) {
            return Icon.OBJ_DELIVERED;
        }
        if (objective.delivery().isDelivery() && objective.readyToDeliver()) {
            return Icon.OBJ_HELD;
        }
        if (objective.delivery().isDelivery()) {
            return Icon.OBJ_GATHER;
        }
        return switch (semantic) {
            case "workplace" -> Icon.OBJ_WORKPLACE;
            case "shift" -> Icon.OBJ_SHIFT;
            case "lead" -> Icon.OBJ_LEAD;
            case "follow" -> Icon.OBJ_FOLLOW;
            case "protect", "protect_entity" -> Icon.OBJ_PROTECT;
            case "kill_entity", "surrender_mob", "redeem_character" -> Icon.OBJ_COMBAT;
            case "talk_to_profession", "townstead_villager_conversation", "social_activity",
                    "negotiate_agreement", "investigate_clue" -> Icon.OBJ_TALK;
            case "reach_location", "visit_biome", "visit_dimension", "enter_structure",
                    "find_missing_relative", "fieldwork_study" -> Icon.OBJ_EXPLORE;
            case "obtain_item", "item_delivery", "break_block", "fish_item", "use_item",
                    "bountiful_bounties", "ftbq_complete_quest" -> Icon.OBJ_GATHER;
            case "escort_entity" -> Icon.OBJ_ESCORT;
            case "defend_villager", "defend_location" -> Icon.OBJ_DEFEND;
            case "craft_item", "workstation_craft", "craft_commission", "profession_commission",
                    "townstead_work_completed", "townstead_order_configured" -> Icon.OBJ_CRAFT;
            case "townstead_state", "townstead_change", "townstead_schedule_streak",
                    "townstead_need_band", "townstead_stock", "townstead_spirit_progress",
                    "townstead_profession_progress", "townstead_player_career" -> Icon.OBJ_TIME;
            case "place_block", "build_near_location", "install_at_site",
                    "townstead_building_registered" -> Icon.OBJ_BUILD;
            case "trade_with_villager" -> Icon.OBJ_TRADE;
            case "heal_entity", "cure_villager", "townstead_healthy_residents" -> Icon.OBJ_HEAL;
            case "sleep_or_rest" -> Icon.OBJ_REST;
            case "breed_animals", "tame_animal", "townstead_hangout_visit" -> Icon.ACTIVITIES;
            default -> Icon.OBJ_UNKNOWN;
        };
    }

    /** Returns an ItemStack for the quest header badge if one is available on objectives/rewards. */
    public static ItemStack resolveQuestHeaderItem(QuestCard card) {
        if (card == null) {
            return ItemStack.EMPTY;
        }
        for (CardObjective obj : card.objectives()) {
            if (!obj.icon().isEmpty()) {
                return obj.icon();
            }
        }
        for (ItemStack reward : card.rewardIcons()) {
            if (!reward.isEmpty()) {
                return reward;
            }
        }
        return ItemStack.EMPTY;
    }

    private static String normalizeSemantic(String semantic) {
        if (semantic == null) {
            return "";
        }
        String normalized = semantic.trim().toLowerCase(java.util.Locale.ROOT);
        int colon = normalized.indexOf(':');
        return colon >= 0 ? normalized.substring(colon + 1) : normalized;
    }
}
