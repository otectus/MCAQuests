package dev.otectus.mcaquests.compat.townstead;

import dev.otectus.mcaquests.compat.TownsteadBridge.LegacyVerification;
import dev.otectus.mcaquests.compat.TownsteadBuildingView;
import dev.otectus.mcaquests.compat.TownsteadBuildings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Narrow, read-only verifier for Townstead 0.7.x synthetic buildings (enclosures and docks) whose
 * MCA {@code blocks2} coordinate payload failed decoding or was undercounted by the 8-per-block-id cap.
 *
 * <p>Uses dotted-name reflection only so no Townstead or MCA class enters the constant pool.
 * Never loads chunks, never mutates Townstead or MCA state, and bounds work via a short-lived TTL cache.
 */
final class LegacySyntheticBuildingVerifier {

    private static final String C_SYNTHETIC_TYPES = "com.aetherianartificer.townstead.compat.mca.SyntheticBuildingTypes";
    private static final String C_SAVED_DATA = "com.aetherianartificer.townstead.village.TownsteadVillageSavedData";
    private static final String C_VILLAGE_RECORD = "com.aetherianartificer.townstead.village.TownsteadVillageSavedData$VillageRecord";
    private static final String C_OVERLAY = "com.aetherianartificer.townstead.village.TownsteadVillageSavedData$BuildingOverlay";
    private static final String C_ENCLOSURE_SCANNER = "com.aetherianartificer.townstead.enclosure.EnclosureScanner";
    private static final String C_ENCLOSURE = "com.aetherianartificer.townstead.enclosure.Enclosure";
    private static final String C_ENCLOSURE_CLASSIFIER = "com.aetherianartificer.townstead.enclosure.EnclosureClassifier";
    private static final String C_ENCLOSURE_BLOCKS = "com.aetherianartificer.townstead.enclosure.EnclosureBlocks";
    private static final String C_ENCLOSURE_SPEC = "com.aetherianartificer.townstead.enclosure.EnclosureTypeIndex$Spec";
    private static final String C_ENCLOSURE_SUPPRESSION = "com.aetherianartificer.townstead.enclosure.EnclosureSuppression";
    private static final String C_DOCK_SCANNER = "com.aetherianartificer.townstead.dock.DockScanner";
    private static final String C_DOCK = "com.aetherianartificer.townstead.dock.Dock";
    private static final String C_DOCK_SUPPRESSION = "com.aetherianartificer.townstead.dock.DockSuppression";

    private static final long CACHE_TTL_TICKS = 20L;
    private static final int MAX_CACHE_ENTRIES = 256;
    private static final int ENCLOSURE_SCAN_RADIUS = 48;
    private static final int MAX_ENCLOSURE_PRECHECK_TILES = 4096;
    private static final int DOCK_SCAN_RADIUS = 12;
    private static final int DOCK_MAX_SEED_PROBES = 24;

    private record CacheKey(ResourceLocation dimension, int villageId, int buildingId, String rawType,
                            int blockCount, boolean hasPerBlockCap) {
    }

    private record CacheEntry(long atTick, LegacyVerification verification) {
    }

    private static final Map<CacheKey, CacheEntry> CACHE = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, CacheEntry> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };

    private static volatile Handles handles;

    private LegacySyntheticBuildingVerifier() {
    }

    static synchronized void invalidateCaches() {
        CACHE.clear();
    }

    static LegacyVerification verify(ServerLevel level, int villageId, Object mcaVillage, Object mcaBuilding,
                                     int buildingId, String rawType, Optional<BoundingBox> mcaBounds,
                                     Optional<BlockPos> mcaCenter, OptionalInt mcaBlockCount, boolean hasPerBlockCap) {
        if (level == null || villageId < 0 || mcaVillage == null || rawType == null || rawType.isEmpty()) {
            return LegacyVerification.notApplicable();
        }
        Handles h = resolveHandles();
        if (!h.available || !h.isSynthetic(rawType)) {
            return LegacyVerification.notApplicable();
        }

        // Only trigger for proven legacy synthetic-data failures: unreadable/empty blocks (CompoundTag
        // vs BlockPos.CODEC rejection) or >=8 positions on at least one block id (per-id cap truncation).
        int blockCountKey = mcaBlockCount.orElse(-1);
        if (mcaBlockCount.isPresent() && mcaBlockCount.getAsInt() > 0 && !hasPerBlockCap) {
            return LegacyVerification.notApplicable();
        }

        long now = level.getGameTime();
        CacheKey key = new CacheKey(level.dimension().location(), villageId, buildingId, rawType,
                blockCountKey, hasPerBlockCap);
        synchronized (CACHE) {
            CacheEntry cached = CACHE.get(key);
            if (cached != null && now >= cached.atTick() && now - cached.atTick() < CACHE_TTL_TICKS) {
                return cached.verification();
            }
        }

        LegacyVerification result = evaluateUncached(h, level, villageId, mcaVillage, buildingId, rawType,
                mcaBounds, mcaCenter);
        synchronized (CACHE) {
            CACHE.put(key, new CacheEntry(now, result));
        }
        return result;
    }

    private static LegacyVerification evaluateUncached(Handles h, ServerLevel level, int villageId, Object mcaVillage,
                                                       int buildingId, String rawType, Optional<BoundingBox> mcaBounds,
                                                       Optional<BlockPos> mcaCenter) {
        try {
            Object savedData = h.savedDataGet.invoke(level.getServer());
            Object record = savedData == null ? null : h.getRecord.invoke(savedData, level, villageId);
            Object mapObj = record == null ? null : h.recordBuildings.invoke(record);
            if (!(mapObj instanceof Map<?, ?> overlays)) {
                return LegacyVerification.rejected("legacy_synthetic_overlay_record_missing");
            }
            Object overlay = overlays.get(Integer.valueOf(buildingId));
            if (overlay == null) {
                return LegacyVerification.rejected("legacy_synthetic_stale_or_missing_overlay");
            }
            String kind = (String) h.overlayKind.invoke(overlay);
            String overlayType = (String) h.overlayType.invoke(overlay);
            int[] boundsArr = (int[]) h.overlayBounds.invoke(overlay);
            @SuppressWarnings("unchecked")
            Map<String, long[]> positions = (Map<String, long[]>) h.overlayPositions.invoke(overlay);
            if (kind == null || overlayType == null || boundsArr == null || boundsArr.length != 6
                    || positions == null || positions.isEmpty()) {
                return LegacyVerification.rejected("legacy_synthetic_invalid_overlay");
            }
            if (!TownsteadBuildings.sameFamily(overlayType, rawType)) {
                return LegacyVerification.rejected("legacy_synthetic_type_mismatch");
            }
            BoundingBox overlayBox = new BoundingBox(
                    boundsArr[0], boundsArr[1], boundsArr[2],
                    boundsArr[3], boundsArr[4], boundsArr[5]);
            if (overlayBox.getXSpan() > 96 || overlayBox.getZSpan() > 96 || overlayBox.getYSpan() > 64) {
                return LegacyVerification.rejected("legacy_synthetic_oversized_overlay");
            }
            if (!matchesRegisteredGeometry(overlayBox, mcaBounds, mcaCenter)) {
                return LegacyVerification.rejected("legacy_synthetic_ambiguous_bounds");
            }

            if ("enclosure".equals(kind)) {
                return verifyEnclosure(h, level, mcaVillage, rawType, overlayBox, positions);
            }
            if ("dock".equals(kind)) {
                return verifyDock(h, level, mcaVillage, rawType, overlayBox, positions);
            }
            return LegacyVerification.notApplicable();
        } catch (Throwable t) {
            return LegacyVerification.unavailable("legacy_synthetic_verifier_error");
        }
    }

    private static LegacyVerification verifyEnclosure(Handles h, ServerLevel level, Object mcaVillage, String rawType,
                                                      BoundingBox overlayBox, Map<String, long[]> positions) throws Throwable {
        if (h.enclosureSuppressed != null && (boolean) h.enclosureSuppressed.invoke(level, mcaVillage, overlayBox)) {
            return LegacyVerification.rejected("legacy_synthetic_suppressed");
        }
        if (!level.hasChunksAt(
                overlayBox.minX() - 1,
                overlayBox.minZ() - 1,
                overlayBox.maxX() + 1,
                overlayBox.maxZ() + 1)) {
            return LegacyVerification.unloaded("legacy_synthetic_unloaded_chunks");
        }

        boolean fullRadiusLoaded = level.hasChunksAt(
                overlayBox.minX() - ENCLOSURE_SCAN_RADIUS,
                overlayBox.minZ() - ENCLOSURE_SCAN_RADIUS,
                overlayBox.maxX() + ENCLOSURE_SCAN_RADIUS,
                overlayBox.maxZ() + ENCLOSURE_SCAN_RADIUS);

        Object enclosure;
        if (fullRadiusLoaded) {
            enclosure = scanEnclosureWithCandidateSeeds(h, level, overlayBox, positions);
            if (enclosure == null) {
                return LegacyVerification.rejected("legacy_synthetic_enclosure_broken");
            }
        } else {
            BoundedScanResult scan = scanSealedEnclosureWithinLoadedBounds(h, level, overlayBox, positions);
            if (scan.enclosure != null) {
                enclosure = scan.enclosure;
            } else if (scan.hitUnloaded) {
                return LegacyVerification.unloaded("legacy_synthetic_unloaded_chunks");
            } else {
                return LegacyVerification.rejected("legacy_synthetic_enclosure_broken");
            }
        }
        BoundingBox liveBounds = (BoundingBox) h.enclosureBounds.invoke(enclosure);
        if (liveBounds == null || !sameStructure(overlayBox, liveBounds)) {
            return LegacyVerification.rejected("legacy_synthetic_enclosure_bounds_mismatch");
        }
        Object spec = h.classifyEnclosure.invoke(enclosure);
        if (spec == null) {
            return LegacyVerification.rejected("legacy_synthetic_enclosure_unclassified");
        }
        String classifiedType = (String) h.specBuildingType.invoke(spec);
        if (!TownsteadBuildings.sameFamily(classifiedType, rawType)
                || TownsteadBuildingView.levelOf(classifiedType) < TownsteadBuildingView.levelOf(rawType)) {
            return LegacyVerification.rejected("legacy_synthetic_enclosure_type_mismatch");
        }
        return LegacyVerification.verified("legacy_07x_enclosure_verified:" + classifiedType);
    }

    private record BoundedScanResult(@Nullable Object enclosure, boolean hitUnloaded) {
        static BoundedScanResult found(Object enclosure) {
            return new BoundedScanResult(enclosure, false);
        }

        static BoundedScanResult empty(boolean hitUnloaded) {
            return new BoundedScanResult(null, hitUnloaded);
        }
    }

    @Nullable
    private static Object scanEnclosureWithCandidateSeeds(Handles h, ServerLevel level, BoundingBox overlayBox,
                                                          Map<String, long[]> positions) throws Throwable {
        for (BlockPos seed : collectEnclosureSeedCandidates(overlayBox, positions)) {
            if (!level.isLoaded(seed)) {
                continue;
            }
            Object scanned = h.scanEnclosure.invoke(level, seed);
            if (scanned != null) {
                return scanned;
            }
        }
        return null;
    }

    /**
     * When chunks within the enclosure's own footprint and 1-block perimeter are loaded but Townstead's
     * wider 48-block scan radius reaches beyond loaded chunks (for example default spawn chunks or
     * border chunks), prove via bounded 2D horizontal flood-fill inside {@code overlayBox.inflatedBy(3)}
     * that every reachable interior cell and its boundary live in already-loaded chunks before invoking
     * {@code EnclosureScanner.scan}. A broken perimeter that leaks out within loaded bounds rejects
     * immediately without invoking {@code EnclosureScanner.scan} or touching unloaded chunks.
     */
    private static BoundedScanResult scanSealedEnclosureWithinLoadedBounds(Handles h, ServerLevel level,
                                                                           BoundingBox overlayBox,
                                                                           Map<String, long[]> positions) throws Throwable {
        BoundingBox allowed = overlayBox.inflatedBy(3);
        boolean anyHitUnloaded = false;
        for (BlockPos seed : collectEnclosureSeedCandidates(overlayBox, positions)) {
            if (!level.isLoaded(seed)) {
                anyHitUnloaded = true;
                continue;
            }
            BlockPos root = resolveLoadedPassableRoot(h, level, seed);
            if (root == null || !allowed.isInside(root)) {
                continue;
            }
            boolean sealed = true;
            boolean seedHitUnloaded = false;
            Set<Long> visited = new HashSet<>();
            Deque<BlockPos> queue = new ArrayDeque<>();
            visited.add(root.asLong());
            queue.add(root);
            while (!queue.isEmpty() && sealed) {
                BlockPos cur = queue.poll();
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos next = cur.relative(dir);
                    if (!level.isLoaded(next)) {
                        seedHitUnloaded = true;
                        sealed = false;
                        break;
                    }
                    long packed = next.asLong();
                    if (visited.contains(packed)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(next);
                    if (isPassableInterior(h, state)) {
                        if (!allowed.isInside(next) || visited.size() >= MAX_ENCLOSURE_PRECHECK_TILES) {
                            sealed = false;
                            break;
                        }
                        visited.add(packed);
                        queue.add(next);
                    }
                }
            }
            if (sealed) {
                Object scanned = h.scanEnclosure.invoke(level, root);
                if (scanned != null) {
                    return BoundedScanResult.found(scanned);
                }
            } else if (seedHitUnloaded) {
                anyHitUnloaded = true;
            }
        }
        return BoundedScanResult.empty(anyHitUnloaded);
    }

    private static List<BlockPos> collectEnclosureSeedCandidates(BoundingBox overlayBox,
                                                                   Map<String, long[]> positions) {
        int midY = Math.max(overlayBox.minY(), Math.min(overlayBox.maxY(), overlayBox.minY() + 1));
        BlockPos center = overlayBox.getCenter();
        List<BlockPos> seeds = new ArrayList<>(10);
        seeds.add(new BlockPos(center.getX(), midY, center.getZ()));
        seeds.add(new BlockPos(center.getX(), center.getY(), center.getZ()));
        seeds.add(new BlockPos(overlayBox.minX() + 1, midY, overlayBox.minZ() + 1));
        seeds.add(new BlockPos(overlayBox.maxX() - 1, midY, overlayBox.maxZ() - 1));
        int probes = 0;
        for (long[] packed : positions.values()) {
            if (packed == null) {
                continue;
            }
            for (long rawPos : packed) {
                if (++probes > 6) {
                    return seeds;
                }
                BlockPos wall = BlockPos.of(rawPos);
                BlockPos inward = new BlockPos(
                        wall.getX() + Integer.compare(center.getX(), wall.getX()),
                        wall.getY(),
                        wall.getZ() + Integer.compare(center.getZ(), wall.getZ()));
                if (overlayBox.isInside(inward)) {
                    seeds.add(inward);
                }
            }
        }
        return seeds;
    }

    @Nullable
    private static BlockPos resolveLoadedPassableRoot(Handles h, ServerLevel level, BlockPos origin) {
        BlockPos[] vertical = new BlockPos[]{origin, origin.above(), origin.below()};
        for (BlockPos candidate : vertical) {
            if (level.isLoaded(candidate) && isPassableInterior(h, level.getBlockState(candidate))) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isPassableInterior(Handles h, BlockState state) {
        return (state.isAir() || state.canBeReplaced()) && !isPerimeterBlock(h, state);
    }

    private static boolean isPerimeterBlock(Handles h, BlockState state) {
        if (h.isPerimeter == null) {
            return false;
        }
        try {
            return (boolean) h.isPerimeter.invoke(state);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static LegacyVerification verifyDock(Handles h, ServerLevel level, Object mcaVillage, String rawType,
                                                 BoundingBox overlayBox, Map<String, long[]> positions) throws Throwable {
        if (h.dockSuppressed != null && (boolean) h.dockSuppressed.invoke(level, mcaVillage, overlayBox)) {
            return LegacyVerification.rejected("legacy_synthetic_suppressed");
        }
        if (!level.hasChunksAt(overlayBox.minX() - DOCK_SCAN_RADIUS, overlayBox.minZ() - DOCK_SCAN_RADIUS,
                overlayBox.maxX() + DOCK_SCAN_RADIUS, overlayBox.maxZ() + DOCK_SCAN_RADIUS)) {
            return LegacyVerification.unloaded("legacy_synthetic_unloaded_chunks");
        }

        BlockPos liveSurfaceSeed = findLiveDockSeed(h, level, positions);
        if (liveSurfaceSeed == null) {
            return LegacyVerification.rejected("legacy_synthetic_dock_missing");
        }
        if (!level.hasChunksAt(liveSurfaceSeed.getX() - DOCK_SCAN_RADIUS, liveSurfaceSeed.getZ() - DOCK_SCAN_RADIUS,
                liveSurfaceSeed.getX() + DOCK_SCAN_RADIUS, liveSurfaceSeed.getZ() + DOCK_SCAN_RADIUS)) {
            return LegacyVerification.unloaded("legacy_synthetic_unloaded_chunks");
        }
        Object dock = h.scanDockUncached.invoke(level, liveSurfaceSeed, DOCK_SCAN_RADIUS);
        if (dock == null) {
            return LegacyVerification.rejected("legacy_synthetic_dock_broken");
        }
        BoundingBox liveBounds = (BoundingBox) h.dockBounds.invoke(dock);
        if (liveBounds == null || !sameStructure(overlayBox, liveBounds)) {
            return LegacyVerification.rejected("legacy_synthetic_dock_bounds_mismatch");
        }
        int liveTier = (int) h.dockTier.invoke(dock);
        int requiredTier = TownsteadBuildingView.levelOf(rawType);
        if (liveTier < requiredTier) {
            return LegacyVerification.rejected("legacy_synthetic_stale_dock_tier");
        }
        return LegacyVerification.verified("legacy_07x_dock_verified:tier_" + liveTier);
    }

    @Nullable
    private static BlockPos findLiveDockSeed(Handles h, ServerLevel level, Map<String, long[]> positions) throws Throwable {
        int probed = 0;
        for (long[] packed : positions.values()) {
            if (packed == null) {
                continue;
            }
            for (long rawPos : packed) {
                if (++probed > DOCK_MAX_SEED_PROBES) {
                    return null;
                }
                BlockPos pos = BlockPos.of(rawPos);
                if (!level.isLoaded(pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if ((boolean) h.isDockSurface.invoke(state)) {
                    return pos;
                }
            }
        }
        return null;
    }

    private static boolean matchesRegisteredGeometry(BoundingBox overlay, Optional<BoundingBox> mcaBounds,
                                                   Optional<BlockPos> mcaCenter) {
        if (mcaBounds.isPresent() && !sameStructure(overlay, mcaBounds.get())) {
            return false;
        }
        if (mcaCenter.isPresent()) {
            BlockPos c = mcaCenter.get();
            BlockPos oc = overlay.getCenter();
            double dx = Math.abs(c.getX() - oc.getX());
            double dz = Math.abs(c.getZ() - oc.getZ());
            double maxRadius = Math.max(overlay.getXSpan(), overlay.getZSpan()) / 2.0D + 4.0D;
            return dx <= maxRadius && dz <= maxRadius;
        }
        return mcaBounds.isPresent();
    }

    private static boolean sameStructure(BoundingBox expected, BoundingBox actual) {
        BoundingBox inflated = expected.inflatedBy(3);
        if (!inflated.intersects(actual)) {
            return false;
        }
        BlockPos ec = expected.getCenter();
        BlockPos ac = actual.getCenter();
        return Math.abs(ec.getX() - ac.getX()) <= 6 && Math.abs(ec.getZ() - ac.getZ()) <= 6
                && Math.abs(ec.getY() - ac.getY()) <= 6;
    }

    private static Handles resolveHandles() {
        Handles current = handles;
        if (current != null) {
            return current;
        }
        synchronized (LegacySyntheticBuildingVerifier.class) {
            if (handles == null) {
                handles = Handles.create();
            }
            return handles;
        }
    }

    private static final class Handles {
        final boolean available;
        final MethodHandle isSynthetic;
        final MethodHandle savedDataGet;
        final MethodHandle getRecord;
        final MethodHandle recordBuildings;
        final MethodHandle overlayKind;
        final MethodHandle overlayType;
        final MethodHandle overlayBounds;
        final MethodHandle overlayPositions;
        @Nullable final MethodHandle enclosureSuppressed;
        @Nullable final MethodHandle isPerimeter;
        final MethodHandle scanEnclosure;
        final MethodHandle enclosureBounds;
        final MethodHandle classifyEnclosure;
        final MethodHandle specBuildingType;
        @Nullable final MethodHandle dockSuppressed;
        final MethodHandle isDockSurface;
        final MethodHandle scanDockUncached;
        final MethodHandle dockBounds;
        final MethodHandle dockTier;

        private Handles(boolean available, MethodHandle isSynthetic, MethodHandle savedDataGet, MethodHandle getRecord,
                        MethodHandle recordBuildings, MethodHandle overlayKind, MethodHandle overlayType,
                        MethodHandle overlayBounds, MethodHandle overlayPositions,
                        @Nullable MethodHandle enclosureSuppressed, @Nullable MethodHandle isPerimeter,
                        MethodHandle scanEnclosure,
                        MethodHandle enclosureBounds, MethodHandle classifyEnclosure, MethodHandle specBuildingType,
                        @Nullable MethodHandle dockSuppressed, MethodHandle isDockSurface,
                        MethodHandle scanDockUncached, MethodHandle dockBounds, MethodHandle dockTier) {
            this.available = available;
            this.isSynthetic = isSynthetic;
            this.savedDataGet = savedDataGet;
            this.getRecord = getRecord;
            this.recordBuildings = recordBuildings;
            this.overlayKind = overlayKind;
            this.overlayType = overlayType;
            this.overlayBounds = overlayBounds;
            this.overlayPositions = overlayPositions;
            this.enclosureSuppressed = enclosureSuppressed;
            this.isPerimeter = isPerimeter;
            this.scanEnclosure = scanEnclosure;
            this.enclosureBounds = enclosureBounds;
            this.classifyEnclosure = classifyEnclosure;
            this.specBuildingType = specBuildingType;
            this.dockSuppressed = dockSuppressed;
            this.isDockSurface = isDockSurface;
            this.scanDockUncached = scanDockUncached;
            this.dockBounds = dockBounds;
            this.dockTier = dockTier;
        }

        boolean isSynthetic(String type) {
            try {
                return (boolean) isSynthetic.invoke(type);
            } catch (Throwable t) {
                return false;
            }
        }

        static Handles create() {
            try {
                ClassLoader loader = LegacySyntheticBuildingVerifier.class.getClassLoader();
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();

                Class<?> syntheticTypes = Class.forName(C_SYNTHETIC_TYPES, false, loader);
                Class<?> savedData = Class.forName(C_SAVED_DATA, false, loader);
                Class<?> villageRecord = Class.forName(C_VILLAGE_RECORD, false, loader);
                Class<?> overlay = Class.forName(C_OVERLAY, false, loader);
                Class<?> enclosureScanner = Class.forName(C_ENCLOSURE_SCANNER, false, loader);
                Class<?> enclosure = Class.forName(C_ENCLOSURE, false, loader);
                Class<?> classifier = Class.forName(C_ENCLOSURE_CLASSIFIER, false, loader);
                Class<?> spec = Class.forName(C_ENCLOSURE_SPEC, false, loader);
                Class<?> dockScanner = Class.forName(C_DOCK_SCANNER, false, loader);
                Class<?> dock = Class.forName(C_DOCK, false, loader);

                MethodHandle isSynthetic = lookup.findStatic(syntheticTypes, "isSynthetic",
                        MethodType.methodType(boolean.class, String.class)).asType(MethodType.methodType(boolean.class, Object.class));
                MethodHandle savedDataGet = lookup.findStatic(savedData, "get",
                        MethodType.methodType(savedData, MinecraftServer.class)).asType(MethodType.methodType(Object.class, Object.class));
                MethodHandle getRecord = lookup.findVirtual(savedData, "getRecord",
                        MethodType.methodType(villageRecord, ServerLevel.class, int.class))
                        .asType(MethodType.methodType(Object.class, Object.class, Object.class, int.class));
                MethodHandle recordBuildings = findNoArg(lookup, villageRecord, "buildings")
                        .asType(MethodType.methodType(Object.class, Object.class));
                MethodHandle overlayKind = findNoArg(lookup, overlay, "kind").asType(MethodType.methodType(String.class, Object.class));
                MethodHandle overlayType = findNoArg(lookup, overlay, "type").asType(MethodType.methodType(String.class, Object.class));
                MethodHandle overlayBounds = findNoArg(lookup, overlay, "bounds").asType(MethodType.methodType(int[].class, Object.class));
                MethodHandle overlayPositions = findNoArg(lookup, overlay, "blockPositions").asType(MethodType.methodType(Map.class, Object.class));

                MethodHandle scanEnclosure = lookup.findStatic(enclosureScanner, "scan",
                        MethodType.methodType(enclosure, ServerLevel.class, BlockPos.class))
                        .asType(MethodType.methodType(Object.class, Object.class, Object.class));
                MethodHandle enclosureBounds = lookup.findVirtual(enclosure, "bounds",
                        MethodType.methodType(BoundingBox.class)).asType(MethodType.methodType(BoundingBox.class, Object.class));
                MethodHandle classifyEnclosure = lookup.findStatic(classifier, "classify",
                        MethodType.methodType(spec, enclosure)).asType(MethodType.methodType(Object.class, Object.class));
                MethodHandle specBuildingType = lookup.findVirtual(spec, "buildingType",
                        MethodType.methodType(String.class)).asType(MethodType.methodType(String.class, Object.class));

                MethodHandle isDockSurface = lookup.findStatic(dockScanner, "isDockSurface",
                        MethodType.methodType(boolean.class, BlockState.class))
                        .asType(MethodType.methodType(boolean.class, Object.class));
                MethodHandle scanDockUncached = lookup.findStatic(dockScanner, "scanForReport",
                        MethodType.methodType(dock, ServerLevel.class, BlockPos.class, int.class))
                        .asType(MethodType.methodType(Object.class, Object.class, Object.class, int.class));
                MethodHandle dockBounds = lookup.findVirtual(dock, "bounds",
                        MethodType.methodType(BoundingBox.class)).asType(MethodType.methodType(BoundingBox.class, Object.class));
                MethodHandle dockTier = lookup.findVirtual(dock, "tier",
                        MethodType.methodType(int.class)).asType(MethodType.methodType(int.class, Object.class));

                MethodHandle enclosureSuppressed = findSuppression(loader, lookup, C_ENCLOSURE_SUPPRESSION);
                MethodHandle isPerimeter = findOptionalPerimeter(loader, lookup);
                MethodHandle dockSuppressed = findSuppression(loader, lookup, C_DOCK_SUPPRESSION);

                return new Handles(true, isSynthetic, savedDataGet, getRecord, recordBuildings,
                        overlayKind, overlayType, overlayBounds, overlayPositions,
                        enclosureSuppressed, isPerimeter, scanEnclosure, enclosureBounds, classifyEnclosure, specBuildingType,
                        dockSuppressed, isDockSurface, scanDockUncached, dockBounds, dockTier);
            } catch (Throwable unavailable) {
                return new Handles(false, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null, null);
            }
        }

        @Nullable
        private static MethodHandle findOptionalPerimeter(ClassLoader loader, MethodHandles.Lookup lookup) {
            try {
                Class<?> cls = Class.forName(C_ENCLOSURE_BLOCKS, false, loader);
                return lookup.findStatic(cls, "isPerimeter", MethodType.methodType(boolean.class, BlockState.class))
                        .asType(MethodType.methodType(boolean.class, Object.class));
            } catch (Throwable absentOrChanged) {
                return null;
            }
        }

        private static MethodHandle findNoArg(MethodHandles.Lookup lookup, Class<?> owner, String name)
                throws NoSuchMethodException, IllegalAccessException {
            Method m = owner.getMethod(name);
            return lookup.unreflect(m);
        }

        @Nullable
        private static MethodHandle findSuppression(ClassLoader loader, MethodHandles.Lookup lookup, String className)
                throws Exception {
            final Class<?> cls;
            try {
                cls = Class.forName(className, false, loader);
            } catch (ClassNotFoundException absentInThisVersion) {
                return null;
            }
            for (Method m : cls.getMethods()) {
                if ("isSuppressed".equals(m.getName()) && m.getParameterCount() == 3
                        && m.getReturnType() == boolean.class) {
                    Class<?>[] params = m.getParameterTypes();
                    if (params[0] == ServerLevel.class && params[2] == BoundingBox.class) {
                        return lookup.unreflect(m)
                                .asType(MethodType.methodType(boolean.class, Object.class, Object.class, Object.class));
                    }
                }
            }
            throw new NoSuchMethodException("Missing expected isSuppressed(ServerLevel, Village, BoundingBox) on " + className);
        }
    }
}
