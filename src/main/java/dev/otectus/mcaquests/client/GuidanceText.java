package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.client.marker.MarkerGeometry;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Turns one destination into one line of text: what it is, how far, which way, and where.
 *
 * <p>Three surfaces draw that line — the HUD tracker, the quest log's destination row, and the world
 * marker's floating label — and before this they each built it themselves. The mod has already been
 * bitten twice by that shape: the scrollbar was a byte-identical private copy in three screens, and
 * the objective counter is <em>still</em> formatted two different ways in three files
 * ({@code "  3/24"} on the HUD, {@code "  (3/24)"} in the two menus). This is the third such string
 * and it is not going to be the third such copy.
 *
 * <h2>Coordinates</h2>
 *
 * <p>The mod could say "84 blocks ahead-right" and never "1024, 68, -330". The server had the number
 * the whole time — it is what the marker is drawn at — and dropped it at the client boundary, so a
 * player who wanted to write the place down, type it into a minimap, or send it to somebody else
 * could not. {@code showQuestTargetCoordinates} appends it.
 *
 * <p>A destination in another dimension now carries its coordinates too. The old line said only
 * "Nether Fortress — in the Nether", on the sound argument that a bearing across dimensions would be
 * a lie; but a <em>coordinate</em> across dimensions is not a lie, it is exactly what the player
 * needs written down before they go looking for a portal.
 */
public final class GuidanceText {

    private GuidanceText() {
    }

    /**
     * "Anna's home — 84 blocks ahead-right (1024, 68, -330)", or the cross-dimension form.
     *
     * @param player whose position and facing the distance and bearing are measured from
     */
    public static Component line(GuidanceTarget target, Player player, Level level) {
        return line(target, player, level, showCoordinates());
    }

    /** As {@link #line(GuidanceTarget, Player, Level)}, with the coordinate group forced on or off. */
    public static Component line(GuidanceTarget target, Player player, Level level,
                                 boolean withCoordinates) {
        // An instruction carries no position at all, so there is nothing to measure, name or append:
        // the label is the whole line, and the coordinates would be a zero nobody wrote down.
        if (target.kind() == GuidanceKind.INSTRUCTION) {
            return target.label();
        }
        Component coordinates = coordinates(target);
        if (level == null || !level.dimension().equals(target.dimension())) {
            return withCoordinates
                    ? Component.translatable("mcaquests.hud.other_dimension_coords", target.label(),
                            DisplayNames.name(target.dimension().location()), coordinates)
                    : Component.translatable("mcaquests.hud.other_dimension", target.label(),
                            DisplayNames.name(target.dimension().location()));
        }
        double dx = (target.pos().getX() + 0.5D) - player.getX();
        double dz = (target.pos().getZ() + 0.5D) - player.getZ();
        double flat = MarkerGeometry.horizontalDistance(dx, dz);
        long blocks = Math.round(flat);
        Component line;
        if (flat <= target.arriveRadius() + 1.0D) {
            // Arrived, as far as walking goes. "0 blocks ahead" told the player nothing; this says they
            // are at the place, and the action line above it says what to do there.
            line = withCoordinates
                    ? Component.translatable("mcaquests.hud.target_here_coords", target.label(), coordinates)
                    : Component.translatable("mcaquests.hud.target_here", target.label());
        } else {
            Component bearing = Component.translatable(HudDirection.key(dx, dz, player.getYRot()));
            line = withCoordinates
                    ? Component.translatable(coordinatesKey(target), target.label(), blocks, bearing,
                            coordinates)
                    : Component.translatable(key(target), target.label(), blocks, bearing);
        }
        java.util.Optional<Component> height = vertical(target, player, flat);
        return height.isPresent()
                ? Component.translatable("mcaquests.hud.with_height", line, height.get())
                : line;
    }

    /** How far above or below counts as worth saying. Less than this is the same floor. */
    static final int VERTICAL_THRESHOLD = 4;
    /** How close, on the flat, the player must be before height is the thing that matters. */
    static final double VERTICAL_RANGE = 48.0D;

    /**
     * "about 18 blocks below you", when the target's height is a real reading and the player is close
     * enough on the flat for height to be what is keeping them from it (1.9.0).
     *
     * <p>Said only for a height that means something: a loaded person, a bed, a workstation, an
     * authored point. A search result's Y, a last-known position's and a horizontal area's are display
     * heights and nothing more, and reading "below you" off one of those sends the player digging
     * toward a number a locator made up.
     */
    public static java.util.Optional<Component> vertical(GuidanceTarget target, Player player, double flatDistance) {
        if (!showVertical() || !reliableHeight(target) || flatDistance > VERTICAL_RANGE) {
            return java.util.Optional.empty();
        }
        int dy = target.pos().getY() - player.blockPosition().getY();
        if (Math.abs(dy) < VERTICAL_THRESHOLD) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(Component.translatable(dy > 0 ? "mcaquests.hud.height.above"
                : "mcaquests.hud.height.below", Math.abs(dy)));
    }

    /** Whether a target's Y is a reading of where the thing is, rather than a display height. */
    public static boolean reliableHeight(GuidanceTarget target) {
        if (target.kind() == GuidanceKind.INSTRUCTION || target.horizontal() || target.approximate()
                || target.lastKnown()) {
            return false;
        }
        return target.entityId().isPresent() || target.kind() == GuidanceKind.HOME
                || target.kind() == GuidanceKind.WORKSTATION || target.kind() == GuidanceKind.LOCATION
                || target.kind() == GuidanceKind.PORTAL;
    }

    /**
     * A destination line with what the place is to the task said first, when that changes how the
     * player should read it: a suggestion, the next leg of a longer way, an area to search.
     */
    public static Component withRole(dev.otectus.mcaquests.api.guide.TargetRole role, Component line) {
        return switch (role) {
            case SUGGESTED_SOURCE -> Component.translatable("mcaquests.hud.role.suggested_source", line);
            case TRAVEL_LEG -> Component.translatable("mcaquests.hud.role.travel_leg", line);
            case SEARCH_REGION -> Component.translatable("mcaquests.hud.role.search_region", line);
            case APPROACH -> Component.translatable("mcaquests.hud.role.approach", line);
            case SUCCESS_REGION -> Component.translatable("mcaquests.hud.role.success_region", line);
            default -> line;
        };
    }

    /**
     * Which of the three phrasings this target wants.
     *
     * <p>{@code lastKnown} beats {@code approximate} because it is the stronger caveat: "about 400
     * blocks" promises the place is right and the distance rounded, while "last seen 400 blocks away"
     * warns that the person may have moved. Saying both would be a sentence nobody wrote a key for.
     */
    static String key(GuidanceTarget target) {
        if (target.lastKnown()) {
            return "mcaquests.hud.target_last_known";
        }
        return target.approximate() ? "mcaquests.hud.target_approx" : "mcaquests.hud.target";
    }

    static String coordinatesKey(GuidanceTarget target) {
        if (target.lastKnown()) {
            return "mcaquests.hud.target_last_known_coords";
        }
        return target.approximate()
                ? "mcaquests.hud.target_approx_coords"
                : "mcaquests.hud.target_coords";
    }

    /** "1024, 68, -330", localisable because not every language separates numbers with a comma. */
    public static Component coordinates(BlockPos pos) {
        return Component.translatable("mcaquests.hud.coords", pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * A target's coordinates: all three for a point, X and Z alone for a horizontal area (1.8.1) — a
     * village's build area counts at any height, and its sent Y may be a locator's Y 0, which written
     * down reads as a place to dig toward.
     */
    public static Component coordinates(GuidanceTarget target) {
        BlockPos pos = target.pos();
        return target.horizontal()
                ? Component.translatable("mcaquests.hud.coords_xz", pos.getX(), pos.getZ())
                : coordinates(pos);
    }

    /** What the quest log copies for a target: {@code "x ~ z"} for a horizontal area, so {@code /tp} keeps the player's own height. */
    public static String plain(GuidanceTarget target) {
        BlockPos pos = target.pos();
        return target.horizontal() ? pos.getX() + " ~ " + pos.getZ() : plain(pos);
    }

    /**
     * "1024 68 -330" — what the quest log copies to the clipboard.
     *
     * <p>Space-separated and unlocalised on purpose: this is not read, it is pasted, and every place
     * a player would paste it — {@code /tp}, a minimap's coordinate box, a chat message to a friend —
     * expects the vanilla spacing.
     */
    public static String plain(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /**
     * What a quest that is ready to hand in says when there is no destination to draw.
     *
     * <p>A green row with nothing under it reads as "this quest wants nothing more from you". The
     * server sends no guidance for a completed {@code original_giver} quest whose giver is in no
     * loaded chunk — it has no position to send, because none is recorded — so the honest line is
     * that the giver is not nearby, rather than silence.
     */
    public static Component awaitingGiver(Component giverName) {
        return Component.translatable("mcaquests.guidance.giver.unloaded", giverName);
    }

    /** The world marker's floating label: the name and the distance, with no bearing to read. */
    public static Component markerLabel(GuidanceTarget target, double distance) {
        // The same three certainties the tracker's line states, in the same order of precedence
        // (1.9.0). The marker used to know "about" and not "last seen", so a villager's last known
        // home floated over the world labelled as though they were standing on it.
        return Component.translatable(
                target.lastKnown() ? "mcaquests.marker.label_last_known"
                        : target.approximate() ? "mcaquests.marker.label_approx" : "mcaquests.marker.label",
                target.label(), (long) Math.round(distance));
    }

    /** The marker's label with the action said first: "Talk: Mira — 12 blocks". */
    public static Component markerLabel(dev.otectus.mcaquests.api.guide.GuideVerb verb, GuidanceTarget target,
                                        double distance) {
        Component base = markerLabel(target, distance);
        if (verb == null || verb == dev.otectus.mcaquests.api.guide.GuideVerb.DO || !showVerbs()) {
            return base;
        }
        return Component.translatable("mcaquests.marker.label_verb", verb.label(), base);
    }

    private static boolean showVertical() {
        try {
            return McaQuestsConfig.CLIENT.showVerticalDirections.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean showVerbs() {
        try {
            return McaQuestsConfig.CLIENT.questMarkerVerbLabels.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean showCoordinates() {
        try {
            return McaQuestsConfig.CLIENT.showQuestTargetCoordinates.get();
        } catch (RuntimeException e) {
            return true; // no config attached (a unit test); the shipped default
        }
    }
}
