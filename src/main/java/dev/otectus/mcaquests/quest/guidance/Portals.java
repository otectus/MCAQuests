package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.target.StructureTarget;
import dev.otectus.mcaquests.state.KnownPlaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The next leg, from where the player is standing, toward the dimension a quest wants.
 *
 * <p>A small route graph, not a pathfinder: its vertices are dimensions and its edges are transitions
 * the mod has a reason to believe in. An edge comes from one of three places, and each answer says
 * which:
 *
 * <ul>
 *   <li><b>A lit Nether portal the game has indexed nearby</b>, read from the point-of-interest index.
 *       Verified this pass.</li>
 *   <li><b>A portal this player has walked through</b> ({@link KnownPlaces}), revalidated against the
 *       blocks standing there whenever its chunk is loaded and dropped when they are gone.</li>
 *   <li><b>A stronghold</b>, for the End, labelled as a place to search. A stronghold is not a
 *       verified, lit End portal and is never called one.</li>
 * </ul>
 *
 * <p>Everything else has no edge, and says so with a typed {@link Status} instead of the empty answer
 * that, before 1.9.0, made "go to the End" point at nothing while "kill an enderman in the End" at
 * least said to find a stronghold. A modded dimension gets a route only from a portal the player has
 * actually used whose blocks are in the {@code mcaquests:route_portals} tag; the mod does not assume
 * obsidian frames or vanilla coordinate scaling for a world it knows nothing about.
 */
public final class Portals {

    /** Blocks around the player worth looking for a portal in. Past that, the walk <em>is</em> the quest. */
    private static final int PORTAL_SEARCH_RADIUS = 192;
    /** Compatibility radius argument; strongholds use their finite placement list. */
    private static final int STRONGHOLD_SEARCH_CHUNKS = 100;
    /** How far from a remembered position a portal block may stand and still be that portal. */
    private static final int VALIDATE_RADIUS = 3;

    private static final ResourceLocation STRONGHOLD = ResourceLocation.withDefaultNamespace("stronghold");

    /** Blocks that are a way between dimensions. Packs add a modded portal's block to it. */
    public static final TagKey<Block> ROUTE_PORTALS =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "route_portals"));

    private Portals() {
    }

    /** What is known about the way to a dimension. */
    public enum Status {
        /** Already there. */
        HERE,
        /** A next leg is known: see {@link Route#pos()}. */
        FOUND,
        /** A search for the next leg is queued or running. */
        SEARCHING,
        /** The search could not run yet and will be asked again. */
        DEFERRED,
        /** This kind of route is understood, and none is known from here. */
        NO_KNOWN_ROUTE,
        /** The mod does not know how this dimension is entered at all. */
        UNSUPPORTED
    }

    /** What the leg's position is. */
    public enum Leg {
        NONE,
        /** A lit Nether portal the game has indexed, verified this pass. */
        LIT_PORTAL,
        /** A portal this player has used before. */
        REMEMBERED_PORTAL,
        /** A stronghold to search for an End portal. */
        STRONGHOLD
    }

    /**
     * The next leg toward a dimension.
     *
     * @param via the dimension this leg leads into, which is not the final destination when the route
     *            has more than one leg (the End from the Nether goes by way of the Overworld)
     */
    public record Route(Status status, Optional<BlockPos> pos, Leg leg, ResourceKey<Level> via,
                        ResourceKey<Level> destination) {

        private static Route none(Status status, ResourceKey<Level> destination) {
            return new Route(status, Optional.empty(), Leg.NONE, destination, destination);
        }

        public boolean found() {
            return status == Status.FOUND && pos.isPresent();
        }

        /** True when this leg leads somewhere other than the final destination. */
        public boolean indirect() {
            return !via.equals(destination);
        }

        /** The leg as a marker target in {@code level}, or empty when there is nothing to point at. */
        public Optional<GuidanceTarget> target(ServerLevel level, int arriveRadius) {
            if (!found()) {
                return Optional.empty();
            }
            Component name = DisplayNames.name(via.location());
            return Optional.of(switch (leg) {
                case STRONGHOLD -> GuidanceTarget.ofPos(pos.get(), level, GuidanceKind.STRUCTURE,
                        Component.translatable("mcaquests.guidance.route.stronghold"), Math.max(arriveRadius, 24), true);
                case REMEMBERED_PORTAL -> GuidanceTarget.ofPos(pos.get(), level, GuidanceKind.PORTAL,
                        Component.translatable("mcaquests.guidance.route.known", name), arriveRadius, false)
                        .asLastKnown();
                default -> GuidanceTarget.ofPos(pos.get(), level, GuidanceKind.PORTAL,
                        Component.translatable("mcaquests.guidance.route_to", name), arriveRadius, false);
            });
        }

        /** What to tell the player when there is no leg to point at. */
        public Component explanation() {
            Component name = DisplayNames.name(destination.location());
            return switch (status) {
                case SEARCHING -> Component.translatable("mcaquests.guidance.route.searching", name);
                case DEFERRED -> Component.translatable("mcaquests.guidance.route.deferred", name);
                case UNSUPPORTED -> Component.translatable("mcaquests.guidance.route.unsupported", name);
                default -> Component.translatable(noRouteKey(destination.location()), name);
            };
        }
    }

    /**
     * The wording for a dimension with no known way in: the vanilla ones get a sentence naming how they
     * are entered. "Find or build a portal there" is true of the Nether and false of the End.
     */
    public static String noRouteKey(ResourceLocation dimension) {
        if (Level.NETHER.location().equals(dimension)) {
            return "mcaquests.guidance.dimension.no_route.nether";
        }
        if (Level.END.location().equals(dimension)) {
            return "mcaquests.guidance.dimension.no_route.the_end";
        }
        if (Level.OVERWORLD.location().equals(dimension)) {
            return "mcaquests.guidance.dimension.no_route.overworld";
        }
        return "mcaquests.guidance.dimension.no_route";
    }

    /**
     * The next leg from {@code from} in {@code level} toward {@code destination}.
     *
     * @param known the player's own portal observations, or {@code null} to use none
     */
    public static Route route(ServerLevel level, BlockPos from, ResourceKey<Level> destination,
                              @Nullable KnownPlaces known) {
        ResourceKey<Level> here = level.dimension();
        if (here.equals(destination)) {
            return Route.none(Status.HERE, destination);
        }
        // A portal this player has used between exactly these two dimensions outranks everything
        // else for a dimension the mod cannot reason about, and is a fallback for the ones it can.
        Optional<Route> remembered = remembered(level, from, destination, destination, known);
        if (Level.END.equals(destination)) {
            if (Level.NETHER.equals(here)) {
                // Two legs: back to the Overworld first. The stronghold is searched for from there.
                Route home = netherHop(level, from, Level.OVERWORLD, destination, known);
                return home.status() == Status.NO_KNOWN_ROUTE || home.found() ? home
                        : Route.none(home.status(), destination);
            }
            if (!Level.OVERWORLD.equals(here)) {
                return remembered.orElseGet(() -> Route.none(Status.UNSUPPORTED, destination));
            }
            if (remembered.isPresent()) {
                return remembered.get();
            }
            return stronghold(level, from, destination);
        }
        if (Level.NETHER.equals(destination)
                || (Level.NETHER.equals(here) && Level.OVERWORLD.equals(destination))) {
            return netherHop(level, from, destination, destination, known);
        }
        if (Level.END.equals(here) && Level.OVERWORLD.equals(destination)) {
            // A portal the player has used, or the exit portal at the island's centre when its blocks
            // are loaded and lit. Before the dragon falls there is no exit portal, and none is promised.
            return remembered.or(() -> exitPortal(level))
                    .orElseGet(() -> Route.none(Status.NO_KNOWN_ROUTE, destination));
        }
        return remembered.orElseGet(() -> Route.none(Status.UNSUPPORTED, destination));
    }

    /**
     * The 1.8 answer, kept for callers that only want a position: where to go, or empty when no
     * verified leg is known yet.
     */
    public static Optional<BlockPos> routeTo(ServerLevel level, BlockPos from,
                                             ResourceKey<Level> destination) {
        return route(level, from, destination, null).pos();
    }

    private static Route netherHop(ServerLevel level, BlockPos from, ResourceKey<Level> via,
                                   ResourceKey<Level> destination, @Nullable KnownPlaces known) {
        Optional<BlockPos> lit = nearestNetherPortal(level, from);
        if (lit.isPresent()) {
            return new Route(Status.FOUND, lit, Leg.LIT_PORTAL, via, destination);
        }
        return remembered(level, from, via, destination, known)
                .orElseGet(() -> new Route(Status.NO_KNOWN_ROUTE, Optional.empty(), Leg.NONE, via, destination));
    }

    /**
     * A portal the player has used from this dimension into {@code via}, if it still stands.
     *
     * <p>A remembered portal whose chunk is loaded is checked against the blocks there. One that has
     * been broken is forgotten on the spot: the route is stale, the final objective is untouched, and
     * the next answer is whatever else is known. One whose chunk is not loaded is offered as
     * remembered, which is what its label says.
     */
    private static Optional<Route> remembered(ServerLevel level, BlockPos from, ResourceKey<Level> via,
                                              ResourceKey<Level> destination, @Nullable KnownPlaces known) {
        if (known == null) {
            return Optional.empty();
        }
        ResourceLocation here = level.dimension().location();
        for (int attempt = 0; attempt < KnownPlaces.MAX_PORTALS; attempt++) {
            Optional<KnownPlaces.Portal> portal = known.portal(here, via.location(), from);
            if (portal.isEmpty()) {
                return Optional.empty();
            }
            BlockPos pos = portal.get().fromPos();
            if (level.isLoaded(pos) && !portalStandsAt(level, pos)) {
                known.forgetPortal(portal.get());
                continue;
            }
            return Optional.of(new Route(Status.FOUND, Optional.of(pos), Leg.REMEMBERED_PORTAL, via, destination));
        }
        return Optional.empty();
    }

    /** Whether a block of the {@link #ROUTE_PORTALS} tag stands within a few blocks of {@code pos}. */
    public static boolean portalStandsAt(ServerLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -VALIDATE_RADIUS; dx <= VALIDATE_RADIUS; dx++) {
            for (int dy = -VALIDATE_RADIUS; dy <= VALIDATE_RADIUS; dy++) {
                for (int dz = -VALIDATE_RADIUS; dz <= VALIDATE_RADIUS; dz++) {
                    cursor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    if (level.isLoaded(cursor) && level.getBlockState(cursor).is(ROUTE_PORTALS)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The End's exit portal, when the chunk at the island's centre is loaded and an end portal block
     * stands there. Read from the loaded blocks only, in a small box around the fountain.
     */
    private static Optional<Route> exitPortal(ServerLevel level) {
        BlockPos centre = new BlockPos(0, 0, 0);
        if (!level.isLoaded(centre)) {
            return Optional.empty();
        }
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = top + 1; y >= Math.max(level.getMinBuildHeight(), top - 8); y--) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    cursor.set(dx, y, dz);
                    if (level.getBlockState(cursor).is(net.minecraft.world.level.block.Blocks.END_PORTAL)) {
                        return Optional.of(new Route(Status.FOUND, Optional.of(cursor.immutable()),
                                Leg.LIT_PORTAL, Level.OVERWORLD, Level.OVERWORLD));
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static Route stronghold(ServerLevel level, BlockPos from, ResourceKey<Level> destination) {
        CompletableFuture<Optional<BlockPos>> search;
        try {
            search = new StructureTarget(Optional.of(STRONGHOLD), Optional.empty())
                    .locateAsync(level, from, STRONGHOLD_SEARCH_CHUNKS);
        } catch (RuntimeException failure) {
            return Route.none(Status.DEFERRED, destination);
        }
        if (!search.isDone()) {
            return Route.none(Status.SEARCHING, destination);
        }
        if (search.isCompletedExceptionally()) {
            return Route.none(Status.DEFERRED, destination);
        }
        Optional<BlockPos> found = search.getNow(Optional.empty());
        return found.isPresent()
                ? new Route(Status.FOUND, found, Leg.STRONGHOLD, destination, destination)
                : Route.none(Status.NO_KNOWN_ROUTE, destination);
    }

    /**
     * The nearest lit nether portal to {@code from}.
     *
     * <p>Read from {@link PoiManager}, which the game already maintains for every portal block as it
     * is lit, so this costs an index lookup rather than a block scan — which is why, unlike the
     * structure and biome searches, it needs no {@link LocateCache} and can follow the player as they
     * move. {@code Occupancy.ANY} because a portal is never "occupied" the way a job site is.
     */
    private static Optional<BlockPos> nearestNetherPortal(ServerLevel level, BlockPos from) {
        try {
            return level.getPoiManager().findClosest(
                    holder -> holder.is(ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE,
                            PoiTypes.NETHER_PORTAL.location())),
                    from, PORTAL_SEARCH_RADIUS, PoiManager.Occupancy.ANY);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }
}
