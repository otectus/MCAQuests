package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Whether a Townstead feature can run in <em>this world</em>, separate from whether it bound (1.8.2).
 *
 * <p>Binding answers "does the installed Townstead have this method"; that is {@link TownsteadBridge} and its
 * capabilities. Townstead 0.8 adds a second, independent question: a world can switch whole systems off --
 * careers, work, shifts, hangouts, spirit, the calendar -- and each need has its own switch. A bound API over a
 * world with careers switched off still answers profession reads, but nothing advances, so a profession quest
 * offered there could never be finished. This class keeps the world's switches and says which feature they stop.
 *
 * <h2>The layers, from broadest to narrowest</h2>
 * <ol>
 *   <li>Townstead absent, or an API generation this build cannot use -- the bridge's status.</li>
 *   <li>A capability unbound or broken by linkage drift -- the bridge's capabilities.</li>
 *   <li>Bound, but the system switched off in this world -- {@link #blocker}, here.</li>
 *   <li>Available, but the particular villager, career, item or building unavailable -- each objective.</li>
 * </ol>
 *
 * <h2>When the switches are read</h2>
 *
 * <p>When a server starts, when the Overworld loads, whenever Townstead reports a change, and on a slow
 * reconciliation pass in case a report was missed. Townstead does not report the settings a world loads with,
 * so subscribing alone would leave every world with its defaults until somebody changed something.
 *
 * <h2>What a switched-off system does to content</h2>
 *
 * <p>A new offer that needs it is withheld with the reason. An accepted quest, project or situation that needs
 * it pauses through the ordinary suspension path: progress, baselines and frozen targets are kept and its
 * deadline stops. Switching the system back on resumes it where it stopped -- nothing is re-baselined and no
 * transition is replayed -- because suspension is decided afresh on every pass rather than written down.
 *
 * <p>Townstead's own {@code quests} system switches its quest ledger, not anybody else's quests, and is never
 * consulted here: it must not become an off switch for MCA: Quests.
 *
 * <p>Nothing Townstead-typed is held here; the snapshot is MCA: Quests' own {@link TownsteadSettingsView}, read
 * through the bridge, so this class loads on a server that has never heard of Townstead.
 */
public final class TownsteadFeatureAvailability {

    // Townstead 0.8.0's system ids, as SettingsApi.systems() lists them. A later Townstead may add more; any id
    // a definition names is checked against what the installed Townstead reports, not against this list.
    public static final String CAREERS = "careers";
    public static final String WORK = "work";
    public static final String FARMING = "farming";
    public static final String FISHING = "fishing";
    public static final String SHEPHERDING = "shepherding";
    public static final String SHIFTS = "shifts";
    public static final String HANGOUTS = "hangouts";
    public static final String REACTIONS = "reactions";
    public static final String ROOTS = "roots";
    public static final String CHRONICLES = "chronicles";
    public static final String POLITICS = "politics";
    public static final String SPIRIT = "spirit";
    public static final String CALENDAR = "calendar";

    /** How often, in server ticks, the switches are re-read in case a change report was missed. */
    static final int RECONCILE_TICKS = 200;

    private record Snapshot(@Nullable MinecraftServer server, TownsteadSettingsView settings, boolean read) {
    }

    private static volatile Snapshot current = new Snapshot(null, TownsteadSettingsView.UNKNOWN, false);
    private static final AtomicLong REVISION = new AtomicLong();
    private static volatile boolean loggedUnknown;

    private TownsteadFeatureAvailability() {
    }

    /**
     * Re-reads the world's switches. Returns true when they changed, in which case the revision moves on and
     * every view built from the old answer is refreshed by the caller.
     */
    public static boolean refresh(@Nullable MinecraftServer server) {
        if (server == null) {
            return false;
        }
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        Optional<TownsteadSettingsView> read = bridge.has(TownsteadCapability.READ_SETTINGS)
                ? bridge.settings(server) : Optional.empty();
        Snapshot before = current;
        TownsteadSettingsView settings = read.orElse(TownsteadSettingsView.UNKNOWN);
        Snapshot after = new Snapshot(server, settings, read.isPresent());
        current = after;
        if (read.isEmpty() && bridge.isAvailable() && !loggedUnknown) {
            loggedUnknown = true;
            McaQuests.LOGGER.info("[MCA: Quests] This Townstead does not report its world settings ({}); every "
                    + "Townstead system is assumed to be on, as before 1.8.2.", bridge.bindingPath());
        }
        boolean changed = before.server() != server || before.read() != after.read()
                || !before.settings().disabled().equals(settings.disabled())
                || !before.settings().needSwitch().equals(settings.needSwitch());
        if (changed) {
            REVISION.incrementAndGet();
            if (before.server() == server && !settings.disabled().isEmpty()) {
                McaQuests.LOGGER.info("[MCA: Quests] Townstead systems switched off in this world: {}. Content needing "
                        + "them is withheld, and anything already under way pauses with its progress kept.",
                        settings.disabled());
            }
        }
        return changed;
    }

    /** Townstead reported a settings change (World Setup, the switchboard command, a modpack reload). */
    public static void onSettingsChanged(MinecraftServer server, Set<String> changedKeys, Set<String> systemsOn,
                                         Set<String> systemsOff) {
        if (refresh(server)) {
            McaQuests.LOGGER.debug("[MCA: Quests] Townstead settings changed (on {}, off {}, {} keys)", systemsOn,
                    systemsOff, changedKeys.size());
            CompatLifecycleEvents.refreshOpenViews(server);
        }
    }

    /** The slow pass for a change report that never came. Cheap: a handful of switch reads. */
    public static void reconcile(MinecraftServer server) {
        if (TownsteadBridge.Holder.get().has(TownsteadCapability.READ_SETTINGS) && refresh(server)) {
            CompatLifecycleEvents.refreshOpenViews(server);
        }
    }

    /** Forgets the snapshot; the next server reads its own. */
    public static void clear() {
        current = new Snapshot(null, TownsteadSettingsView.UNKNOWN, false);
        REVISION.incrementAndGet();
    }

    /**
     * Moves on every time the answer could have changed. Anything that caches a decision made here keys it on
     * this as well as on the reload generation.
     */
    public static long revision() {
        return REVISION.get();
    }

    /** Test seam: settings to answer with, whatever server is running; {@code null} restores normal behaviour. */
    @Nullable
    private static volatile TownsteadSettingsView testSettings;

    public static void setForTest(@Nullable TownsteadSettingsView settings) {
        testSettings = settings;
        REVISION.incrementAndGet();
    }

    /** The switches for the running server, or "everything on" when they are unknown or belong to another one. */
    public static TownsteadSettingsView settings() {
        TownsteadSettingsView forced = testSettings;
        if (forced != null) {
            return forced;
        }
        Snapshot snapshot = current;
        MinecraftServer running = ServerLifecycleHooks.getCurrentServer();
        return snapshot.server() != null && snapshot.server() == running ? snapshot.settings()
                : TownsteadSettingsView.UNKNOWN;
    }

    /** True when the running server's Townstead reported its settings at all. */
    public static boolean settingsKnown() {
        if (testSettings != null) {
            return testSettings.known();
        }
        Snapshot snapshot = current;
        return snapshot.read() && snapshot.server() == ServerLifecycleHooks.getCurrentServer();
    }

    public static boolean systemEnabled(String system) {
        return settings().systemEnabled(system);
    }

    public static boolean needEnabled(String needId) {
        return settings().needEnabled(needId);
    }

    /**
     * What stops one Townstead feature in this world, if anything.
     *
     * @param systems Townstead system ids the feature needs
     * @param needs   Townstead need ids whose switch the feature needs
     */
    public static Optional<Blocker> blocker(Collection<String> systems, Collection<String> needs) {
        if ((systems == null || systems.isEmpty()) && (needs == null || needs.isEmpty())) {
            return Optional.empty();
        }
        if (!McaQuestsConfig.COMMON.townsteadEnabled.get()) {
            return Optional.empty();
        }
        TownsteadSettingsView settings = settings();
        for (String system : systems) {
            if (!settings.systemEnabled(system)) {
                return Optional.of(new Blocker(Blocker.Kind.SYSTEM_OFF, system));
            }
        }
        for (String need : needs) {
            if (!settings.needEnabled(need)) {
                return Optional.of(new Blocker(Blocker.Kind.NEED_OFF, need));
            }
        }
        return Optional.empty();
    }

    /** Every system the running server's Townstead reports, for diagnostics. Empty when unknown. */
    public static List<String> knownSystems() {
        return settings().systems();
    }

    /**
     * One reason a Townstead feature cannot run in this world.
     *
     * @param id the system id, or the need id
     */
    public record Blocker(Kind kind, String id) {

        public enum Kind {
            /** A whole Townstead system is switched off in this world. */
            SYSTEM_OFF,
            /** One need's switch is off in this world. */
            NEED_OFF
        }

        /** The sentence a player sees on a paused quest or a withheld offer. */
        public Component reason() {
            return switch (kind) {
                case SYSTEM_OFF -> Component.translatable("mcaquests.townstead.paused.system_off", systemName(id));
                case NEED_OFF -> Component.translatable("mcaquests.townstead.paused.need_off", needName(id));
            };
        }

        /** The same, for a log line or {@code /mcaquests debug}. */
        public String describe() {
            return (kind == Kind.SYSTEM_OFF ? "system '" : "need '") + id + "' is switched off in this world";
        }
    }

    /** Townstead's own name for a system when the client has Townstead's language file, else the id. */
    public static Component systemName(String system) {
        return Component.translatableWithFallback("townstead.configuration.systems." + system, system);
    }

    /** This mod's name for a need, by Townstead id. */
    public static Component needName(String needId) {
        String path = needId.indexOf(':') >= 0 ? needId.substring(needId.indexOf(':') + 1) : needId;
        return Component.translatableWithFallback("mcaquests.townstead.need." + path, path);
    }
}
