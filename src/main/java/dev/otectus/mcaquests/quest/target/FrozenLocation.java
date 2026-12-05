package dev.otectus.mcaquests.quest.target;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * A destination decided once and then kept, whatever the world does afterwards (spec §5.4, §16.2).
 *
 * <p>Most {@link LocationAnchor} types resolve live on every poll, and for them that is right: a
 * village center does not move, and "the giver's bed" should follow the giver if they are rehoused.
 * The anchors added in 1.4.1 are different. "The nearest dock" and "the next village along" are
 * <em>choices</em>, and a choice that is re-made every second is not a destination — the map marker
 * would jump the moment a closer dock was built, and two objectives in the same quest could
 * legitimately disagree about which dock they meant.
 *
 * <p>So a frozen anchor is resolved once, written here, and read back thereafter. If the building is
 * later demolished the position remains a perfectly good place to walk to, build at, or defend;
 * objectives that need the building to still be <em>registered</em> read that live and separately.
 *
 * <p>{@link #SCHEMA} is written so a later release can add fields and ignore what it does not know,
 * rather than having to guess whether an absent key means "old save" or "not applicable".
 *
 * <p>Since 1.8.1 the village anchors ({@code home_village}, {@code nearest_village}) are bound here at
 * acceptance too, and two optional fields say how much a binding can be trusted: who placed it
 * ({@link Provenance}) and whether its position is only a locator's estimate. Both are additive keys
 * under the same {@link #SCHEMA}, so a save from 1.8.0 reads exactly as it did and a 1.8.0 build reading
 * a 1.8.1 save ignores them.
 *
 * @param pos         the destination itself
 * @param dimension   the level it was resolved in; a frozen position in another dimension is not a
 *                    destination the player can walk to and must not be treated as one
 * @param villageId   the MCA village that owned it, when it had one — this is what lets arrival use the
 *                    village border rather than a radius
 * @param buildingId  the registered building's id, for reading its live state back
 * @param family      the normalised building family that was chosen, for the card
 * @param tier        the building's tier when it was chosen
 * @param provenance  who placed it (1.8.1); empty on a binding written before 1.8.1
 * @param approximate true when {@code pos} is a structure locator's estimate, not a surveyed centre (1.8.1)
 */
public record FrozenLocation(BlockPos pos, ResourceLocation dimension, OptionalInt villageId,
                             OptionalInt buildingId, Optional<String> family, OptionalInt tier,
                             Optional<Provenance> provenance, boolean approximate) {

    /** Bumped only for a change that existing saves cannot be read under. */
    public static final int SCHEMA = 1;

    /** Who decided where a binding is (1.8.1). The name is what is saved, so constants are never renamed. */
    public enum Provenance {
        /** An MCA village's own centre. */
        MCA_VILLAGE,
        /** The vanilla structure locator's position for a {@code #minecraft:village} start: a chunk corner at Y 0. */
        VANILLA_VILLAGE,
        /** A registered MCA/Townstead building's centre. */
        BUILDING,
        /** A live entity's position, bed or workstation, read at the moment it was asked. */
        ENTITY,
        /** Coordinates written in the quest itself. */
        POSITION;

        @Nullable
        static Provenance byName(String name) {
            for (Provenance value : values()) {
                if (value.name().equals(name)) {
                    return value;
                }
            }
            return null;
        }
    }

    /** The 1.4.1 shape: no provenance recorded, an exact position. */
    public FrozenLocation(BlockPos pos, ResourceLocation dimension, OptionalInt villageId,
                          OptionalInt buildingId, Optional<String> family, OptionalInt tier) {
        this(pos, dimension, villageId, buildingId, family, tier, Optional.empty(), false);
    }

    private static final String K_SCHEMA = "schema";
    private static final String K_POS = "pos";
    private static final String K_DIMENSION = "dim";
    private static final String K_VILLAGE = "village";
    private static final String K_BUILDING = "building";
    private static final String K_FAMILY = "family";
    private static final String K_TIER = "tier";
    private static final String K_PROVENANCE = "provenance";
    private static final String K_APPROXIMATE = "approximate";

    public static FrozenLocation of(BlockPos pos, ResourceLocation dimension) {
        return new FrozenLocation(pos, dimension, OptionalInt.empty(), OptionalInt.empty(),
                Optional.empty(), OptionalInt.empty());
    }

    public static FrozenLocation building(BlockPos pos, ResourceLocation dimension, int villageId,
                                          int buildingId, String family, int tier) {
        return new FrozenLocation(pos, dimension, OptionalInt.of(villageId), OptionalInt.of(buildingId),
                Optional.of(family), OptionalInt.of(tier), Optional.of(Provenance.BUILDING), false);
    }

    public static FrozenLocation village(BlockPos pos, ResourceLocation dimension, int villageId) {
        return new FrozenLocation(pos, dimension, OptionalInt.of(villageId), OptionalInt.empty(),
                Optional.empty(), OptionalInt.empty(), Optional.of(Provenance.MCA_VILLAGE), false);
    }

    /** A village the vanilla structure locator found: its start chunk's corner, an estimate (1.8.1). */
    public static FrozenLocation vanillaVillage(BlockPos pos, ResourceLocation dimension) {
        return new FrozenLocation(pos, dimension, OptionalInt.empty(), OptionalInt.empty(),
                Optional.empty(), OptionalInt.empty(), Optional.of(Provenance.VANILLA_VILLAGE), true);
    }

    /** A position read live from an entity or written in the quest, labelled with where it came from. */
    public static FrozenLocation live(BlockPos pos, ResourceLocation dimension, OptionalInt villageId,
                                      Provenance provenance) {
        return new FrozenLocation(pos, dimension, villageId, OptionalInt.empty(), Optional.empty(),
                OptionalInt.empty(), Optional.of(provenance), false);
    }

    /**
     * The provenance to report, inferring it for a binding written before 1.8.1: a building id means a
     * building, a village id an MCA village, and a village anchor without one could only have been the
     * vanilla fallback, which 1.7.x stored under its own key and never with an id.
     */
    public Provenance effectiveProvenance(LocationAnchor.Type type) {
        if (provenance.isPresent()) {
            return provenance.get();
        }
        if (buildingId.isPresent()) {
            return Provenance.BUILDING;
        }
        if (villageId.isPresent()) {
            return Provenance.MCA_VILLAGE;
        }
        return switch (type) {
            case HOME_VILLAGE, NEAREST_VILLAGE, NEAREST_OTHER_VILLAGE -> Provenance.VANILLA_VILLAGE;
            case COORDS -> Provenance.POSITION;
            case TOWNSTEAD_BUILDING -> Provenance.BUILDING;
            case GIVER_POS, VILLAGER, WORKSTATION, BED -> Provenance.ENTITY;
        };
    }

    /**
     * The same place, now known to belong to an MCA village (1.8.1). Only metadata changes: the position
     * and the world are kept, so a binding can be enriched but never moved by this.
     */
    public FrozenLocation withVillage(int id) {
        return new FrozenLocation(pos, dimension, OptionalInt.of(id), buildingId, family, tier, provenance, approximate);
    }

    /** Whether {@code other} names exactly the same place in the same world. */
    public boolean samePlace(FrozenLocation other) {
        return other != null && pos.equals(other.pos) && dimension.equals(other.dimension);
    }

    /** The live-resolution shape the location objectives already speak. */
    public LocationAnchor.Resolved resolved() {
        return new LocationAnchor.Resolved(pos, villageId);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt(K_SCHEMA, SCHEMA);
        tag.putLong(K_POS, pos.asLong());
        tag.putString(K_DIMENSION, dimension.toString());
        villageId.ifPresent(id -> tag.putInt(K_VILLAGE, id));
        buildingId.ifPresent(id -> tag.putInt(K_BUILDING, id));
        family.ifPresent(f -> tag.putString(K_FAMILY, f));
        tier.ifPresent(t -> tag.putInt(K_TIER, t));
        provenance.ifPresent(p -> tag.putString(K_PROVENANCE, p.name()));
        if (approximate) {
            tag.putBoolean(K_APPROXIMATE, true);
        }
        return tag;
    }

    /** Reads one back, or empty when the tag is absent, from a future schema, or malformed. */
    @Nullable
    public static FrozenLocation load(@Nullable CompoundTag tag) {
        if (tag == null || !tag.contains(K_SCHEMA, Tag.TAG_INT) || tag.getInt(K_SCHEMA) > SCHEMA) {
            return null;
        }
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(K_DIMENSION));
        if (dimension == null) {
            return null;
        }
        return new FrozenLocation(
                BlockPos.of(tag.getLong(K_POS)),
                dimension,
                tag.contains(K_VILLAGE, Tag.TAG_INT) ? OptionalInt.of(tag.getInt(K_VILLAGE)) : OptionalInt.empty(),
                tag.contains(K_BUILDING, Tag.TAG_INT) ? OptionalInt.of(tag.getInt(K_BUILDING)) : OptionalInt.empty(),
                tag.contains(K_FAMILY, Tag.TAG_STRING) ? Optional.of(tag.getString(K_FAMILY)) : Optional.empty(),
                tag.contains(K_TIER, Tag.TAG_INT) ? OptionalInt.of(tag.getInt(K_TIER)) : OptionalInt.empty(),
                // An unknown name is a newer build's provenance: read as "not recorded", never refused.
                tag.contains(K_PROVENANCE, Tag.TAG_STRING)
                        ? Optional.ofNullable(Provenance.byName(tag.getString(K_PROVENANCE))) : Optional.empty(),
                tag.getBoolean(K_APPROXIMATE));
    }
}
