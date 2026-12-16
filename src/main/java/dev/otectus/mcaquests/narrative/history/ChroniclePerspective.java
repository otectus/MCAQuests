package dev.otectus.mcaquests.narrative.history;

import java.util.Locale;

/**
 * Five narrative &amp; record-keeping perspectives rendering shared canonical historical facts
 * without altering the underlying persisted record (Runecraft §14).
 */
public enum ChroniclePerspective {
    LEDGER_NOTE("ledger_note"),
    TOWN_CHRONICLE("town_chronicle"),
    BARDIC_SONG("bardic_song"),
    LANDMARK_PLAQUE("landmark_plaque"),
    PERSONAL_DIARY("personal_diary");

    private final String serializedName;

    ChroniclePerspective(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static ChroniclePerspective byName(String name) {
        if (name == null || name.isBlank()) return TOWN_CHRONICLE;
        String lower = name.toLowerCase(Locale.ROOT);
        for (ChroniclePerspective p : values()) {
            if (p.serializedName.equals(lower) || p.name().equalsIgnoreCase(lower)) {
                return p;
            }
        }
        return TOWN_CHRONICLE;
    }
}
