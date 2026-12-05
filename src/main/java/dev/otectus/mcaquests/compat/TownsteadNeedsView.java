package dev.otectus.mcaquests.compat;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * A villager's Townstead needs, normalised into MCA: Quests' own vocabulary (Townstead spec §2.3).
 *
 * <p>Field-for-field the public {@code TownsteadNeedsSnapshot}, with one addition: {@link #energy()},
 * the inverse of {@link #fatigue()}. Townstead stores fatigue where <em>lower is more rested</em>,
 * which is the opposite of how a quest reads ("rest until they have their energy back"), so pack
 * authors get both and can write whichever way round makes the definition legible.
 */
public record TownsteadNeedsView(
        int hunger,
        float saturation,
        float hungerExhaustion,
        int thirst,
        int quenched,
        float thirstExhaustion,
        int fatigue,
        boolean collapsed,
        boolean gated,
        Map<String, TownsteadNeedLevelView> levels,
        @javax.annotation.Nullable Integer bodyTemperatureTenths,
        @javax.annotation.Nullable Integer ambientTemperatureTenths) {

    /**
     * Townstead's "no body temperature" marker. Never stored: a reading carrying it becomes {@code null} at the
     * boundary, so a path that reads the temperature answers "missing" rather than a number a pack could compare
     * against -- Integer.MIN_VALUE read as tenths of a degree is the coldest thing there is.
     */
    public static final int NO_TEMPERATURE = Integer.MIN_VALUE;

    public TownsteadNeedsView {
        Map<String, TownsteadNeedLevelView> keyed = new java.util.LinkedHashMap<>();
        if (levels != null) {
            // Every level under Townstead's id and under its short name, so a path can say
            // needs.levels.temperature.band rather than needs.levels.townstead:temperature.band.
            levels.forEach((id, level) -> {
                keyed.put(id, level);
                int colon = id.indexOf(':');
                if (colon >= 0 && id.startsWith("townstead:")) {
                    keyed.putIfAbsent(id.substring(colon + 1), level);
                }
            });
        }
        levels = Map.copyOf(keyed);
        if (bodyTemperatureTenths != null && bodyTemperatureTenths == NO_TEMPERATURE) {
            bodyTemperatureTenths = null;
        }
        if (ambientTemperatureTenths != null && ambientTemperatureTenths == NO_TEMPERATURE) {
            ambientTemperatureTenths = null;
        }
    }

    /**
     * The shape before 1.8.2: the classic needs only. Townstead 0.7.x and every caller that has no
     * structured reading build this, and it carries no levels and no temperature.
     */
    public TownsteadNeedsView(int hunger, float saturation, float hungerExhaustion, int thirst, int quenched,
                              float thirstExhaustion, int fatigue, boolean collapsed, boolean gated) {
        this(hunger, saturation, hungerExhaustion, thirst, quenched, thirstExhaustion, fatigue, collapsed, gated,
                Map.of(), null, null);
    }

    /** One need's structured reading (1.8.2), by Townstead id or short name; empty when not published. */
    public Optional<TownsteadNeedLevelView> level(String need) {
        return TownsteadNeedLevelView.canonicalNeed(need).map(levels::get);
    }

    /**
     * Body temperature in tenths of a degree Celsius, only when Townstead simulates it for this villager.
     * Empty for a missing reading and for a disabled temperature need, never a placeholder number.
     */
    public OptionalInt bodyTemperature() {
        Optional<TownsteadNeedLevelView> level = level(TownsteadNeedLevelView.TEMPERATURE);
        if (bodyTemperatureTenths == null || level.isEmpty() || !level.get().enabled()) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(bodyTemperatureTenths);
    }

    /**
     * Body temperature in degrees Celsius for a path ({@code needs.temperature}), or {@code null} -- which a
     * query reads as missing -- when Townstead is not simulating it for this villager (1.8.2).
     */
    @javax.annotation.Nullable
    public Double temperature() {
        OptionalInt tenths = bodyTemperature();
        return tenths.isPresent() ? tenths.getAsInt() / 10.0D : null;
    }

    /**
     * The ranges Townstead keeps these needs in. Every one is asserted by the binding probe against the
     * real jar rather than trusted, because a widened range would not fail anything loudly -- it would
     * quietly clamp every reward short and drift every threshold in the bundled content.
     *
     * <p>They are not all the same, which is exactly why they are written down: hunger runs to 100 while
     * thirst and fatigue run to 20, so "restore 50" means something very different depending on which
     * need is being asked about.
     */
    public static final int HUNGER_MAX = 100;
    public static final int THIRST_MAX = 20;
    public static final int QUENCHED_MAX = 20;

    /** The fatigue ceiling, and so the zero point for {@link #energy()}: lower fatigue is more rested. */
    public static final int FATIGUE_MAX = 20;

    /** Rested-ness on a rising scale: {@code FATIGUE_MAX} when fully rested, {@code 0} when spent. */
    public int energy() {
        return FATIGUE_MAX - fatigue;
    }

    /** True when thirst is actually being simulated — Townstead gates it behind a thirst mod. */
    public boolean thirstActive() {
        return !gated;
    }
}
