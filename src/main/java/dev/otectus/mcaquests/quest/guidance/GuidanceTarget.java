package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.network.NetComponents;
import dev.otectus.mcaquests.quest.DisplayNames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.OptionalInt;

/**
 * One place the player is being sent, right now — the single thing the HUD names and the world
 * marker stands on.
 *
 * <p>The mod could already answer "who" ({@code VillagerTargeted}) and "where, roughly"
 * ({@code LocationAnchor}), but neither answer ever reached the client as a position it could draw:
 * the only navigation aid was a line of text, and {@code QuestLogEntry.TargetHint} deliberately
 * dropped the dimension because "an arrow across dimensions would be a lie". This record keeps the
 * dimension precisely so that case can be told the truth instead — a target in the Nether produces a
 * {@link GuidanceKind#PORTAL} pointing at the way in, not an arrow to a place you cannot walk to.
 *
 * @param entityId    the target's network id when it is a loaded entity, so the client can follow it
 *                    between the server's once-a-second recomputes; empty for a fixed position
 * @param pos         where to draw: the entity's position when {@code entityId} is present, and the
 *                    whole answer when it is not. Meaningless, and {@link BlockPos#ZERO}, for a
 *                    {@link GuidanceKind#INSTRUCTION} target, which is text and no geometry
 * @param dimension   the dimension {@code pos} is in. The marker draws nothing when it differs from
 *                    the one the player is standing in — a beam there would point through bedrock —
 *                    but the tracker still names the dimension and the coordinates, because a
 *                    coordinate in another world is worth writing down
 * @param arriveRadius how close counts as arrived, so the marker can fade out instead of hanging in
 *                    the player's face once they are standing on it
 * @param approximate true when the position is a search result rather than a live reading, so the
 *                    client can say "about" and not promise precision
 * @param lastKnown   true when the position is where somebody was last known to live rather than
 *                    where they are. Distinct from {@link #approximate}: "about 400 blocks" is a
 *                    claim about precision, "last seen 400 blocks away" is a claim about age, and
 *                    the tracker has said both since before guidance existed. It arrived here when
 *                    {@code QuestLogEntry.TargetHint} — which carried a {@code lastKnown} flag, a
 *                    position and no dimension at all — was folded into this record
 * @param entityHeight the target's bounding-box height in blocks when it is an entity, zero otherwise.
 *                    Only the marker reads it, and only when {@code entityId} names an entity the
 *                    client cannot see: without it the fallback has no way to put the glyph on a body
 *                    rather than at its feet. Clamped on decode, since it arrives over a network
 * @param horizontal  true when the destination is an <em>area</em> measured on X and Z only — a village
 *                    anchor's build or defence area (1.8.1). Its Y is a display height and nothing
 *                    more: the client writes the coordinates without it and stands the marker on the
 *                    terrain it has loaded, so a locator's synthetic Y 0 is never shown as a place to
 *                    dig toward
 */
public record GuidanceTarget(GuidanceKind kind, OptionalInt entityId, BlockPos pos,
                             ResourceKey<Level> dimension, Component label,
                             int arriveRadius, boolean approximate, boolean lastKnown,
                             float entityHeight, boolean horizontal) {

    /** The 1.7.x shape, for code that builds a target by hand: a point, measured in three dimensions. */
    public GuidanceTarget(GuidanceKind kind, OptionalInt entityId, BlockPos pos,
                          ResourceKey<Level> dimension, Component label,
                          int arriveRadius, boolean approximate, boolean lastKnown,
                          float entityHeight) {
        this(kind, entityId, pos, dimension, label, arriveRadius, approximate, lastKnown, entityHeight, false);
    }

    /** How close a person counts as found. Deliberately small: you have to actually reach them. */
    public static final int ENTITY_ARRIVE_RADIUS = 3;

    /** The tallest height the wire will carry. Above this the value is corrupt, not a big entity. */
    public static final float MAX_ENTITY_HEIGHT = 64.0F;

    /** A loaded entity, followed live by the client. */
    public static GuidanceTarget ofEntity(Entity entity, GuidanceKind kind, Component label) {
        return new GuidanceTarget(kind, OptionalInt.of(entity.getId()), entity.blockPosition(),
                entity.level().dimension(), label, ENTITY_ARRIVE_RADIUS, false, false,
                entity.getBbHeight());
    }

    /** A fixed position in {@code level}. */
    public static GuidanceTarget ofPos(BlockPos pos, ServerLevel level, GuidanceKind kind,
                                       Component label, int arriveRadius, boolean approximate) {
        return new GuidanceTarget(kind, OptionalInt.empty(), pos, level.dimension(), label,
                Math.max(1, arriveRadius), approximate, false, 0.0F);
    }

    /** A fixed position in a dimension the player may not currently be in. */
    public static GuidanceTarget ofPos(BlockPos pos, ResourceKey<Level> dimension, GuidanceKind kind,
                                       Component label, int arriveRadius, boolean approximate) {
        return new GuidanceTarget(kind, OptionalInt.empty(), pos, dimension, label,
                Math.max(1, arriveRadius), approximate, false, 0.0F);
    }

    /**
     * A plain instruction: a line of text, no position, and nothing for any surface to draw.
     *
     * <p>The sibling of {@link #otherDimension(ResourceLocation)} for the other reason geometry can be
     * missing — not "the place is unreachable" but "the mod does not know where the place is". Telling
     * a player to sleep in a bed is worth saying even when nobody can point at one; pointing at a bed
     * that has been mined out, or at a chunk nobody has loaded, is not.
     *
     * @param dimension the dimension the instruction is given in, which for a text-only target is only
     *                  ever the player's own, since there is no position to be in the wrong world
     */
    public static GuidanceTarget instruction(ResourceKey<Level> dimension, Component label) {
        return new GuidanceTarget(GuidanceKind.INSTRUCTION, OptionalInt.empty(), BlockPos.ZERO,
                dimension, label, 1, false, false, 0.0F);
    }

    /**
     * A destination in another dimension with no way into it from here: text, and no geometry.
     *
     * <p>The alternative was worse in both directions. Searching the dimension the player is standing
     * in for a Nether block hands them a wrong-world substitute they will walk to; pointing at the
     * destination's own coordinates would be an arrow through bedrock, which this record's contract
     * forbids. So the answer is a sentence and nothing else: {@link GuidanceKind#INSTRUCTION}, a
     * position of {@link BlockPos#ZERO} that no surface may read, and the dimension named in the
     * label so the player knows which portal to go and find.
     */
    public static GuidanceTarget otherDimension(ResourceLocation dimension) {
        return new GuidanceTarget(GuidanceKind.INSTRUCTION, OptionalInt.empty(), BlockPos.ZERO,
                ResourceKey.create(Registries.DIMENSION, dimension),
                Component.translatable(instructionKey(dimension), DisplayNames.name(dimension)),
                1, false, false, 0.0F);
    }

    /**
     * The wording for one dimension: the vanilla two get a sentence that names the way in.
     *
     * <p>"Find or build a portal there" is true of the Nether and false of the End, where the portal
     * is found in a stronghold and cannot be built; and a modded dimension gets the general form
     * because the mod has no idea how its author intends the player to arrive.
     */
    private static String instructionKey(ResourceLocation dimension) {
        if (Level.NETHER.location().equals(dimension)) {
            return "mcaquests.guidance.dimension.no_route.nether";
        }
        if (Level.END.location().equals(dimension)) {
            return "mcaquests.guidance.dimension.no_route.the_end";
        }
        return "mcaquests.guidance.dimension.no_route";
    }

    /** The same target relabelled — used when a caller knows a better name than the objective did. */
    public GuidanceTarget withLabel(Component newLabel) {
        return new GuidanceTarget(kind, entityId, pos, dimension, newLabel, arriveRadius, approximate,
                lastKnown, entityHeight, horizontal);
    }

    /**
     * The same target as a horizontal area (1.8.1): {@code displayPos} is where to stand the marker, and
     * its Y is only a display height. See {@link #horizontal()}.
     */
    public GuidanceTarget asHorizontal(BlockPos displayPos) {
        return new GuidanceTarget(kind, entityId, displayPos, dimension, label, arriveRadius, approximate,
                lastKnown, entityHeight, true);
    }

    /**
     * The same target, marked as somebody's last known whereabouts rather than a live reading.
     *
     * <p>A separate factory rather than a parameter on {@link #ofPos}, so the eighteen call sites
     * that mean "here, now" keep reading as they did and only the one that means "here, last I heard"
     * has to say so.
     */
    public GuidanceTarget asLastKnown() {
        return new GuidanceTarget(kind, entityId, pos, dimension, label, arriveRadius, approximate,
                true, entityHeight, horizontal);
    }

    public static void encode(RegistryFriendlyByteBuf buf, GuidanceTarget target) {
        buf.writeVarInt(target.kind.ordinal());
        buf.writeVarInt(target.entityId.orElse(-1));
        buf.writeBlockPos(target.pos); // one long: VarInt is unsigned-biased, so negatives cost 5B
        buf.writeResourceLocation(target.dimension.location());
        NetComponents.write(buf, target.label);
        buf.writeVarInt(target.arriveRadius);
        buf.writeBoolean(target.approximate);
        buf.writeBoolean(target.lastKnown);
        buf.writeFloat(target.entityHeight);
        buf.writeBoolean(target.horizontal);
    }

    public static GuidanceTarget decode(RegistryFriendlyByteBuf buf) {
        GuidanceKind kind = GuidanceKind.byOrdinal(buf.readVarInt());
        int id = buf.readVarInt();
        return new GuidanceTarget(kind,
                id < 0 ? OptionalInt.empty() : OptionalInt.of(id),
                buf.readBlockPos(),
                ResourceKey.create(Registries.DIMENSION, buf.readResourceLocation()),
                NetComponents.read(buf),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                // Clamped rather than trusted: a NaN or a negative would propagate straight into the
                // marker's anchor arithmetic, and the glyph would land somewhere unrepresentable.
                clampHeight(buf.readFloat()),
                buf.readBoolean());
    }

    /** A transmitted height reduced to something the marker can safely multiply. */
    private static float clampHeight(float height) {
        if (!Float.isFinite(height) || height <= 0.0F) {
            return 0.0F;
        }
        return Math.min(height, MAX_ENTITY_HEIGHT);
    }
}
