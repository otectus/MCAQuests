package dev.otectus.mcaquests.narrative.social;

import java.util.Locale;

/**
 * Fourteen non-punitive invitation kinds aligned with MCA: Conversations 2.0.0 (Runecraft §06).
 * Declining any invitation incurs zero relationship or reputation penalty.
 */
public enum InvitationKind {
    SHARED_MEAL("shared_meal", "social"),
    FISHING_OUTING("fishing_outing", "outdoors"),
    WILDLIFE_TRACKING("wildlife_tracking", "outdoors"),
    SHARED_COOKING("shared_cooking", "hearth"),
    TAVERN_ROUND("tavern_round", "social"),
    CHESS_MATCH("chess_match", "games"),
    DICE_GAME("dice_game", "games"),
    FESTIVAL_MUSIC("festival_music", "performance"),
    WORKSHOP_VISIT("workshop_visit", "craft"),
    MARKET_ERRAND("market_errand", "commerce"),
    TEACHING_SESSION("teaching_session", "craft"),
    SHRINE_WALK("shrine_walk", "tradition"),
    WATCH_PATROL("watch_patrol", "civic"),
    RETIREMENT_FAREWELL("retirement_farewell", "milestone");

    private final String serializedName;
    private final String category;

    InvitationKind(String serializedName, String category) {
        this.serializedName = serializedName;
        this.category = category;
    }

    public String serializedName() {
        return serializedName;
    }

    public String category() {
        return category;
    }

    public static InvitationKind byName(String raw) {
        if (raw != null) {
            String n = raw.trim().toLowerCase(Locale.ROOT);
            for (InvitationKind k : values()) {
                if (k.serializedName.equals(n)) {
                    return k;
                }
            }
        }
        return SHARED_MEAL;
    }
}
