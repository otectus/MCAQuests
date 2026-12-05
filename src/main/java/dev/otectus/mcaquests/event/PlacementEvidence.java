package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.project.ProjectManager;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The one path a player's block placement takes to become quest or project credit (1.8.1).
 *
 * <p>Three things were wrong with reading Forge's placement event directly, as both the personal and the
 * project handlers did:
 * <ol>
 *   <li><b>Only one block of a multi-placement was seen.</b> {@code EntityMultiPlaceEvent}'s inherited
 *       position and state describe its first snapshot; every other block placed by the same action was
 *       invisible. Here every snapshot is read and grouped into <em>logical objects</em>: a bed's head and
 *       a door's or tall flower's upper half collapse onto the canonical lower/foot position, so four beds
 *       are four beds and not eight halves, while independent blocks placed together each count.</li>
 *   <li><b>A later veto could not be seen.</b> The handlers ran at {@code LOWEST}, but another listener
 *       at the same priority can still cancel after them, and NeoForge then restores every snapshot. Credit
 *       is therefore deferred to the end of the server tick and committed only for a position that still
 *       holds what was placed: a cancelled, claim-protected or rolled-back placement counts zero and
 *       leaves nothing in any contribution memory.</li>
 *   <li><b>Projects ignored cancellation altogether.</b> They now receive the same verified evidence.</li>
 * </ol>
 *
 * <p>The evidence is immutable and carries the player, the world, the logical objects and the quest
 * copies the player held at the moment of the action, so a quest accepted later in the same tick can
 * never be credited with it, and an evidence whose player has left is dropped rather than applied to a
 * stranger. Automation is never anyone's work: a {@link FakePlayer} earns nothing, and no placement is
 * ever attributed to a nearby real player. Each player's evidence for a tick is committed together and
 * settled once, so a bulk placement costs one quest-log update, not one per block.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class PlacementEvidence {

    /** One logical object a player placed: its canonical position and the state standing there. */
    public record Placed(BlockPos pos, BlockState state, BlockState replaced) {
    }

    /**
     * One placement action, frozen at the moment it happened. {@code actor} is the player object that
     * acted; the commit prefers the player list's current object for the same UUID (a respawn replaces
     * it), and falls back to this one only while it is still connected and alive.
     */
    record Evidence(UUID player, ServerPlayer actor, ResourceKey<Level> dimension, List<Placed> placed,
                    Set<UUID> instances) {
    }

    /** Per player, in arrival order; bounded so a runaway placer cannot grow it without limit. */
    private static final Map<UUID, List<Evidence>> PENDING = new LinkedHashMap<>();
    static final int MAX_PENDING_PER_PLAYER = 256;
    /** Snapshots one action may contribute; a builder's wand placing a wall is far below this. */
    static final int MAX_OBJECTS_PER_ACTION = 4096;

    private PlacementEvidence() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)
                || player instanceof FakePlayer || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<Placed> objects;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            List<Placed> raw = new ArrayList<>();
            for (BlockSnapshot snapshot : multi.getReplacedBlockSnapshots()) {
                if (raw.size() >= MAX_OBJECTS_PER_ACTION) {
                    break;
                }
                // NeoForge's snapshot state is the state it captured: what the placement replaced.
                raw.add(new Placed(snapshot.getPos().immutable(), level.getBlockState(snapshot.getPos()),
                        snapshot.getState()));
            }
            objects = logicalObjects(raw);
        } else {
            objects = logicalObjects(List.of(new Placed(event.getPos().immutable(), event.getPlacedBlock(),
                    event.getBlockSnapshot().getState())));
        }
        if (objects.isEmpty()) {
            return;
        }
        Set<UUID> instances = new HashSet<>();
        QuestCapabilities.get(player).ifPresent(data -> {
            for (ActiveQuest active : data.active()) {
                instances.add(active.instance());
            }
        });
        List<Evidence> queued = PENDING.computeIfAbsent(player.getUUID(), ignored -> new ArrayList<>());
        if (queued.size() < MAX_PENDING_PER_PLAYER) {
            queued.add(new Evidence(player.getUUID(), player, level.dimension(), List.copyOf(objects),
                    Set.copyOf(instances)));
        }
    }

    /**
     * Groups raw snapshots into logical objects, in order, one per canonical position.
     *
     * <ul>
     *   <li>A bed's head belongs to the foot it faces away from.</li>
     *   <li>The upper half of a door, a tall flower or anything else with a {@code half} of
     *       {@code upper} belongs to the block below it.</li>
     *   <li>A position reported twice counts once; air (nothing was placed there) is not an object.</li>
     * </ul>
     *
     * Pure: the states are the ones read when the event fired.
     */
    static List<Placed> logicalObjects(List<Placed> raw) {
        Map<BlockPos, Placed> byCanonical = new LinkedHashMap<>();
        Map<BlockPos, Placed> byPosition = new LinkedHashMap<>();
        for (Placed placed : raw) {
            byPosition.putIfAbsent(placed.pos(), placed);
        }
        for (Placed placed : byPosition.values()) {
            if (placed.state().isAir()) {
                continue;
            }
            BlockPos canonical = canonical(placed.pos(), placed.state());
            Placed atCanonical = byPosition.get(canonical);
            // The object is recorded at its canonical position with the state standing there when the
            // action reported it; a half whose partner the action did not report stands for itself.
            byCanonical.putIfAbsent(canonical, atCanonical != null && !atCanonical.state().isAir()
                    ? atCanonical : new Placed(canonical, placed.state(), placed.replaced()));
        }
        return new ArrayList<>(byCanonical.values());
    }

    /** Where a multi-block object is counted. See {@link #logicalObjects}. */
    static BlockPos canonical(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD
                && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return pos.relative(facing.getOpposite());
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return pos.below();
        }
        return pos;
    }

    /**
     * Whether a position still holds what the action placed, by the end of the tick. The same state is
     * proof; so is the same block where the action replaced a different one, since a neighbour can
     * reshape a fence or a wall after it lands. Where the action replaced the same block — a slab
     * doubled, a candle added — only the exact state is proof, because a restoration would leave the same
     * block behind.
     */
    static boolean stillPlaced(Placed placed, BlockState now) {
        if (now.equals(placed.state())) {
            return true;
        }
        return now.is(placed.state().getBlock()) && !placed.replaced().is(placed.state().getBlock());
    }

    /**
     * Commits everything queued now rather than at the end of the tick, with the same verification.
     * The end-of-tick commit is the normal path; this is the seam the production-server reliability
     * fixture uses to read a placement's outcome in the same step that made it.
     */
    public static void commitPending(MinecraftServer server) {
        if (PENDING.isEmpty()) {
            return;
        }
        List<List<Evidence>> drained = new ArrayList<>(PENDING.values());
        PENDING.clear();
        for (List<Evidence> evidences : drained) {
            commit(server, evidences);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        List<List<Evidence>> drained = new ArrayList<>(PENDING.values());
        PENDING.clear();
        for (List<Evidence> evidences : drained) {
            commit(server, evidences);
        }
    }

    private static void commit(MinecraftServer server, List<Evidence> evidences) {
        if (server == null || evidences.isEmpty()) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(evidences.get(0).player());
        if (player == null) {
            ServerPlayer actor = evidences.get(0).actor();
            if (actor.hasDisconnected() || actor.isRemoved()) {
                return; // left before the tick ended: their action is not applied to anyone
            }
            player = actor; // a player the list does not track (the reliability fixture's stand-in)
        }
        QuestProgressEvents.PlacementBatch batch = new QuestProgressEvents.PlacementBatch(player);
        List<Placed> projectWork = new ArrayList<>();
        for (Evidence evidence : evidences) {
            ServerLevel level = server.getLevel(evidence.dimension());
            if (level == null) {
                continue;
            }
            for (Placed placed : evidence.placed()) {
                if (!level.isLoaded(placed.pos()) || !stillPlaced(placed, level.getBlockState(placed.pos()))) {
                    continue; // vetoed after we saw it, or already gone: no credit and no memory
                }
                batch.add(level, placed, evidence.instances());
                if (level == player.level()) {
                    projectWork.add(placed);
                }
            }
        }
        batch.commit();
        if (!projectWork.isEmpty()) {
            ProjectManager.onProjectPlacements(player, projectWork);
        }
    }

    /** Forgets everything queued for a player who logs out, so nothing is applied to them later. */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }

    public static void clearSessionState() {
        PENDING.clear();
    }
}
