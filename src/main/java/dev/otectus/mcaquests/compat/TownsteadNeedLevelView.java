package dev.otectus.mcaquests.compat;

import java.util.Locale;
import java.util.Optional;

/**
 * One Townstead need on its own scale (1.8.2), as Townstead 0.8's {@code api.v1} publishes it.
 *
 * <p>The numeric paths a pack has written since 1.4.0 ({@code needs.hunger}, {@code needs.fatigue}) are
 * unchanged and keep their own scales. This is the structured reading beside them: the scale travels
 * with the value, so nothing has to assume that hunger runs to 100 and thirst to 20, and Townstead's own
 * word for where the reading sits ({@code hungry}, {@code chilly}) can be asked for directly.
 *
 * <p><b>{@link #enabled()} false means "not simulated", never "healthy" and never "starving".</b>
 * Townstead switches a need off per world, and temperature is only simulated when a temperature mod is
 * installed. A disabled reading has no meaning; temperature's even carries the neutral value as a
 * placeholder, which is why every consumer must check {@link #enabled()} before the value.
 *
 * @param needId  Townstead's id, for example {@code townstead:temperature}
 * @param value   the reading; for temperature, body temperature in tenths of a degree Celsius
 * @param neutral the reading Townstead considers fine for this need
 * @param band    Townstead's word for the reading, lowercase
 * @param crisis  true when the band is the one Townstead treats as an emergency
 */
public record TownsteadNeedLevelView(String needId, int value, int min, int max, int neutral, String band,
                                     boolean crisis, boolean enabled) {

    public static final String HUNGER = "townstead:hunger";
    public static final String THIRST = "townstead:thirst";
    public static final String ENERGY = "townstead:energy";
    public static final String TEMPERATURE = "townstead:temperature";

    public TownsteadNeedLevelView {
        needId = needId == null ? "" : needId;
        band = band == null ? "" : band.toLowerCase(Locale.ROOT);
    }

    /** The reading as a fraction of the scale, 0 at {@link #min()} and 1 at {@link #max()}. */
    public double fraction() {
        int range = max - min;
        return range <= 0 ? 0.0D : Math.max(0.0D, Math.min(1.0D, (value - min) / (double) range));
    }

    /**
     * Townstead's id for a need named the short way ({@code temperature}) or the full way. Empty for a
     * blank name; an unknown full id is returned as given so the caller's validation can name it.
     */
    public static Optional<String> canonicalNeed(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String id = raw.trim().toLowerCase(Locale.ROOT);
        if (id.indexOf(':') < 0) {
            id = switch (id) {
                // Fatigue is energy the other way up; the band words belong to the energy reading.
                case "fatigue", "rest" -> ENERGY;
                default -> "townstead:" + id;
            };
        }
        return Optional.of(id);
    }
}
