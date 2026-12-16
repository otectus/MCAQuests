package dev.otectus.mcaquests.quest.reputation;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Locale;

/**
 * Six distinct standing audiences evaluated independently across Runecraft §08:
 * institutions in the same world may legitimately disagree about a single person.
 */
public enum StandingAudience {
    LOCAL_COMMUNITY("local_community"),
    ARTISAN_GUILD("artisan_guild"),
    ROYAL_AUTHORITY("royal_authority"),
    CRIMINAL_UNDERWORLD("criminal_underworld"),
    FOREIGN_KINGDOM("foreign_kingdom"),
    RELIGIOUS_INSTITUTION("religious_institution");

    public static final Codec<StandingAudience> CODEC = Codec.STRING.flatXmap(
            raw -> {
                StandingAudience parsed = byNameOrNull(raw);
                return parsed != null
                        ? DataResult.success(parsed)
                        : DataResult.error(() -> "Unknown standing audience '" + raw + "'");
            },
            a -> DataResult.success(a.serializedName)
    );

    private final String serializedName;

    StandingAudience(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static StandingAudience byNameOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (StandingAudience a : values()) {
            if (a.serializedName.equals(norm)) {
                return a;
            }
        }
        return null;
    }
}
