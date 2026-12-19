package dev.otectus.mcaquests.quest.target;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.compat.TownsteadBuildings;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.structure.Structure;

import javax.annotation.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Resolves to a target {@link BlockPos} at runtime for the location-aware objective types (escort
 * destination, build-near site, breed/tame proximity). Resolution is by UUID / MCA lookup, so an
 * unloaded giver or despawned village resolves to {@code empty} (the objective pauses) rather than
 * failing.
 *
 * <pre>
 * { "anchor": "home_village" }                           // the giver's MCA home village
 * { "anchor": "nearest_village", "radius": 128 }         // nearest village to the giver, within radius
 * { "anchor": "nearest_other_village", "radius": 2048 }  // the next village along, never the giver's own
 * { "anchor": "giver_pos" }                               // the giver's current position
 * { "anchor": "villager", "villager": { "mode": "family", "relation": "spouse" } }
 * { "anchor": "workstation" }                             // the giver's job site
 * { "anchor": "bed" }                                     // the giver's home/bed position
 * { "anchor": "coords", "pos": [100, 64, -200] }
 * { "anchor": "townstead_building", "building_type": "dock", "minimum_level": 2 }
 * </pre>
 *
 * <h2>Live anchors and frozen anchors</h2>
 *
 * <p>The point anchors resolve live on every poll, which is what you want: a bed that moves with its
 * owner stays the right destination. The two added in 1.4.1 are {@link #freezes() frozen} instead,
 * because they are <em>choices</em> among several valid answers — which dock, which neighbouring
 * village — and a choice re-made every second is not a destination. See {@link FrozenLocation}.
 *
 * <p>Since 1.8.1 {@code home_village} and {@code nearest_village} are frozen too, bound at acceptance
 * from the giver and the world the quest was accepted in ({@link #bindAtAccept}). They used to resolve
 * through a live giver, so an unloaded giver emptied a home-village job, and {@code nearest_village}
 * then measured from the <em>player</em>: walking to another town changed which village the job meant.
 * Every accepted destination now carries its world, and {@link #binding} says whether it is bound,
 * being searched for, or waiting, instead of answering a bare empty.
 */
public record LocationAnchor(Type type, Optional<Integer> radius,
                             Optional<VillagerTarget> villager, Optional<BlockPos> pos,
                             Optional<String> buildingType, Optional<Integer> minimumLevel,
                             Selection selection) {

    public enum Type {
        HOME_VILLAGE, NEAREST_VILLAGE, GIVER_POS, VILLAGER, WORKSTATION, BED, COORDS,
        /** A registered Townstead/MCA building of a named family (spec §5.4). Frozen at acceptance. */
        TOWNSTEAD_BUILDING,
        /** The nearest registered MCA village that is <em>not</em> the giver's. Frozen at acceptance. */
        NEAREST_OTHER_VILLAGE
    }

    /** Which candidate a frozen anchor picks, when more than one qualifies. */
    public enum Selection {
        NEAREST_TO_GIVER, NEAREST_TO_PLAYER_AT_ACCEPT;

        private static final Codec<Selection> CODEC = Codec.STRING.flatXmap(
                s -> {
                    try {
                        return DataResult.success(Selection.valueOf(s.toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException e) {
                        return DataResult.error(() -> "Unknown anchor selection '" + s
                                + "'; expected nearest_to_giver or nearest_to_player_at_accept");
                    }
                },
                s -> DataResult.success(s.name().toLowerCase(Locale.ROOT)));
    }

    private static final int DEFAULT_NEAREST_RADIUS = 128;
    /** The default reach of {@code nearest_other_village}; a route quest is meant to be a journey. */
    private static final int DEFAULT_OTHER_VILLAGE_RADIUS = 2048;

    private static final Codec<Type> TYPE_CODEC = Codec.STRING.flatXmap(
            s -> {
                try {
                    return DataResult.success(Type.valueOf(s.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    return DataResult.error(() -> "Unknown location anchor: " + s);
                }
            },
            t -> DataResult.success(t.name().toLowerCase(Locale.ROOT)));

    public static final MapCodec<LocationAnchor> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            TYPE_CODEC.fieldOf("anchor").forGetter(LocationAnchor::type),
            StrictCodecs.strictOptional(Codec.INT, "radius").forGetter(LocationAnchor::radius),
            StrictCodecs.strictOptional(VillagerTarget.CODEC, "villager").forGetter(LocationAnchor::villager),
            StrictCodecs.strictOptional(BlockPos.CODEC, "pos").forGetter(LocationAnchor::pos),
            StrictCodecs.strictOptional(Codec.STRING, "building_type").forGetter(LocationAnchor::buildingType),
            StrictCodecs.strictOptional(Codec.INT, "minimum_level").forGetter(LocationAnchor::minimumLevel),
            StrictCodecs.strictOptional(Selection.CODEC, "selection", Selection.NEAREST_TO_GIVER)
                    .forGetter(LocationAnchor::selection)
    ).apply(instance, LocationAnchor::new));

    public static final Codec<LocationAnchor> CODEC = MAP_CODEC.codec();

    /** The pre-1.4.1 shape, for the anchors that take none of the new fields. */
    public LocationAnchor(Type type, Optional<Integer> radius, Optional<VillagerTarget> villager,
                          Optional<BlockPos> pos) {
        this(type, radius, villager, pos, Optional.empty(), Optional.empty(),
                Selection.NEAREST_TO_GIVER);
    }

    /** The minimum registered tier a candidate building must have; {@code 1} by default. */
    public int effectiveMinimumLevel() {
        return Math.max(1, minimumLevel.orElse(1));
    }

    /**
     * True for an anchor whose answer must be decided once and kept. See the class javadoc for why
     * these four and not the others.
     */
    public boolean freezes() {
        return type == Type.TOWNSTEAD_BUILDING || type == Type.NEAREST_OTHER_VILLAGE
                || type == Type.HOME_VILLAGE || type == Type.NEAREST_VILLAGE;
    }

    /**
     * The identity two anchor specs share when they mean the same destination (spec §13.1).
     *
     * <p>Objectives in one quest bind their frozen location under this key, so the "place six lanterns
     * at the dock" and "place twelve chains at the dock" of a single stage are guaranteed to be talking
     * about the same dock. It deliberately omits everything that does not change which candidate is
     * chosen, so two spellings of the same requirement still collide.
     */
    /** Placement-region ceiling for the queued village fallback; capped by server config. */
    private static final int VANILLA_VILLAGE_SEARCH_CHUNKS = 100;

    /**
     * Vanilla's own village structures, for the {@code nearest_village} fallback ({@link #binding}).
     *
     * <p>Built on demand rather than held in a {@code static final}. {@code TagKey.create} names
     * {@code Registries.STRUCTURE}, and touching that class runs {@code BuiltInRegistries}'
     * initialiser, which throws {@code Not bootstrapped} outside a running game — so a constant here
     * would make merely <em>parsing</em> an anchor require a booted Minecraft, and take every codec
     * test that has ever loaded this class down with it. Creating one is an interner lookup, and this
     * runs at most once per objective.
     */
    private static TagKey<Structure> vanillaVillages() {
        return TagKey.create(Registries.STRUCTURE, ResourceLocation.withDefaultNamespace("village"));
    }

    public boolean residentSite() {
        return type == Type.WORKSTATION || type == Type.BED;
    }

    public String fingerprint() {
        return switch (type) {
            case TOWNSTEAD_BUILDING -> "building/" + TownsteadBuildings.normalise(buildingType.orElse(""))
                    + '/' + effectiveMinimumLevel() + '/' + selection.name().toLowerCase(Locale.ROOT);
            case NEAREST_VILLAGE -> "nearest_village/" + effectiveNearestRadius();
            case NEAREST_OTHER_VILLAGE -> "other_village/"
                    + radius.orElse(DEFAULT_OTHER_VILLAGE_RADIUS)
                    + '/' + selection.name().toLowerCase(Locale.ROOT);
            default -> type.name().toLowerCase(Locale.ROOT);
        };
    }

    public Optional<BlockPos> resolve(ServerPlayer player, ActiveQuest active, ServerLevel level) {
        return resolveTarget(player, active, level).map(Resolved::pos);
    }

    /**
     * A resolved anchor: a destination {@link BlockPos} plus, for the village anchors, the MCA village id
     * that resolved it. The id lets callers complete on the village <em>border</em> (anywhere inside the
     * village) rather than within a small radius of its center point.
     */
    public record Resolved(BlockPos pos, OptionalInt villageId) {
        static Resolved of(BlockPos pos) {
            return new Resolved(pos, OptionalInt.empty());
        }
    }

    /**
     * Resolves the anchor in {@code level}, additionally carrying the village id for the village anchors.
     *
     * <p><b>Dimension-safe since 1.8.1.</b> The answer is the quest's {@link #binding} — the destination
     * it accepted, in the world it was accepted in — and it is returned only when that world is
     * {@code level}. Until 1.8.1 a frozen destination crossed into whichever level the caller passed, so
     * the Overworld's coordinates were evaluated in the Nether; and a live village anchor was re-read
     * from the player's own surroundings once the giver unloaded. A caller that needs to know where a
     * destination in another world is asks {@link #binding} instead.
     */
    public Optional<Resolved> resolveTarget(ServerPlayer player, ActiveQuest active, ServerLevel level) {
        return binding(player, active).location()
                .filter(location -> location.dimension().equals(level.dimension().location()))
                .map(FrozenLocation::resolved);
    }

    /**
     * What an accepted objective's destination is right now (1.8.1), as a status rather than a bare
     * empty: an objective that cannot credit has to be able to say why.
     *
     * @param location the destination and its world when {@link Status#BOUND}; empty otherwise
     */
    public record Binding(Status status, Optional<FrozenLocation> location) {

        public enum Status {
            /** Known: a position in a named world. Evaluate against it. */
            BOUND,
            /** A bounded search for it is still running; the job is "finding the destination". */
            PENDING,
            /**
             * An older quest whose destination was never recorded, and nothing loaded can re-establish
             * it. It is not chosen from the player's surroundings; it waits for the giver, or an operator.
             */
            UNBOUND,
            /** The provider cannot answer right now — an unloaded entity, an unsurveyed building. */
            UNAVAILABLE,
            /** A bounded search finished with nothing inside the quest's own selection radius. */
            NOT_FOUND
        }

        public static Binding bound(FrozenLocation location) {
            return new Binding(Status.BOUND, Optional.of(location));
        }

        public static Binding of(Status status) {
            return new Binding(status, Optional.empty());
        }

        public boolean isBound() {
            return status == Status.BOUND;
        }
    }

    /** How long a vanilla-village search that found nothing waits before it is asked again: five minutes. */
    static final long SEARCH_RETRY_TICKS = 6000L;

    /**
     * The destination an accepted objective means, deciding and recording it where that is still
     * provable (1.8.1).
     *
     * <ul>
     *   <li><b>Village anchors</b> ({@link #freezes}) read the binding recorded on the quest. A quest
     *       accepted before 1.8.1 has none for {@code home_village} / {@code nearest_village}; it recovers
     *       one only from evidence: {@code home_village} from the giver's village frozen at accept
     *       ({@link ActiveQuest#villageId()}), {@code nearest_village} from the vanilla fallback 1.7.x
     *       recorded, or either from the giver when the giver is loaded. Never from where the
     *       <em>player</em> is standing: that is how a well in one town became a well in the next.</li>
     *   <li><b>Live anchors</b> (the giver, a villager, a bed, a workstation, coordinates) are read now,
     *       in the world the quest was accepted in first, and labelled with the world they were found
     *       in. Coordinates mean the acceptance world.</li>
     * </ul>
     */
    public Binding binding(ServerPlayer player, ActiveQuest active) {
        MinecraftServer server = player.getServer();
        ServerLevel accepted = server == null ? null : levelOf(server, active.dimension());
        if (freezes()) {
            FrozenLocation existing = active.frozenLocation(fingerprint());
            if (existing != null) {
                return Binding.bound(enrich(active, existing, server));
            }
            if (type == Type.NEAREST_VILLAGE) {
                // 1.7.x froze its vanilla fallback under its own key and nothing else. That record is the
                // evidence of which village this copy meant, so it becomes the binding.
                FrozenLocation prior = active.frozenLocation("nearest_village");
                if (prior != null) {
                    active.freezeLocation(fingerprint(), prior);
                    return Binding.bound(prior);
                }
                FrozenLocation legacy = active.frozenLocation("nearest_village" + LEGACY_VANILLA_SUFFIX);
                if (legacy == null) legacy = active.frozenLocation(fingerprint() + LEGACY_VANILLA_SUFFIX);
                if (legacy != null) {
                    FrozenLocation adopted = FrozenLocation.vanillaVillage(legacy.pos(), legacy.dimension());
                    active.freezeLocation(fingerprint(), adopted);
                    return Binding.bound(enrich(active, adopted, server));
                }
            }
            if (accepted == null) {
                return Binding.of(Binding.Status.UNAVAILABLE);
            }
            Entity giver = accepted.getEntity(active.villagerUuid());
            return switch (type) {
                case HOME_VILLAGE -> bindHome(active, giver, accepted);
                case NEAREST_VILLAGE -> bindNearest(active, giver, accepted, server);
                case TOWNSTEAD_BUILDING -> bindTownsteadBuilding(player, active, giver, accepted);
                default -> giver == null ? Binding.of(Binding.Status.UNBOUND)
                        : choose(player, giver, accepted).map(chosen -> {
                            active.freezeLocation(fingerprint(), chosen);
                            return Binding.bound(chosen);
                        }).orElseGet(() -> Binding.of(Binding.Status.UNAVAILABLE));
            };
        }
        return live(player, active, accepted);
    }

    /**
     * Binds this anchor at acceptance (1.8.1), from the giver the player is talking to and the world they
     * are both in. A no-op for live anchors, which are read when they are asked. A village search that
     * cannot finish on this tick is recorded with its origin and finished later, from there.
     */
    public Binding bindAtAccept(ServerPlayer player, ActiveQuest active, Entity giver, ServerLevel level) {
        if (residentSite()) {
            return ResidentSite.resolve(this, player, active, null, true).destination()
                    .map(Binding::bound).orElseGet(() -> Binding.of(Binding.Status.UNAVAILABLE));
        }
        if (!freezes()) {
            return live(player, active, level);
        }
        FrozenLocation existing = active.frozenLocation(fingerprint());
        if (existing != null) {
            return Binding.bound(existing);
        }
        return switch (type) {
            case HOME_VILLAGE -> bindHome(active, giver, level);
            case NEAREST_VILLAGE -> bindNearest(active, giver, level, level.getServer());
            case TOWNSTEAD_BUILDING -> bindTownsteadBuilding(player, active, giver, level);
            default -> choose(player, giver, level).map(chosen -> {
                active.freezeLocation(fingerprint(), chosen);
                return Binding.bound(chosen);
            }).orElseGet(() -> Binding.of(Binding.Status.UNAVAILABLE));
        };
    }

    /** The key 1.7.x froze a {@code nearest_village} fallback under, beside its fingerprint. */
    static final String LEGACY_VANILLA_SUFFIX = "/vanilla";

    private Binding bindHome(ActiveQuest active, @Nullable Entity giver, ServerLevel level) {
        OptionalInt id = OptionalInt.empty();
        if (giver != null) {
            id = McaCompat.getHomeVillageId(giver);
        }
        if (id.isEmpty() && active.villageId().isPresent()) {
            // The village the giver lived in when the quest was accepted (frozen since 1.5.1). A
            // home_village quest is never offered by a villager with no home, so this is that home.
            id = active.villageId();
        }
        if (id.isEmpty()) {
            return Binding.of(giver == null ? Binding.Status.UNBOUND : Binding.Status.UNAVAILABLE);
        }
        int villageId = id.getAsInt();
        Optional<BlockPos> center = McaCompat.villageCenter(level, villageId);
        if (center.isEmpty()) {
            return Binding.of(Binding.Status.UNAVAILABLE); // MCA could not be asked; never evidence it is gone
        }
        FrozenLocation bound = FrozenLocation.village(center.get(), level.dimension().location(), villageId);
        active.freezeLocation(fingerprint(), bound);
        return Binding.bound(bound);
    }

    /**
     * {@code nearest_village}: MCA's nearest village to the giver within the anchor's radius, else the
     * nearest vanilla village start found from the giver's position, accepted only when it lies within
     * that same radius horizontally. The radius is gameplay blocks; the structure search's own budget is
     * placement regions, and its answer is never trusted as a bound on its own.
     */
    private Binding bindNearest(ActiveQuest active, @Nullable Entity giver, ServerLevel level,
                                @Nullable MinecraftServer server) {
        String key = fingerprint();
        LocationSearch search = active.locationSearch(key);
        if (search == null) {
            LocationSearch old = active.locationSearch("nearest_village");
            if (old != null) {
                search = LocationSearch.start(old.origin(), old.dimension(), old.startedAt());
                active.recordLocationSearch(key, search);
            }
        }
        long now = level.getGameTime();
        if (search == null) {
            if (giver == null) {
                return Binding.of(Binding.Status.UNBOUND);
            }
            BlockPos from = giver.blockPosition();
            Optional<FrozenLocation> mca = nearestMcaVillage(level, from);
            if (mca.isPresent()) {
                active.freezeLocation(key, mca.get());
                return Binding.bound(mca.get());
            }
            search = LocationSearch.start(from, level.dimension().location(), now);
            active.recordLocationSearch(key, search);
        }
        ServerLevel searchLevel = server == null ? null : levelOf(server, search.dimension());
        if (searchLevel == null) {
            return Binding.of(Binding.Status.UNAVAILABLE);
        }
        // MCA may have taken the village over since the search began: the same bounded question, from
        // the same origin, answered by the better provider.
        Optional<FrozenLocation> mca = nearestMcaVillage(searchLevel, search.origin());
        if (mca.isPresent()) {
            active.freezeLocation(key, mca.get());
            return Binding.bound(mca.get());
        }
        if (search.missed() && now - search.missedAt() < SEARCH_RETRY_TICKS) {
            return Binding.of(Binding.Status.NOT_FOUND);
        }
        java.util.concurrent.CompletableFuture<Optional<BlockPos>> found =
                new StructureTarget(Optional.empty(), Optional.of(vanillaVillages()))
                        .locateAsync(searchLevel, search.origin(), vanillaSearchRegions(effectiveNearestRadius()));
        if (!found.isDone() || found.isCompletedExceptionally()) {
            // Still running, refused for lack of queue room, or failed: none of those is "no village
            // here", so the search stays open and is asked again rather than recorded as a miss (1.9.0).
            return Binding.of(Binding.Status.PENDING);
        }
        Optional<BlockPos> start = found.getNow(Optional.empty());
        if (start.isPresent() && withinSelection(search.origin(), start.get(), effectiveNearestRadius())) {
            FrozenLocation bound = FrozenLocation.vanillaVillage(start.get(), search.dimension());
            active.freezeLocation(key, bound);
            return Binding.bound(bound);
        }
        active.recordLocationSearch(key, search.miss(now));
        return Binding.of(Binding.Status.NOT_FOUND);
    }

    private Optional<FrozenLocation> nearestMcaVillage(ServerLevel level, BlockPos from) {
        OptionalInt id = McaCompat.findNearestVillageId(level, from, effectiveNearestRadius());
        if (id.isEmpty()) {
            return Optional.empty();
        }
        return McaCompat.villageCenter(level, id.getAsInt())
                .map(center -> FrozenLocation.village(center, level.dimension().location(), id.getAsInt()));
    }

    /** The radius a {@code nearest_village} anchor selects within, in blocks. */
    public int effectiveNearestRadius() {
        return radius.orElse(DEFAULT_NEAREST_RADIUS);
    }

    /**
     * Whether a located village start lies within the anchor's selection radius of where the search
     * began, horizontally and inclusively, in {@code long} arithmetic. Pure, for the tests.
     */
    static boolean withinSelection(BlockPos origin, BlockPos candidate, int radius) {
        long dx = (long) candidate.getX() - origin.getX();
        long dz = (long) candidate.getZ() - origin.getZ();
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    /**
     * How many placement regions the vanilla-village search may look through for a selection radius
     * of {@code blocks}: enough to cover the radius even for a structure set spaced eight chunks apart,
     * and never more than the old fixed ceiling. The search stops at its first valid start anyway; this
     * only bounds how far a fruitless one walks.
     */
    static int vanillaSearchRegions(int blocks) {
        return Math.max(1, Math.min(VANILLA_VILLAGE_SEARCH_CHUNKS, (int) Math.ceil(blocks / 128.0D)));
    }

    /**
     * Adds the MCA village a vanilla-located binding turned out to be, if MCA now has one whose border
     * (with MCA's own 32-block player margin) contains the bound position. The position is kept: the
     * village becomes known, the destination does not move (1.8.1).
     */
    private FrozenLocation enrich(ActiveQuest active, FrozenLocation location, @Nullable MinecraftServer server) {
        if (location.villageId().isPresent() || server == null
                || location.effectiveProvenance(type) != FrozenLocation.Provenance.VANILLA_VILLAGE) {
            return location;
        }
        ServerLevel level = levelOf(server, location.dimension());
        if (level == null) {
            return location;
        }
        OptionalInt id = McaCompat.findNearestVillageId(level, location.pos(), ENRICH_MARGIN);
        if (id.isEmpty() || !McaCompat.isWithinVillage(level, id.getAsInt(), location.pos(), ENRICH_MARGIN)) {
            return location;
        }
        FrozenLocation enriched = location.withVillage(id.getAsInt());
        return active.enrichLocation(fingerprint(), enriched) ? enriched : location;
    }

    /** MCA's own margin for "a player is in this village". */
    private static final int ENRICH_MARGIN = 32;

    /**
     * A live anchor read now: in the world the quest was accepted in first, then — for a giver or villager
     * who has since crossed over — the player's own. Labelled with the world it was found in.
     */
    private Binding live(ServerPlayer player, ActiveQuest active, @Nullable ServerLevel accepted) {
        if (residentSite()) {
            return ResidentSite.resolve(this, player, active, null, false).destination()
                    .map(Binding::bound).orElseGet(() -> Binding.of(Binding.Status.UNAVAILABLE));
        }
        if (type == Type.COORDS) {
            ResourceLocation dimension = accepted != null ? accepted.dimension().location() : active.dimension();
            return pos.map(p -> Binding.bound(FrozenLocation.live(p, dimension, OptionalInt.empty(),
                            FrozenLocation.Provenance.POSITION)))
                    .orElseGet(() -> Binding.of(Binding.Status.UNAVAILABLE));
        }
        ServerLevel here = player.serverLevel();
        for (ServerLevel level : accepted == null || accepted == here
                ? List.of(here) : List.of(accepted, here)) {
            Optional<Resolved> resolved = resolveTarget(player, level.getEntity(active.villagerUuid()), level);
            if (resolved.isPresent()) {
                return Binding.bound(FrozenLocation.live(resolved.get().pos(), level.dimension().location(),
                        resolved.get().villageId(), FrozenLocation.Provenance.ENTITY));
            }
        }
        return Binding.of(Binding.Status.UNAVAILABLE);
    }

    @Nullable
    private static ServerLevel levelOf(MinecraftServer server, ResourceLocation dimension) {
        return server.getLevel(net.minecraft.resources.ResourceKey.create(Registries.DIMENSION, dimension));
    }

    /**
     * The area an objective with this anchor and {@code workRadius} credits, when its destination is
     * bound (1.8.1). Empty otherwise; {@link #binding} says why.
     */
    public Optional<ObjectiveArea> area(ServerPlayer player, ActiveQuest active, int workRadius) {
        return binding(player, active).location().map(location -> ObjectiveArea.of(type, location, workRadius));
    }

    /**
     * The frozen destination for this anchor on this quest, choosing and recording one if the quest
     * does not have it yet. Empty when no candidate is currently resolvable — the objective pauses,
     * exactly as it does for an unloaded giver, and tries again later.
     *
     * <p>Kept for callers written against 1.4.1; {@link #binding} is the same question with its status.
     */
    public Optional<FrozenLocation> frozen(ServerPlayer player, ActiveQuest active, ServerLevel level) {
        return freezes() ? binding(player, active).location() : Optional.empty();
    }

    /**
     * Picks the candidate a frozen anchor should keep. Deterministic: nearest by squared distance,
     * ties broken by the registered id, so two players accepting the same quest in the same world get
     * the same building and a test can assert on it.
     */
    public Optional<FrozenLocation> choose(ServerPlayer player, @Nullable Entity giver, ServerLevel level) {
        return switch (type) {
            case TOWNSTEAD_BUILDING -> chooseBuilding(player, giver, level);
            case NEAREST_OTHER_VILLAGE -> chooseOtherVillage(player, giver, level);
            default -> resolveTarget(player, giver, level)
                    .map(resolved -> new FrozenLocation(resolved.pos(), level.dimension().location(),
                            resolved.villageId(), OptionalInt.empty(), Optional.empty(), OptionalInt.empty()));
        };
    }

    private Binding bindTownsteadBuilding(@Nullable ServerPlayer player, ActiveQuest active,
                                         @Nullable Entity giver, ServerLevel level) {
        if (!TownsteadEvaluation.has(TownsteadCapability.READ_BUILDING)) {
            return Binding.of(Binding.Status.UNAVAILABLE);
        }
        OptionalInt villageId = active.villageId();
        if (villageId.isEmpty() && giver != null) {
            villageId = McaCompat.getHomeVillageId(giver);
        }
        if (villageId.isEmpty()) {
            return Binding.of(giver == null ? Binding.Status.UNBOUND : Binding.Status.UNAVAILABLE);
        }
        TownsteadEvaluation.VillageBuildingReport report =
                new TownsteadEvaluation().evaluateVillageBuildings(level, villageId.getAsInt());
        if (!report.readable()) {
            return Binding.of(Binding.Status.UNAVAILABLE);
        }
        BlockPos from = (selection == Selection.NEAREST_TO_PLAYER_AT_ACCEPT || giver == null)
                ? (player != null ? player.blockPosition() : BlockPos.ZERO)
                : giver.blockPosition();
        Optional<TownsteadVillageBuilding> best = selectBuildingCandidate(
                report.buildings(), buildingType.orElse(""), effectiveMinimumLevel(), from);
        if (best.isEmpty()) {
            return Binding.of(Binding.Status.PENDING);
        }
        TownsteadVillageBuilding b = best.get();
        FrozenLocation chosen = FrozenLocation.building(
                b.center(), level.dimension().location(), villageId.getAsInt(),
                b.id(), TownsteadBuildings.normalise(b.type()), b.level());
        active.freezeLocation(fingerprint(), chosen);
        return Binding.bound(chosen);
    }

    private Optional<FrozenLocation> chooseBuilding(@Nullable ServerPlayer player, @Nullable Entity giver,
                                                    ServerLevel level) {
        if (giver == null || !TownsteadEvaluation.has(TownsteadCapability.READ_BUILDING)) {
            return Optional.empty();
        }
        OptionalInt villageId = McaCompat.getHomeVillageId(giver);
        if (villageId.isEmpty()) {
            return Optional.empty();
        }
        TownsteadEvaluation.VillageBuildingReport report =
                new TownsteadEvaluation().evaluateVillageBuildings(level, villageId.getAsInt());
        if (!report.readable()) {
            return Optional.empty();
        }
        BlockPos from = (selection == Selection.NEAREST_TO_PLAYER_AT_ACCEPT && player != null)
                ? player.blockPosition() : giver.blockPosition();
        return selectBuildingCandidate(report.buildings(), buildingType.orElse(""), effectiveMinimumLevel(), from)
                .map(b -> FrozenLocation.building(b.center(), level.dimension().location(), villageId.getAsInt(),
                        b.id(), TownsteadBuildings.normalise(b.type()), b.level()));
    }

    private static Optional<TownsteadVillageBuilding> selectBuildingCandidate(
            List<TownsteadVillageBuilding> buildings,
            String wantedType,
            int minimumLevel,
            @javax.annotation.Nullable BlockPos from) {
        BlockPos origin = from != null ? from : BlockPos.ZERO;
        TownsteadVillageBuilding best = null;
        int bestTierScore = Integer.MAX_VALUE;
        double bestDistance = Double.MAX_VALUE;
        for (TownsteadVillageBuilding candidate : buildings) {
            if (!candidate.matches(wantedType) || candidate.level() < minimumLevel || !candidate.hasCenter()) {
                continue;
            }
            int tierScore = switch (candidate.completeness()) {
                case COMPLETE, VERIFIED_LEGACY_SYNTHETIC -> 0;
                case UNKNOWN -> 1;
                case INCOMPLETE -> 2;
            };
            double distance = candidate.center().distSqr(origin);
            if (best == null
                    || tierScore < bestTierScore
                    || (tierScore == bestTierScore && distance < bestDistance)
                    || (tierScore == bestTierScore && distance == bestDistance && candidate.id() < best.id())) {
                best = candidate;
                bestTierScore = tierScore;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }

    private Optional<FrozenLocation> chooseOtherVillage(ServerPlayer player, @Nullable Entity giver,
                                                        ServerLevel level) {
        BlockPos from = giver != null ? giver.blockPosition() : player.blockPosition();
        OptionalInt home = giver == null ? OptionalInt.empty() : McaCompat.getHomeVillageId(giver);
        OptionalInt chosen = McaCompat.findNearestVillageIdExcluding(level, from,
                radius.orElse(DEFAULT_OTHER_VILLAGE_RADIUS), home);
        if (chosen.isEmpty()) {
            return Optional.empty();
        }
        return McaCompat.villageCenter(level, chosen.getAsInt())
                .map(center -> FrozenLocation.village(center, level.dimension().location(), chosen.getAsInt()));
    }

    /**
     * As {@link #resolveTarget(ServerPlayer, ActiveQuest, ServerLevel)}, but keyed on the giver entity
     * rather than on an accepted quest — which is all the {@link ActiveQuest} was ever used for here.
     *
     * <p>This is what lets a location objective answer "would I already be satisfied?" while its quest is
     * merely being <em>offered</em> and no {@code ActiveQuest} exists yet, so a quest whose destination
     * has already been reached is never offered in the first place.
     */
    public Optional<Resolved> resolveTarget(ServerPlayer player, @Nullable Entity giver, ServerLevel level) {
        return switch (type) {
            case HOME_VILLAGE -> Optional.ofNullable(giver).flatMap(g ->
                    McaCompat.getHomeVillageCenter(g).map(c -> new Resolved(c, McaCompat.getHomeVillageId(g))));
            case NEAREST_VILLAGE -> {
                BlockPos from = giver != null ? giver.blockPosition() : player.blockPosition();
                OptionalInt id = McaCompat.findNearestVillageId(level, from, radius.orElse(DEFAULT_NEAREST_RADIUS));
                yield id.isPresent()
                        ? McaCompat.villageCenter(level, id.getAsInt()).map(c -> new Resolved(c, id))
                        : Optional.empty();
            }
            case GIVER_POS -> Optional.ofNullable(giver).map(Entity::blockPosition).map(Resolved::of);
            case VILLAGER -> villager.flatMap(v -> v.resolveFrom(player, giver, level))
                    .map(Entity::blockPosition).map(Resolved::of);
            case WORKSTATION -> resident(player, giver, level).flatMap(McaCompat::getWorkstationPos)
                    .map(Resolved::of);
            case BED -> resident(player, giver, level).flatMap(McaCompat::getHomePos).map(Resolved::of);
            case COORDS -> pos.map(Resolved::of);
            // Offer-time resolution of a frozen anchor: nothing is recorded, so this answers "is there
            // a candidate at all?" without committing the quest to one before it has been accepted.
            case TOWNSTEAD_BUILDING, NEAREST_OTHER_VILLAGE ->
                    choose(player, giver, level).map(FrozenLocation::resolved);
        };
    }

    /**
     * Whose home or workplace {@code bed} / {@code workstation} means.
     *
     * <p>It used to mean the giver's, always — the {@code villager} field on this record existed but
     * was read only by the {@code villager} anchor. That is a bug and not only a cosmetic one: an
     * escort whose escortee is somebody other than the giver ("walk my parent home") was resolved to
     * the <em>giver's</em> bed, so the quest walked the wrong person to the wrong house, and any
     * marker drawn on it would have been marking a bed that has nothing to do with the objective.
     *
     * <p>Defaults to the giver when no {@code villager} is stated, so every pack that has ever been
     * written keeps its current behaviour.
     */
    private Optional<Entity> resident(ServerPlayer player, @Nullable Entity giver, ServerLevel level) {
        if (villager.isEmpty()) {
            return Optional.ofNullable(giver);
        }
        return villager.get().resolveFrom(player, giver, level).map(e -> (Entity) e);
    }

    /**
     * As {@link #describe()}, but naming the villager a {@code bed} / {@code workstation} anchor
     * belongs to when that villager can be identified — "Anna's home" rather than "their home".
     *
     * <p>"their home" is ambiguous the moment the escortee is not the giver, which is exactly the
     * case the {@code villager} field above exists to express.
     */
    public Component describe(ServerPlayer player, ActiveQuest active, ServerLevel level) {
        return switch (type) {
            // "their home" is ambiguous the moment the escortee is not the giver, which is exactly what
            // the villager field above exists to express.
            case BED -> named("mcaquests.anchor.home_of", player, active, level);
            case WORKSTATION -> named("mcaquests.anchor.workstation_of", player, active, level);
            // "the villager" and "them" name nobody. The mod knows who these are.
            case VILLAGER -> villager.<Component>map(v -> v.describeResolved(player, active, level))
                    .orElseGet(this::describe);
            case GIVER_POS -> active.villagerName();
            default -> describe();
        };
    }

    /** {@code key} filled with the anchor's villager, or the generic label when there is nobody to name. */
    private Component named(String key, ServerPlayer player, ActiveQuest active, ServerLevel level) {
        return villager.<Component>map(v -> Component.translatable(key, v.describeResolved(player, active, level)))
                .orElseGet(this::describe);
    }

    /**
     * What a marker on this anchor is standing on, so it draws a bed rather than a generic pin.
     *
     * <p>{@code resolvedToVillage} is passed rather than inferred because two anchors that resolve
     * the same way still mean different things: a {@code coords} anchor that happens to land inside a
     * village is still a coordinate, while {@code nearest_village} is a village whether or not the
     * resolver managed to attach an id to it.
     */
    public dev.otectus.mcaquests.quest.guidance.GuidanceKind guidanceKind(boolean resolvedToVillage) {
        if (resolvedToVillage) {
            return dev.otectus.mcaquests.quest.guidance.GuidanceKind.VILLAGE;
        }
        return switch (type) {
            case BED -> dev.otectus.mcaquests.quest.guidance.GuidanceKind.HOME;
            case WORKSTATION -> dev.otectus.mcaquests.quest.guidance.GuidanceKind.WORKSTATION;
            case HOME_VILLAGE, NEAREST_VILLAGE, NEAREST_OTHER_VILLAGE ->
                    dev.otectus.mcaquests.quest.guidance.GuidanceKind.VILLAGE;
            case VILLAGER -> dev.otectus.mcaquests.quest.guidance.GuidanceKind.VILLAGER;
            case TOWNSTEAD_BUILDING -> dev.otectus.mcaquests.quest.guidance.GuidanceKind.STRUCTURE;
            case GIVER_POS, COORDS -> dev.otectus.mcaquests.quest.guidance.GuidanceKind.LOCATION;
        };
    }

    public Component describe() {
        return switch (type) {
            case HOME_VILLAGE, NEAREST_VILLAGE -> Component.translatable("mcaquests.anchor.village");
            case NEAREST_OTHER_VILLAGE -> Component.translatable("mcaquests.anchor.other_village");
            case GIVER_POS -> Component.translatable("mcaquests.anchor.giver");
            case VILLAGER -> villager.map(VillagerTarget::describe)
                    .orElseGet(() -> Component.translatable("mcaquests.anchor.villager"));
            case WORKSTATION -> Component.translatable("mcaquests.anchor.workstation");
            case BED -> Component.translatable("mcaquests.anchor.home");
            case COORDS -> Component.translatable("mcaquests.anchor.location");
            case TOWNSTEAD_BUILDING -> Component.translatable("mcaquests.anchor.townstead_building",
                    dev.otectus.mcaquests.quest.TownsteadNames.building(buildingType.orElse("")),
                    effectiveMinimumLevel());
        };
    }

    /**
     * Why an objective anchored here cannot be offered, if it cannot.
     *
     * <p>Deliberately narrow. Most anchors that fail to resolve fail <em>temporarily</em> — a chunk is
     * unloaded, a building has not been surveyed yet — and withholding a quest for that would be worse
     * than offering one the player has to travel to. The one case this reports is structural: a
     * {@code home_village} anchor on a giver who has no home village is not a place that might turn up
     * later, it is a place that does not exist, and "escort them to the village centre" from a villager
     * who lives nowhere can never be finished.
     */
    public Optional<Component> travelRefusal(QuestContext context) {
        if (residentSite()) {
            ResidentSite result = ResidentSite.read(resident(context.player(), context.villager(), context.level())
                    .orElse(null), type == Type.WORKSTATION);
            if (result.destination().isEmpty()) return Optional.of(result.reason());
        }
        return unofferableReason(context);
    }

    public Optional<Component> unofferableReason(QuestContext context) {
        if (type == Type.HOME_VILLAGE && !McaCompat.hasHomeVillage(context.villager())) {
            return Optional.of(Component.translatable("mcaquests.unofferable.no_home_village"));
        }
        return Optional.empty();
    }

    /** Cross-field validation surfaced by the owning objective's validator. */
    public void validate(String prefix, List<String> errors) {
        if (type == Type.COORDS && pos.isEmpty()) {
            errors.add(prefix + " uses anchor 'coords' but has no 'pos'.");
        }
        if (type == Type.VILLAGER && villager.isEmpty()) {
            errors.add(prefix + " uses anchor 'villager' but has no 'villager'.");
        }
        if (type == Type.TOWNSTEAD_BUILDING) {
            if (buildingType.isEmpty() || buildingType.get().isBlank()) {
                errors.add(prefix + " uses anchor 'townstead_building' but has no 'building_type'.");
            } else if (!TownsteadBuildings.isKnownFamily(buildingType.get())) {
                errors.add(prefix + " uses anchor 'townstead_building' with unknown family '"
                        + buildingType.get() + "'; expected one of " + TownsteadBuildings.families() + ".");
            }
        }
        if (type != Type.TOWNSTEAD_BUILDING && buildingType.isPresent()) {
            errors.add(prefix + " sets 'building_type' on anchor '" + type.name().toLowerCase(Locale.ROOT)
                    + "', which ignores it.");
        }
        minimumLevel.ifPresent(level -> {
            if (level < 1) {
                errors.add(prefix + " has minimum_level " + level + " (must be >= 1).");
            }
        });
        radius.ifPresent(r -> {
            if (r <= 0) {
                errors.add(prefix + " has radius " + r + " (must be > 0).");
            }
        });
        // `villager` means something on exactly three anchors. Saying it anywhere else is a silent
        // no-op, and a silent no-op in a datapack is a bug the author will never be told about.
        if (villager.isPresent() && type != Type.VILLAGER && type != Type.BED && type != Type.WORKSTATION) {
            errors.add(prefix + " sets 'villager' on anchor '" + type.name().toLowerCase(Locale.ROOT)
                    + "', which ignores it; it is read only by 'villager', 'bed' and 'workstation'.");
        }
        villager.ifPresent(v -> v.validate(prefix + " villager", errors));
    }
}
