package dev.otectus.mcaquests.compat;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Townstead settings in effect for one world, as far as MCA: Quests needs them (1.8.2).
 *
 * <p>Townstead 0.8 lets a world switch whole systems off ({@code careers}, {@code work}, {@code shifts},
 * {@code hangouts}, ...) and keeps a per-need switch for hunger, thirst, temperature and fatigue. None of
 * that is a binding fact: the API is bound either way, and the switches can change while the server runs.
 * This is a snapshot of them, taken when a server starts, when a world loads, whenever Townstead reports a
 * change and on a slow reconciliation pass in case a change was missed.
 *
 * @param systems    every system id the installed Townstead says a world can switch off, in its order
 * @param disabled   the systems that are off in this world right now
 * @param needSwitch the per-need switches, keyed by need id ({@code townstead:hunger}); a need with no
 *                   entry has no switch Townstead reported, and counts as on
 */
public record TownsteadSettingsView(List<String> systems, Set<String> disabled, Map<String, Boolean> needSwitch) {

    /** What a Townstead without a settings API is assumed to run: everything. */
    public static final TownsteadSettingsView UNKNOWN = new TownsteadSettingsView(List.of(), Set.of(), Map.of());

    public TownsteadSettingsView {
        systems = List.copyOf(systems);
        disabled = Set.copyOf(disabled);
        needSwitch = Map.copyOf(needSwitch);
    }

    /** Whether a system runs. Unknown ids read as on, exactly as Townstead's own API answers. */
    public boolean systemEnabled(String system) {
        return system == null || !disabled.contains(system);
    }

    /** Whether a need's switch is on in this world; a need without a switch reads as on. */
    public boolean needEnabled(String needId) {
        return needId == null || needSwitch.getOrDefault(needId, Boolean.TRUE);
    }

    /** True when this Townstead names at least one system, i.e. its settings API actually answered. */
    public boolean known() {
        return !systems.isEmpty();
    }
}
