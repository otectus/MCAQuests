package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.bountiful.BountifulCompat;
import dev.otectus.mcaquests.compat.bountiful.BountifulHookProbe;
import dev.otectus.mcaquests.compat.capitals.CapitalsCompat;
import dev.otectus.mcaquests.compat.iceandfire.IceAndFireCompat;
import dev.otectus.mcaquests.compat.mca.McaBinding;
import dev.otectus.mcaquests.compat.mca.McaDialogueHookProbe;
import dev.otectus.mcaquests.compat.mca.McaGiftHookProbe;
import dev.otectus.mcaquests.compat.mca.McaHandles;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The one place that knows which optional mods are installed and what they give us.
 *
 * <p>Before this existed each integration answered for itself in its own vocabulary, so there was no
 * way to ask "is this content available?" without naming the mod that provides it — which is exactly
 * what a quest condition, an unresolved target and a status command all need to do generically.
 *
 * <p>A singleton rather than a static holder because {@link #get()} reads better at the call sites
 * that matter ({@code CompatRegistry.get().has("townstead", "read_needs")}) and because the tests
 * want an instance to reason about. Registration order is preserved so {@code compat status} prints
 * the same list every time.
 *
 * <p><b>Thread-safety.</b> Providers are registered once during mod construction and never removed;
 * {@link #reprobeAll} runs on the server thread. Reads are lock-free over a map that is only ever
 * replaced whole.
 */
public final class CompatRegistry {

    private static final CompatRegistry INSTANCE = new CompatRegistry();

    /**
     * Operator-facing health summary for an optional mixin or integration hook (HV-01).
     */
    public record HookHealth(
            String providerId,
            String hookId,
            String status,
            String detectedRoot,
            String loadedVersion,
            String failedDescriptor,
            String activeFallback) {

        public String formatLine() {
            StringBuilder sb = new StringBuilder()
                    .append(providerId).append('/').append(hookId)
                    .append(" status=").append(status)
                    .append(" root=").append(detectedRoot.isEmpty() ? "-" : detectedRoot)
                    .append(" version=").append(loadedVersion.isEmpty() ? "-" : loadedVersion)
                    .append(" fallback=").append(activeFallback.isEmpty() ? "none" : activeFallback);
            if (!failedDescriptor.isEmpty()) {
                sb.append(" failed=").append(failedDescriptor);
            }
            return sb.toString();
        }
    }

    private volatile Map<String, CompatProvider> providers = Map.of();
    private volatile int reprobeCount;
    private final Map<String, String> reportedFailures = new ConcurrentHashMap<>();

    private CompatRegistry() {
    }

    public static CompatRegistry get() {
        return INSTANCE;
    }

    /**
     * Registers the built-in adapters. Called from the {@code McaQuests} constructor, before anything
     * can read the registry — a provider that is not registered by then would silently answer "no"
     * to every question asked of it.
     */
    public static void bootstrap() {
        CompatRegistry registry = get();
        registry.register(new TownsteadCompatProvider());
        registry.register(new McaCompatProvider());
        registry.register(new FtbqCompatProvider());
        registry.register(new IceAndFireCompat());
        registry.register(new BountifulCompat());
        registry.register(new CapitalsCompat());
        registry.register(new KingdomCompatProvider());
        registry.register(new CrimeCompatProvider());
        registry.register(new dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge());
        registry.register(new dev.otectus.mcaquests.compat.runic.RunicSkillsCompat());
        registry.register(new dev.otectus.mcaquests.compat.runic.RunicClassesCompat());
        registry.register(new dev.otectus.mcaquests.compat.runic.RunicRacesCompat());
        registry.register(new dev.otectus.mcaquests.compat.runic.RunicGodsCompat());
        registry.register(new dev.otectus.mcaquests.compat.runic.RpgLoreCompat());
        registry.register(new dev.otectus.mcaquests.compat.immersive.ImmersiveCraftingCompat());
        FutureIntegrationContracts.registerAll(registry);
    }

    /** Adds a provider, replacing any earlier one with the same {@link CompatProvider#id()}. */
    public synchronized void register(CompatProvider provider) {
        Map<String, CompatProvider> next = new LinkedHashMap<>(providers);
        next.put(provider.id(), provider);
        providers = Collections.unmodifiableMap(next);
    }

    /** Every registered provider, in registration order. */
    public Collection<CompatProvider> providers() {
        return providers.values();
    }

    public Optional<CompatProvider> provider(String providerId) {
        if (providerId == null) {
            return Optional.empty();
        }
        String normalised = providerId.toLowerCase(java.util.Locale.ROOT);
        if (KingdomIntegration.LEGACY_MOD_ID.equals(normalised)) {
            normalised = KingdomIntegration.MOD_ID;
        }
        CompatProvider exact = providers.get(providerId);
        return Optional.ofNullable(exact != null ? exact : providers.get(normalised));
    }

    /** True when {@code providerId} is registered and declares {@code capabilityId} as present. */
    public boolean has(String providerId, String capabilityId) {
        return provider(providerId).map(p -> p.has(capabilityId)).orElse(false);
    }

    /** The provider that owns a resource namespace, if one claims it. */
    public Optional<CompatProvider> forNamespace(String namespace) {
        for (CompatProvider provider : providers.values()) {
            if (provider.namespaces().contains(namespace)) {
                return Optional.of(provider);
            }
        }
        return Optional.empty();
    }

    /**
     * Why an id cannot be resolved, in words a player can act on: the mod's own name when we know
     * which mod it belongs to, and the bare namespace when we do not. Never the raw id alone — "%s is
     * not available" reading "iceandfire:hydra is not available" tells a player nothing they can do.
     */
    public Component describeMissing(ResourceLocation id) {
        Object subject = forNamespace(id.getNamespace())
                .<Object>map(CompatProvider::displayName)
                .orElse(id.getNamespace());
        return Component.translatable("mcaquests.objective.unavailable.compat", subject);
    }

    /**
     * Re-probes every provider. {@code cause} is logged at debug only — this runs on every world load
     * and every {@code /reload}, and a line per reload is noise on a server that is working.
     *
     * <p>A provider that throws is reported once and skipped: a broken adapter must not take the
     * reload with it.
     */
    public void reprobeAll(String cause, @Nullable RegistryAccess access) {
        for (CompatProvider provider : providers.values()) {
            try {
                provider.reprobe(access);
            } catch (Throwable t) {
                reportFailureOnce(provider.id(), loadedModVersion(provider.id()),
                        "reprobe failed (" + cause + "): " + t.getClass().getSimpleName(), t);
            }
        }
        reprobeCount++;
        McaQuests.LOGGER.debug("[MCA: Quests] Re-probed {} compat provider(s) after {}.",
                providers.size(), cause);
    }

    /**
     * Records and logs a failure at most once per {@code (providerId, version)} pair so repeated
     * reloads or frames cannot spam the server log (HV-01). Returns {@code true} only on the first
     * report for that key.
     */
    public boolean reportFailureOnce(String providerId, @Nullable String version,
                                     String reason, @Nullable Throwable cause) {
        String normProvider = providerId == null ? "unknown" : providerId;
        String normVersion = (version == null || version.isBlank()) ? "unknown" : version;
        String key = normProvider + "@" + normVersion;
        String safeReason = reason == null ? "unknown failure" : reason;
        if (reportedFailures.putIfAbsent(key, safeReason) != null) {
            return false;
        }
        if (cause != null) {
            McaQuests.LOGGER.warn("[MCA: Quests] Compat '{}' (version {}): {}",
                    normProvider, normVersion, safeReason, cause);
        } else {
            McaQuests.LOGGER.warn("[MCA: Quests] Compat '{}' (version {}): {}",
                    normProvider, normVersion, safeReason);
        }
        return true;
    }

    public Optional<String> cachedFailure(String providerId, @Nullable String version) {
        String normProvider = providerId == null ? "unknown" : providerId;
        String normVersion = (version == null || version.isBlank()) ? "unknown" : version;
        return Optional.ofNullable(reportedFailures.get(normProvider + "@" + normVersion));
    }

    public void clearFailureCacheForTest() {
        reportedFailures.clear();
    }

    /** Returns the installed mod version string for {@code modId}, or {@code "-"} when unavailable. */
    public static String loadedModVersion(String modId) {
        if (modId == null || modId.isBlank()) {
            return "-";
        }
        try {
            ModList list = ModList.get();
            if (list == null) {
                return "-";
            }
            return list.getModContainerById(modId)
                    .map(c -> c.getModInfo().getVersion().toString())
                    .orElse("-");
        } catch (Throwable t) {
            return "-";
        }
    }

    /** Collects the unified optional-hook health table from preflight/post-apply probes (HV-01). */
    public List<HookHealth> hookHealth() {
        List<HookHealth> out = new ArrayList<>(5);
        McaBinding.Resolution mcaRes = McaHandles.resolution();
        String mcaRoot = mcaRes.root() == null ? "-" : mcaRes.root();
        String mcaVer = !McaGiftHookProbe.loadedVersion().isEmpty()
                ? McaGiftHookProbe.loadedVersion()
                : (!McaDialogueHookProbe.loadedVersion().isEmpty()
                        ? McaDialogueHookProbe.loadedVersion()
                        : loadedModVersion("mca"));
        String giftStatus = McaGiftHookProbe.applied() ? "APPLIED"
                : (!McaGiftHookProbe.failedDescriptor().isEmpty() ? "FAILED"
                        : (McaGiftHookProbe.mcaPresent() || mcaRes.status() != McaBinding.Status.ABSENT
                                ? "NOT_APPLIED" : "ABSENT"));
        out.add(new HookHealth("mca", "gift_delivery", giftStatus, mcaRoot, mcaVer,
                McaGiftHookProbe.applied() ? "" : McaGiftHookProbe.failedDescriptor(),
                McaGiftHookProbe.activeFallback()));

        String dialogueStatus = McaDialogueHookProbe.wasObserved() ? "OBSERVED"
                : (McaDialogueHookProbe.applied() ? "APPLIED"
                        : (!McaDialogueHookProbe.failedDescriptor().isEmpty() ? "FAILED"
                                : (mcaRes.status() != McaBinding.Status.ABSENT ? "NOT_APPLIED" : "ABSENT")));
        out.add(new HookHealth("mca", "dialogue_signal", dialogueStatus, mcaRoot, mcaVer,
                McaDialogueHookProbe.applied() ? "" : McaDialogueHookProbe.failedDescriptor(),
                McaDialogueHookProbe.activeFallback()));

        BountifulHookProbe.State bState = BountifulHookProbe.state();
        String bVer = !BountifulHookProbe.loadedVersion().isEmpty()
                ? BountifulHookProbe.loadedVersion() : loadedModVersion("bountiful");
        String bFailed = bState == BountifulHookProbe.State.APPLIED ? ""
                : (!BountifulHookProbe.failedDescriptor().isEmpty()
                        ? BountifulHookProbe.failedDescriptor() : BountifulHookProbe.reason());
        out.add(new HookHealth("bountiful", "cash_in", bState.name(), "-", bVer, bFailed,
                bState == BountifulHookProbe.State.APPLIED ? "none" : "data_only"));

        appendMapAtlasesHookHealth(out);
        return List.copyOf(out);
    }

    /**
     * Reads Map Atlases hook state reflectively so {@code CompatRegistry} never statically links
     * {@code compat/mapatlases/} (NoMapAtlasesStaticLinkTest / HV-01).
     */
    private void appendMapAtlasesHookHealth(List<HookHealth> out) {
        String loadedVer = loadedModVersion("map_atlases");
        String atlasBranch = "-";
        boolean screenApplied = false;
        boolean handApplied = false;
        String screenFailed = "";
        String handFailed = "";
        try {
            Class<?> cls = Class.forName("dev.otectus.mcaquests.compat." + "mapatlases" + ".AtlasHookState");
            String probeVer = String.valueOf(cls.getMethod("loadedVersion").invoke(null));
            if (!probeVer.isEmpty()) {
                loadedVer = probeVer;
            }
            String branch = String.valueOf(cls.getMethod("detectedBranch").invoke(null));
            if (!branch.isEmpty()) {
                atlasBranch = branch;
            }
            screenApplied = Boolean.TRUE.equals(cls.getMethod("applied").invoke(null));
            handApplied = Boolean.TRUE.equals(cls.getMethod("handApplied").invoke(null));
            String fd = String.valueOf(cls.getMethod("failedDescriptor").invoke(null));
            String sf = String.valueOf(cls.getMethod("failure").invoke(null));
            screenFailed = !fd.isEmpty() ? fd : sf;
            handFailed = String.valueOf(cls.getMethod("handFailure").invoke(null));
        } catch (Throwable ignored) {
            // Leave defaults when the optional class cannot be queried.
        }
        String screenStatus = screenApplied ? "APPLIED" : ("-".equals(loadedVer) ? "ABSENT" : "DISABLED");
        out.add(new HookHealth("map_atlases", "screen_overlay", screenStatus, atlasBranch, loadedVer,
                screenApplied || "-".equals(loadedVer) ? "" : screenFailed,
                screenApplied ? "none" : "vanilla_waypoint_fallback"));
        String handStatus = handApplied ? "APPLIED" : ("-".equals(loadedVer) ? "ABSENT" : "DISABLED");
        out.add(new HookHealth("map_atlases", "hand_overlay", handStatus, atlasBranch, loadedVer,
                handApplied || "-".equals(loadedVer) ? "" : handFailed,
                handApplied ? "none" : "screen_only"));
    }

    /** How many times {@link #reprobeAll} has run. Diagnostics and tests only. */
    public int reprobeCount() {
        return reprobeCount;
    }

    /** Test seam: drop every registered provider. Production never removes one. */
    public synchronized void clearForTest() {
        providers = Map.of();
        reprobeCount = 0;
        reportedFailures.clear();
    }

    /** Every provider whose status is worth mentioning, for a one-line startup summary. */
    public List<CompatProvider> installed() {
        return providers.values().stream()
                .filter(provider -> provider.status() != CompatStatus.ABSENT)
                .toList();
    }
}
