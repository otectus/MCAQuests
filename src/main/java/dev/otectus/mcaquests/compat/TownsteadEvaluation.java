package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.compat.mca.McaHandles;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * One pass's worth of Townstead reads, memoised (Townstead spec §4.1).
 *
 * <p>An eligibility pass can ask the same question many times: a villager offering eight quests, five
 * of which gate on hunger, would otherwise build five identical snapshots. This is the same shape as
 * {@link McaVillagerSnapshot} — cheap things eagerly, everything else through a
 * {@code computeIfAbsent} — and it is deliberately <b>short-lived</b>. It lives for one pass and is
 * discarded, because a longer-lived cache would serve stale needs to a polling objective and quietly
 * complete quests on values that were true a minute ago.
 *
 * <p>Nothing Townstead-owned is stored here; every cached value is one of MCA: Quests' own view
 * records, so this object is safe to hold from {@code QuestContext} whether Townstead is installed
 * or not.
 */
public final class TownsteadEvaluation {

    private record DimensionVillageKey(ResourceLocation dimension, int villageId) {
    }

    private record DimensionPosKey(ResourceLocation dimension, long pos) {
    }

    private final Map<UUID, Optional<TownsteadVillagerView>> villagers = new HashMap<>();
    private final Map<DimensionVillageKey, Optional<TownsteadSpiritView>> spirits = new HashMap<>();
    private final Map<DimensionPosKey, Optional<TownsteadBuildingView>> buildings = new HashMap<>();
    private final Map<String, VillageBuildingReport> buildingReports = new HashMap<>();
    private final Map<ResourceLocation, Optional<TownsteadRootView>> roots = new HashMap<>();
    private final Map<ResourceLocation, Optional<TownsteadGeneView>> genes = new HashMap<>();
    private final Map<String, TownsteadProfessionTrackView> tracks = new HashMap<>();

    @Nullable
    private Optional<TownsteadCalendarView> calendar;

    private static TownsteadBridge bridge() {
        return TownsteadBridge.Holder.get();
    }

    /** True when Townstead is installed and bound well enough to answer anything at all. */
    public static boolean available() {
        return bridge().isAvailable();
    }

    public static boolean has(TownsteadCapability capability) {
        return bridge().has(capability);
    }

    public Optional<TownsteadVillagerView> villager(@Nullable Entity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        Optional<TownsteadVillagerView> cached = villagers.get(entity.getUUID());
        if (cached != null) {
            TownsteadCounters.cacheHit();
            return cached;
        }
        TownsteadCounters.villagerRead();
        Optional<TownsteadVillagerView> read = bridge().villager(entity);
        villagers.put(entity.getUUID(), read);
        return read;
    }

    public Optional<TownsteadCalendarView> calendar(@Nullable MinecraftServer server) {
        if (server == null) {
            return Optional.empty();
        }
        if (calendar == null) {
            calendar = bridge().calendar(server);
        }
        return calendar;
    }

    public Optional<TownsteadSpiritView> spirit(@Nullable ServerLevel level, int villageId) {
        if (level == null || villageId < 0) {
            return Optional.empty();
        }
        ResourceLocation dim = level.dimension().location();
        return spirits.computeIfAbsent(new DimensionVillageKey(dim, villageId),
                key -> bridge().spiritForVillage(level, villageId));
    }

    public Optional<TownsteadBuildingView> buildingAt(@Nullable ServerLevel level, @Nullable BlockPos pos) {
        if (level == null || pos == null) {
            return Optional.empty();
        }
        ResourceLocation dim = level.dimension().location();
        return buildings.computeIfAbsent(new DimensionPosKey(dim, pos.asLong()),
                key -> bridge().buildingAt(level, pos));
    }

    /**
     * Authoritative per-dimension, per-village building evaluation shared across offers, acceptance, polling,
     * project census, anchors, and guidance. Distinguishes readable empty villages from unreadable ones,
     * preserves negative synthetic IDs while dropping broken handle entries, and applies bounded legacy
     * 0.7.x synthetic verification when MCA's block-list decoder rejects compound coordinates or hits the 8-cap.
     */
    public record VillageBuildingReport(boolean readable, String unreadableReason,
                                        List<TownsteadVillageBuilding> buildings) {
        public VillageBuildingReport {
            unreadableReason = unreadableReason == null ? "" : unreadableReason;
            buildings = buildings == null ? List.of() : List.copyOf(buildings);
        }

        public static VillageBuildingReport unreadable(String reason) {
            return new VillageBuildingReport(false,
                    (reason == null || reason.isBlank()) ? "unreadable" : reason, List.of());
        }
    }

    /**
     * Evaluates all buildings in {@code villageId} within {@code level}'s dimension, memoised per pass.
     */
    public VillageBuildingReport evaluateVillageBuildings(@Nullable ServerLevel level, int villageId) {
        if (level == null || villageId < 0) {
            return VillageBuildingReport.unreadable(level == null ? "level_null" : "invalid_village_id");
        }
        MinecraftServer server = level.getServer();
        ResourceLocation dimension = level.dimension().location();
        if (dimension == null) {
            return VillageBuildingReport.unreadable("dimension_null");
        }
        return buildingReports.computeIfAbsent(dimension + "/" + villageId,
                key -> readVillageBuildings(server, level, dimension, villageId));
    }

    /**
     * Evaluates all buildings in {@code villageId} within {@code dimension}, memoised per pass.
     */
    public VillageBuildingReport evaluateVillageBuildings(@Nullable MinecraftServer server,
                                                        @Nullable ResourceLocation dimension, int villageId) {
        if (server == null || dimension == null || villageId < 0) {
            return VillageBuildingReport.unreadable(villageId < 0 ? "invalid_village_id" : "server_or_dimension_null");
        }
        return buildingReports.computeIfAbsent(dimension + "/" + villageId, key -> {
            ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, dimension));
            return readVillageBuildings(server, level, dimension, villageId);
        });
    }

    private VillageBuildingReport readVillageBuildings(@Nullable MinecraftServer server, @Nullable ServerLevel level,
                                                       ResourceLocation dimension, int villageId) {
        if (server != null) {
            Optional<List<TownsteadVillageBuilding>> typed = bridge().villageBuildings(server, dimension, villageId);
            if (typed.isPresent()) {
                return new VillageBuildingReport(true, "", typed.get());
            }
        }
        if (level == null) {
            return VillageBuildingReport.unreadable("dimension_unloaded");
        }
        Object village = McaHandles.village(level, villageId);
        if (village == null) {
            return VillageBuildingReport.unreadable("village_not_found");
        }
        List<TownsteadVillageBuilding> out = new ArrayList<>();
        for (Object building : McaHandles.villageBuildings(village)) {
            if (McaHandles.isContributingSubsidiaryRoom(village, building)) {
                continue; // POIs & floor area are already folded into the logical building's main room (MQ-006)
            }
            String type = McaHandles.effectiveBuildingType(village, building);
            if (type.isEmpty()) {
                continue;
            }
            OptionalInt idOpt = McaHandles.buildingIdOpt(building);
            if (idOpt.isEmpty()) {
                continue;
            }
            int id = idOpt.getAsInt();
            Optional<BlockPos> center = McaHandles.buildingCenter(building);
            Optional<Boolean> rawComplete = McaHandles.effectiveBuildingComplete(village, building);
            TownsteadVillageBuilding.Completeness completeness;
            TownsteadVillageBuilding.EvidenceSource source = TownsteadVillageBuilding.EvidenceSource.MCA_REGISTRY;
            String reason;

            if (rawComplete.isEmpty()) {
                completeness = TownsteadVillageBuilding.Completeness.UNKNOWN;
                reason = "mca_completeness_unknown";
            } else if (rawComplete.get()) {
                completeness = TownsteadVillageBuilding.Completeness.COMPLETE;
                reason = "mca_complete";
            } else {
                Optional<BoundingBox> bounds = McaHandles.buildingBounds(building);
                OptionalInt blockCount = McaHandles.buildingBlockCount(building);
                boolean hasPerBlockCap = hasPerBlockCap(village, building);
                TownsteadBridge.LegacyVerification legacy = bridge().verifyLegacySyntheticBuilding(
                        level, villageId, village, building, id, type, bounds, center, blockCount, hasPerBlockCap);
                switch (legacy.status()) {
                    case VERIFIED -> {
                        completeness = TownsteadVillageBuilding.Completeness.VERIFIED_LEGACY_SYNTHETIC;
                        source = TownsteadVillageBuilding.EvidenceSource.MCA_LEGACY_SYNTHETIC_VERIFIED;
                        reason = legacy.reason();
                    }
                    case UNLOADED_CHUNKS, REJECTED, UNAVAILABLE -> {
                        completeness = TownsteadVillageBuilding.Completeness.INCOMPLETE;
                        reason = legacy.reason();
                    }
                    case NOT_APPLICABLE -> {
                        completeness = TownsteadVillageBuilding.Completeness.INCOMPLETE;
                        reason = "mca_incomplete";
                    }
                    default -> {
                        completeness = TownsteadVillageBuilding.Completeness.INCOMPLETE;
                        reason = "mca_incomplete";
                    }
                }
            }
            out.add(new TownsteadVillageBuilding(
                    id,
                    type,
                    TownsteadBuildings.normalise(type),
                    TownsteadBuildingView.levelOf(type),
                    McaHandles.effectiveBuildingSize(village, building),
                    center,
                    rawComplete,
                    completeness,
                    source,
                    reason));
        }
        return new VillageBuildingReport(true, "", List.copyOf(out));
    }

    private static boolean hasPerBlockCap(Object village, Object building) {
        Optional<Map<?, ?>> blocks = McaHandles.villageEffectiveBlocks(village, building)
                .or(() -> McaHandles.buildingBlocks(building));
        if (blocks.isEmpty()) {
            return false;
        }
        for (Object value : blocks.get().values()) {
            if (value instanceof Collection<?> positions && positions.size() >= 8) {
                return true;
            }
        }
        return false;
    }

    /** Every building registered to a village in {@code level}, memoised for the pass. */
    public List<TownsteadVillageBuilding> buildingsIn(@Nullable ServerLevel level, int villageId) {
        return evaluateVillageBuildings(level, villageId).buildings();
    }

    /**
     * Every registered building of one village, keyed by dimension and village id together. Empty means
     * the village could not be read, which is never the same answer as "it has no buildings".
     */
    public Optional<List<TownsteadVillageBuilding>> villageBuildings(@Nullable MinecraftServer server,
                                                                     @Nullable ResourceLocation dimension, int villageId) {
        VillageBuildingReport report = evaluateVillageBuildings(server, dimension, villageId);
        return report.readable() ? Optional.of(report.buildings()) : Optional.empty();
    }

    /**
     * What a village has of one building type, told apart the way a player needs it told apart (1.7.0):
     * complete buildings, registered-but-incomplete ones, and whether the village could be read at all.
     * An unreadable village is {@code readable == false}, never a confident zero.
     */
    public record BuildingCensus(boolean readable, int complete, int incomplete) {
        public static final BuildingCensus UNREADABLE = new BuildingCensus(false, 0, 0);
    }

    public BuildingCensus buildingCensus(@Nullable ServerLevel level, int villageId, String type, int minimumLevel) {
        VillageBuildingReport report = evaluateVillageBuildings(level, villageId);
        if (!report.readable()) {
            return BuildingCensus.UNREADABLE;
        }
        int complete = 0;
        int incomplete = 0;
        for (TownsteadVillageBuilding view : report.buildings()) {
            if (!view.matches(type) || view.level() < minimumLevel) {
                continue;
            }
            if (view.completeOrUnknown()) {
                complete++;
            } else {
                incomplete++;
            }
        }
        return new BuildingCensus(true, complete, incomplete);
    }

    /** How many buildings of a type (or of any tier of it) the village has, regardless of completeness. */
    public int countBuildings(@Nullable ServerLevel level, int villageId, String type, int minimumLevel) {
        int count = 0;
        for (TownsteadVillageBuilding building : buildingsIn(level, villageId)) {
            if (building.matches(type) && building.level() >= minimumLevel) {
                count++;
            }
        }
        return count;
    }

    public Optional<TownsteadRootView> root(@Nullable ResourceLocation id) {
        if (id == null) {
            return Optional.empty();
        }
        return roots.computeIfAbsent(id, bridge()::root);
    }

    public Optional<TownsteadGeneView> gene(@Nullable ResourceLocation id) {
        if (id == null) {
            return Optional.empty();
        }
        return genes.computeIfAbsent(id, bridge()::gene);
    }

    /**
     * What a profession's progression can reach (spec §5.1), memoised for the pass.
     *
     * <p>The bridge caches these for the whole game run already -- a track cannot change without a
     * datapack reload -- so this second layer exists only to keep an eligibility pass that asks about
     * the same trade for eight villagers down to one map lookup each.
     */
    public TownsteadProfessionTrackView professionTrack(@Nullable String professionId) {
        if (professionId == null || professionId.isEmpty()) {
            return TownsteadProfessionTrackView.none("");
        }
        return tracks.computeIfAbsent(professionId, bridge()::professionTrack);
    }

    /**
     * True when this profession can be asked to advance <em>and</em> we are entitled to say so.
     *
     * <p>Deliberately false when {@code READ_PROFESSION_SPEC} is unbound: an unreadable registry means
     * "cannot tell", and content that cannot be proven achievable must hide rather than be offered on
     * a guess. That is the whole of the 1.4.0 fisherman defect, expressed as one method.
     */
    public boolean canProgress(@Nullable String professionId) {
        return has(TownsteadCapability.READ_PROFESSION_SPEC) && professionTrack(professionId).progressive();
    }

    /**
     * The snapshot a query's {@link TownsteadQuery.Source} names, for an already-resolved target, or
     * {@code null} when it cannot be produced — which the query turns into its {@code missing} answer
     * rather than into a comparison against a default.
     *
     * <p>The subject of each source:
     * <ul>
     *   <li>{@code villager} — the target itself.</li>
     *   <li>{@code calendar} — the server; the target is ignored.</li>
     *   <li>{@code spirit} — the target's home village.</li>
     *   <li>{@code root} — the root the target descends from.</li>
     *   <li>{@code building} — the registered building at the target's workstation, or failing that at
     *       their home. A villager standing in a field is still "at" the farm they work.</li>
     *   <li>{@code gene} — the first path segment is the gene id, so one condition can address any
     *       gene without a second field to carry it. The remaining segments walk that gene.</li>
     * </ul>
     */
    @Nullable
    public Object subject(TownsteadQuery query, @Nullable Entity target) {
        ServerLevel level = target != null && target.level() instanceof ServerLevel server ? server : null;
        return switch (query.source()) {
            case VILLAGER -> villager(target).orElse(null);
            case CALENDAR -> calendar(target == null ? null : target.getServer()).orElse(null);
            case SPIRIT -> {
                OptionalInt villageId = homeVillage(target);
                yield villageId.isPresent() ? spirit(level, villageId.getAsInt()).orElse(null) : null;
            }
            case ROOT -> villager(target)
                    .map(TownsteadVillagerView::rootId)
                    .map(ResourceLocation::tryParse)
                    .flatMap(this::root)
                    .orElse(null);
            case BUILDING -> buildingFor(level, target).orElse(null);
            case GENE -> gene(ResourceLocation.tryParse(query.path().get(0))).orElse(null);
            case HANGOUT -> target == null ? null : bridge().hangoutVisit(target).orElse(null);
        };
    }

    /**
     * The path a query walks once its source has resolved. Identical to {@link TownsteadQuery#path()}
     * except for {@code gene}, whose first segment named the gene itself and has been consumed.
     */
    public static List<String> effectivePath(TownsteadQuery query) {
        List<String> path = query.path();
        return query.source() == TownsteadQuery.Source.GENE ? path.subList(1, path.size()) : path;
    }

    private Optional<TownsteadBuildingView> buildingFor(@Nullable ServerLevel level, @Nullable Entity target) {
        if (level == null || target == null) {
            return Optional.empty();
        }
        Optional<TownsteadBuildingView> atWork = McaCompat.getWorkstationPos(target)
                .flatMap(pos -> buildingAt(level, pos));
        return atWork.isPresent() ? atWork : McaCompat.getHomePos(target).flatMap(pos -> buildingAt(level, pos));
    }

    private static OptionalInt homeVillage(@Nullable Entity target) {
        return target == null ? OptionalInt.empty() : McaCompat.getHomeVillageId(target);
    }
}
