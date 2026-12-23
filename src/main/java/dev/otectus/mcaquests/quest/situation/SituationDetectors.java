package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.VillageFoodReading;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalKeys;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData;
import dev.otectus.mcaquests.quest.situation.trigger.LowFoodTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Translates world state into {@link TriggerSignal}s for {@link SituationManager} (the "Living Village"
 * phase, 0.8.0). Two entry points:
 *
 * <ul>
 *   <li>{@link #onVillagerDeath} — event-driven, called from the {@code LivingDeathEvent} hook.</li>
 *   <li>{@link #scan} — the periodic sweep of villages near online players for tick-driven conditions
 *       (active raid, low food, nightfall, infected residents, missing kin).</li>
 * </ul>
 *
 * <p>Detection is intentionally player-proximity-driven: situations only matter where players are, and
 * this bounds the per-tick work. All MCA access goes through {@link McaCompat}; moon/night math is plain
 * vanilla. The throttle in {@link SituationManager} keeps repeated signals from spamming situations.
 */
public final class SituationDetectors {

    /** How far from a player to look for a village to scan. */
    private static final int DETECTION_RADIUS = 128;

    /**
     * Thresholds for the two MCA-only detectors (spec 10.3). The holds are counted in <em>sweeps</em>
     * rather than ticks because that is the unit this scan actually has; two sightings is enough to
     * tell a villager who is stranded from one who was walking past.
     */
    private static final int STRANDED_DISTANCE = 96;
    private static final int STRANDED_HOLD_SCANS = 2;
    private static final int HOSTILE_COUNT = 3;
    private static final int HOSTILE_RADIUS = 16;
    private static final int HOSTILE_HOLD_SCANS = 2;
    /** Max loaded residents scanned for {@code missing_kin} per village per pass (rotating cursor, MQ-007). */
    static final int MISSING_KIN_RESIDENTS_PER_PASS = 16;

    /** Round-robin cursor over online players so capped scans never starve later-joining players (MQ-008). */
    private static int playerScanCursor;
    /** Round-robin cursor over loaded village residents for {@code missing_kin} checks (MQ-007). */
    private static int missingKinResidentCursor;

    private SituationDetectors() {
    }

    /** Clears per-server round-robin cursors on server stop / test isolation. */
    public static void resetScanCursors() {
        playerScanCursor = 0;
        missingKinResidentCursor = 0;
    }

    /** Emits a {@code villager_death} signal for an MCA villager that just died (if it has a village). */
    public static void onVillagerDeath(MinecraftServer server, ServerLevel level, Entity dead) {
        if (!McaQuestsConfig.COMMON.enableSituations.get()) {
            return;
        }
        OptionalInt villageId = McaCompat.getHomeVillageId(dead);
        if (villageId.isEmpty()) {
            return;
        }
        UUID familyRoot = McaCompat.getFamilyRootId(dead).orElse(null);
        SituationManager.onSignal(server,
                TriggerSignal.villagerDeath(level, villageId.getAsInt(), dead.getUUID(), familyRoot));
    }

    /** Sweeps every village near an online player once, emitting any tick-driven signals it detects. */
    public static void scan(MinecraftServer server) {
        if (!McaQuestsConfig.COMMON.enableSituations.get()) {
            return;
        }
        long rotation = server.overworld().getGameTime();
        boolean openedPass = McaCompat.beginLookupPass();
        try {
            for (VillagePlace place : villagesNearPlayers(server, true)) {
                scanVillage(server, place.level(), place.villageId());
                TownsteadSituationDetector.scanVillage(server, place.level(), place.villageId(), rotation);
            }
        } finally {
            McaCompat.endLookupPass(openedPass);
        }
    }

    /**
     * The villages one sweep would visit: the nearest to each online player, each once, capped by
     * {@code townsteadMaxVillagesPerPass}. Side-effect-free for read-only callers such as Townstead
     * event routing; periodic {@link #scan} advances the round-robin cursor via
     * {@link #villagesNearPlayers(MinecraftServer, boolean)}.
     */
    public static List<VillagePlace> villagesNearPlayers(MinecraftServer server) {
        return villagesNearPlayers(server, false);
    }

    static List<VillagePlace> villagesNearPlayers(MinecraftServer server, boolean advanceCursor) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            return List.of();
        }
        int budget = Math.max(1, McaQuestsConfig.COMMON.townsteadMaxVillagesPerPass.get());
        int start = advanceCursor ? Math.floorMod(playerScanCursor, players.size()) : 0;
        Set<String> scanned = new HashSet<>();
        List<VillagePlace> out = new ArrayList<>();
        int nextCursor = start;
        boolean hitBudget = false;
        for (int i = 0; i < players.size(); i++) {
            int idx = (start + i) % players.size();
            if (scanned.size() >= budget) {
                nextCursor = idx;
                hitBudget = true;
                break;
            }
            ServerPlayer player = players.get(idx);
            ServerLevel level = player.serverLevel();
            OptionalInt villageId = McaCompat.findNearestVillageId(level, player.blockPosition(), DETECTION_RADIUS);
            if (villageId.isEmpty()) {
                continue;
            }
            String key = level.dimension().location() + "#" + villageId.getAsInt();
            if (scanned.add(key)) {
                out.add(new VillagePlace(level, villageId.getAsInt()));
                if (scanned.size() >= budget) {
                    nextCursor = (idx + 1) % players.size();
                    hitBudget = true;
                    break;
                }
            }
        }
        if (advanceCursor) {
            playerScanCursor = hitBudget ? nextCursor : 0;
        }
        return out;
    }

    /**
     * Pure round-robin selection helper over an arbitrary sequence of distinct keys (unit-tested for MQ-008).
     */
    static <T> RoundRobinSlice<T> selectRoundRobin(List<T> items, int budget, int startCursor) {
        if (items.isEmpty() || budget <= 0) {
            return new RoundRobinSlice<>(List.of(), 0);
        }
        int size = items.size();
        int start = Math.floorMod(startCursor, size);
        List<T> picked = new ArrayList<>(Math.min(budget, size));
        Set<T> seen = new HashSet<>();
        int nextCursor = 0;
        boolean hitBudget = false;
        for (int i = 0; i < size; i++) {
            int idx = (start + i) % size;
            T item = items.get(idx);
            if (item != null && seen.add(item)) {
                picked.add(item);
                if (picked.size() >= budget) {
                    nextCursor = (idx + 1) % size;
                    hitBudget = true;
                    break;
                }
            }
        }
        return new RoundRobinSlice<>(List.copyOf(picked), hitBudget ? nextCursor : 0);
    }

    record RoundRobinSlice<T>(List<T> items, int nextCursor) {
    }

    private static void scanVillage(MinecraftServer server, ServerLevel level, int villageId) {
        McaCompat.villageCenter(level, villageId).ifPresent(center -> {
            if (McaCompat.isRaidActive(level, center)) {
                SituationManager.onSignal(server, TriggerSignal.raid(level, villageId));
            }
        });
        scanLowFood(server, level, villageId);
        if (isNight(level)) {
            SituationManager.onSignal(server, TriggerSignal.night(level, villageId, isFullMoon(level)));
        }

        UUID infectedVillager = null;
        float infectionProgress = 0f;
        UUID missingKinRoot = null;
        UUID missingKinVillager = null;
        boolean checkMissingKin = wants(SituationSignalType.MISSING_KIN);
        List<Entity> residents = McaCompat.loadedVillageResidents(level, villageId);
        int residentCount = residents.size();
        int missingKinChecked = 0;
        int missingKinStart = residentCount == 0 ? 0 : Math.floorMod(missingKinResidentCursor, residentCount);
        for (int i = 0; i < residentCount; i++) {
            Entity resident = residents.get((missingKinStart + i) % residentCount);
            if (infectedVillager == null) {
                float progress = McaCompat.getInfectionProgress(resident);
                if (progress > 0f) {
                    infectedVillager = resident.getUUID();
                    infectionProgress = progress;
                }
            }
            if (checkMissingKin && missingKinRoot == null && missingKinChecked < MISSING_KIN_RESIDENTS_PER_PASS) {
                missingKinChecked++;
                if (McaCompat.hasMissingRelative(level, resident)) {
                    missingKinRoot = McaCompat.getFamilyRootId(resident).orElse(resident.getUUID());
                    missingKinVillager = resident.getUUID();
                }
            }
            if (infectedVillager != null && (!checkMissingKin || missingKinRoot != null
                    || missingKinChecked >= MISSING_KIN_RESIDENTS_PER_PASS)) {
                break;
            }
        }
        if (checkMissingKin && residentCount > 0 && missingKinChecked > 0) {
            missingKinResidentCursor = (missingKinStart + missingKinChecked) % residentCount;
        }
        if (infectedVillager != null) {
            SituationManager.onSignal(server,
                    TriggerSignal.infection(level, villageId, infectedVillager, infectionProgress));
        }
        if (missingKinRoot != null) {
            SituationManager.onSignal(server, TriggerSignal.missingKin(level, villageId,
                    missingKinVillager, missingKinRoot));
        }
        if (wants(SituationSignalType.VILLAGER_STRANDED)) {
            scanStranded(server, level, villageId);
        }
        if (wants(SituationSignalType.HOSTILES_NEAR_HOME)) {
            scanHostilesNearHome(server, level, villageId);
        }
    }

    /** Consecutive complete scans a threshold crossing must hold for before it is a shortage (2.0.5). */
    static final int LOW_FOOD_CONFIRM_SCANS = 2;
    /** The shortest gap between two complete readings after which they are no longer compared (2.0.5). */
    static final long LOW_FOOD_MIN_CONTINUITY_TICKS = 600L;

    /** What one food observation did to a village's food watch. */
    public enum FoodDecision {
        /** First complete reading for this village: recorded, nothing fires. */
        SEED,
        /** The storage read is not the one the watch was taken from: reseeded, nothing fires. */
        RESEED_STORAGE_CHANGED,
        /** Too long since the last comparable reading: reseeded, nothing fires. */
        RESEED_GAP,
        /** Comparable reading that crossed no threshold downward: the baseline follows it. */
        UPDATE,
        /** Comparable reading that crossed a threshold, waiting for the next scan to confirm it. */
        PENDING,
        /** A confirmed crossing: a {@code low_food} signal is emitted. */
        SIGNAL,
        /** Confirmed absence of food storage: the watch is dropped, nothing fires. */
        ABSENT,
        /** Partial or unavailable reading: never compared; any pending crossing is withdrawn. */
        UNKNOWN
    }

    /** The outcome of {@link #observeLowFood}: the decision and, for a signal, the reading it fell from. */
    public record FoodObservation(FoodDecision decision, int previousFood, int currentFood) {
        public boolean signals() {
            return decision == FoodDecision.SIGNAL;
        }
    }

    /**
     * Emits {@code low_food} only for a confirmed drop in a village's stored food from above a loaded
     * {@link LowFoodTrigger}'s threshold to at or below it (2.0.4; reworked 2.0.5).
     *
     * <p>Readings come from {@link McaCompat#readVillageFood}. Only a complete reading of the same
     * storage, taken within the continuity window of the last one, is compared; anything else seeds or
     * is ignored. See {@link #observeLowFood}.
     */
    private static void scanLowFood(MinecraftServer server, ServerLevel level, int villageId) {
        List<SituationDefinition> defs = SituationRegistry.all().stream()
                .filter(SituationDefinition::enabled)
                .filter(def -> def.trigger() instanceof LowFoodTrigger)
                .toList();
        if (defs.isEmpty()) {
            return;
        }
        List<Integer> thresholds = defs.stream()
                .map(def -> ((LowFoodTrigger) def.trigger()).threshold())
                .distinct()
                .sorted()
                .toList();
        long now = server.overworld().getGameTime();
        VillageFoodReading reading = McaCompat.readVillageFood(level, villageId);
        TownsteadSignalStateSavedData state = TownsteadSignalStateSavedData.get(server);
        String villageKey = TownsteadSignalKeys.village(level, villageId);
        TownsteadSignalStateSavedData.FoodWatch before = state.foodWatch(villageKey);
        FoodObservation observation = observeLowFood(state, villageKey, reading, thresholds, now,
                continuityTicks(McaQuestsConfig.COMMON.situationDetectionIntervalTicks.get()));
        if (SituationTrace.enabled()) {
            String center = McaCompat.villageCenter(level, villageId).map(BlockPos::toShortString).orElse("?");
            SituationTrace.observe("food|" + villageKey,
                    observation.decision() + "|" + reading.status() + "|" + reading.fingerprint()
                            + "|" + reading.physicalFood(),
                    now,
                    "low_food scan tick={} dim={} village={} center={} defs={} thresholds={} {} prior={} decision={}",
                    now, level.dimension().location(), villageId, center,
                    defs.stream().map(def -> def.id() + "@" + SituationRegistry.sourceOf(def.id())).toList(),
                    thresholds, reading.describe(),
                    before == null ? "none" : "stable=" + before.stableFood() + " pending=" + before.pendingFood()
                            + "x" + before.pendingScans() + " storage=" + Long.toHexString(before.fingerprint())
                            + " at=" + before.lastCompleteTick(),
                    observation.decision());
        }
        if (observation.signals()) {
            SituationManager.onSignal(server, TriggerSignal.lowFood(level, villageId,
                    observation.currentFood(), observation.previousFood()));
        }
    }

    /** Readings further apart than this are not compared: three scan intervals, at least 30 seconds. */
    static long continuityTicks(long intervalTicks) {
        return Math.max(LOW_FOOD_MIN_CONTINUITY_TICKS, 3L * Math.max(1L, intervalTicks));
    }

    /**
     * The {@code low_food} state machine (2.0.5), package-visible for unit testing.
     *
     * <ul>
     *   <li>Only a {@code COMPLETE} reading is compared. {@code PARTIAL} and {@code UNAVAILABLE}
     *       readings arm, trigger, clear and re-arm nothing; they only withdraw a pending crossing.
     *       {@code ABSENT} (no food store at all) drops the watch, so a store built later seeds fresh.</li>
     *   <li>A first reading, a reading of different storage (other buildings or containers), and a
     *       reading after a gap longer than {@code continuityTicks} reseed silently.</li>
     *   <li>A comparable reading that falls from above some threshold to at or below it must hold for
     *       {@link #LOW_FOOD_CONFIRM_SCANS} consecutive scans; the signal carries the stable reading it
     *       fell from. A reshuffle that puts the food back before then never fires.</li>
     *   <li>Any other comparable reading becomes the new stable reading, so staying low never fires
     *       again, and only a reading back above a threshold re-arms it.</li>
     * </ul>
     */
    static FoodObservation observeLowFood(TownsteadSignalStateSavedData state, String villageKey,
                                          VillageFoodReading reading, List<Integer> thresholds,
                                          long now, long continuityTicks) {
        TownsteadSignalStateSavedData.FoodWatch watch = state.foodWatch(villageKey);
        switch (reading.status()) {
            case ABSENT -> {
                state.forgetFoodWatch(villageKey);
                return new FoodObservation(FoodDecision.ABSENT, -1, -1);
            }
            case PARTIAL, UNAVAILABLE -> {
                if (watch != null && watch.pendingScans() > 0) {
                    state.putFoodWatch(villageKey, watch.withoutPending());
                }
                return new FoodObservation(FoodDecision.UNKNOWN, watch == null ? -1 : watch.stableFood(), -1);
            }
            case COMPLETE -> {
                // handled below
            }
        }
        int food = Math.max(0, reading.physicalFood());
        if (watch == null) {
            state.putFoodWatch(villageKey, new TownsteadSignalStateSavedData.FoodWatch(
                    reading.fingerprint(), food, -1, 0, now));
            return new FoodObservation(FoodDecision.SEED, -1, food);
        }
        if (watch.fingerprint() != reading.fingerprint()) {
            state.putFoodWatch(villageKey, new TownsteadSignalStateSavedData.FoodWatch(
                    reading.fingerprint(), food, -1, 0, now));
            return new FoodObservation(FoodDecision.RESEED_STORAGE_CHANGED, watch.stableFood(), food);
        }
        if (now < watch.lastCompleteTick() || now - watch.lastCompleteTick() > continuityTicks) {
            state.putFoodWatch(villageKey, new TownsteadSignalStateSavedData.FoodWatch(
                    reading.fingerprint(), food, -1, 0, now));
            return new FoodObservation(FoodDecision.RESEED_GAP, watch.stableFood(), food);
        }
        int stable = watch.stableFood();
        boolean crossed = false;
        for (int threshold : thresholds) {
            if (stable > threshold && food <= threshold) {
                crossed = true;
                break;
            }
        }
        if (!crossed) {
            state.putFoodWatch(villageKey, new TownsteadSignalStateSavedData.FoodWatch(
                    reading.fingerprint(), food, -1, 0, now));
            return new FoodObservation(FoodDecision.UPDATE, stable, food);
        }
        int scans = watch.pendingScans() + 1;
        if (scans < LOW_FOOD_CONFIRM_SCANS) {
            state.putFoodWatch(villageKey, new TownsteadSignalStateSavedData.FoodWatch(
                    reading.fingerprint(), stable, food, scans, now));
            return new FoodObservation(FoodDecision.PENDING, stable, food);
        }
        state.putFoodWatch(villageKey, new TownsteadSignalStateSavedData.FoodWatch(
                reading.fingerprint(), food, -1, 0, now));
        return new FoodObservation(FoodDecision.SIGNAL, stable, food);
    }

    /** True when some loaded definition actually consumes this signal; nothing else costs anything. */
    private static boolean wants(SituationSignalType type) {
        return SituationRegistry.all().stream()
                .filter(SituationDefinition::enabled)
                .anyMatch(def -> def.trigger().signalType() == type);
    }

    /**
     * Finds a resident who is a long way outside their own village after dark and has stayed there
     * (spec 5.8).
     *
     * <p>Uses MCA's village border and residency only, so this works — and its situations play —
     * on an install that has never had Townstead.
     *
     * <p>Two consecutive sightings are required before it fires, held in
     * {@link TownsteadSignalStateSavedData} under a per-villager key. A villager who stepped past the
     * border for a moment is not stranded, and without the hold every evening would produce a stream
     * of rescues nobody needs. The hold is cleared the moment they are home again, so coming back is
     * not remembered as a near-miss.
     */
    private static void scanStranded(MinecraftServer server, ServerLevel level, int villageId) {
        List<dev.otectus.mcaquests.quest.situation.trigger.VillagerStrandedTrigger> triggers =
                SituationRegistry.all().stream()
                        .filter(SituationDefinition::enabled)
                        .map(SituationDefinition::trigger)
                        .filter(dev.otectus.mcaquests.quest.situation.trigger.VillagerStrandedTrigger.class::isInstance)
                        .map(dev.otectus.mcaquests.quest.situation.trigger.VillagerStrandedTrigger.class::cast)
                        .toList();
        int minDistance = triggers.stream()
                .mapToInt(dev.otectus.mcaquests.quest.situation.trigger.VillagerStrandedTrigger::minimumDistance)
                .min().orElse(STRANDED_DISTANCE);
        boolean requireNightAll = triggers.stream()
                .allMatch(dev.otectus.mcaquests.quest.situation.trigger.VillagerStrandedTrigger::requireNight);
        int scanInterval = Math.max(1, McaQuestsConfig.COMMON.situationDetectionIntervalTicks.get());
        int minHoldTicks = triggers.stream()
                .mapToInt(dev.otectus.mcaquests.quest.situation.trigger.VillagerStrandedTrigger::holdTicks)
                .min().orElse(STRANDED_HOLD_SCANS * scanInterval);

        boolean night = isNight(level);
        BlockPos centre = McaCompat.villageCenter(level, villageId).orElse(null);
        if (centre == null) {
            return;
        }
        TownsteadSignalStateSavedData state = TownsteadSignalStateSavedData.get(server);
        for (Entity resident : McaCompat.loadedVillageResidents(level, villageId)) {
            String key = resident.getUUID() + "|stranded";
            boolean outside = !McaCompat.isWithinVillage(level, villageId, resident.blockPosition());
            int distance = outside ? (int) Math.sqrt(centre.distSqr(resident.blockPosition())) : 0;
            if (!outside || (requireNightAll && !night) || distance < minDistance) {
                state.observeChanged(key, 0);
                continue;
            }
            int heldTicks = Math.min(Integer.MAX_VALUE / 2, state.lastReading(key, 0) + scanInterval);
            state.observeChanged(key, heldTicks);
            if (heldTicks < minHoldTicks) {
                continue;
            }
            state.observeChanged(key, 0); // fired: start counting again rather than firing every scan
            SituationManager.onSignal(server,
                    TriggerSignal.villagerStranded(level, villageId, resident.getUUID(), distance, night));
            return; // one rescue at a time; the next scan finds the next one
        }
    }

    /**
     * Counts hostile mobs gathered around a resident's bed, falling back to the village centre for a
     * resident with no home (spec 5.8).
     *
     * <p><b>Bounded on purpose.</b> The obvious implementation — sweep the dimension for hostiles — is
     * the single most expensive thing this mod could do, and it would do it on every server forever.
     * Querying a small box around a place that already matters costs almost nothing and finds exactly
     * the mobs a player would care about.
     */
    private static void scanHostilesNearHome(MinecraftServer server, ServerLevel level, int villageId) {
        List<dev.otectus.mcaquests.quest.situation.trigger.HostilesNearHomeTrigger> triggers =
                SituationRegistry.all().stream()
                        .filter(SituationDefinition::enabled)
                        .map(SituationDefinition::trigger)
                        .filter(dev.otectus.mcaquests.quest.situation.trigger.HostilesNearHomeTrigger.class::isInstance)
                        .map(dev.otectus.mcaquests.quest.situation.trigger.HostilesNearHomeTrigger.class::cast)
                        .toList();
        int minCount = triggers.stream()
                .mapToInt(dev.otectus.mcaquests.quest.situation.trigger.HostilesNearHomeTrigger::count)
                .min().orElse(HOSTILE_COUNT);
        int maxRadius = triggers.stream()
                .mapToInt(dev.otectus.mcaquests.quest.situation.trigger.HostilesNearHomeTrigger::radius)
                .max().orElse(HOSTILE_RADIUS);
        int scanInterval = Math.max(1, McaQuestsConfig.COMMON.situationDetectionIntervalTicks.get());
        int minHoldTicks = triggers.stream()
                .mapToInt(dev.otectus.mcaquests.quest.situation.trigger.HostilesNearHomeTrigger::holdTicks)
                .min().orElse(HOSTILE_HOLD_SCANS * scanInterval);

        TownsteadSignalStateSavedData state = TownsteadSignalStateSavedData.get(server);
        for (Entity resident : McaCompat.loadedVillageResidents(level, villageId)) {
            BlockPos home = McaCompat.getHomePos(resident).orElse(resident.blockPosition());
            AABB box = new AABB(home).inflate(maxRadius);
            int hostiles = 0;
            for (Entity nearby : level.getEntities((Entity) null, box, ObjectiveSupport::isHostile)) {
                if (nearby.isAlive()) {
                    hostiles++;
                }
            }
            String key = resident.getUUID() + "|hostiles";
            if (hostiles < minCount) {
                state.observeChanged(key, 0);
                continue;
            }
            int heldTicks = Math.min(Integer.MAX_VALUE / 2, state.lastReading(key, 0) + scanInterval);
            state.observeChanged(key, heldTicks);
            if (heldTicks < minHoldTicks) {
                continue;
            }
            state.observeChanged(key, 0);
            SituationManager.onSignal(server,
                    TriggerSignal.hostilesNearHome(level, villageId, resident.getUUID(), hostiles));
            return; // one alarm per sweep, so a bad night does not open six situations at once
        }
    }

    /** Dusk-to-dawn window (vanilla time-of-day 13000..23000). */
    private static boolean isNight(ServerLevel level) {
        long timeOfDay = Math.floorMod(level.getDayTime(), 24000L);
        return timeOfDay >= 13000L && timeOfDay < 23000L;
    }

    /** Vanilla moon phase 0 (full moon). */
    private static boolean isFullMoon(ServerLevel level) {
        return Math.floorMod(Math.floorDiv(level.getDayTime(), 24000L), 8L) == 0L;
    }
}
