package dev.otectus.mcaquests.state;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What one player legitimately knows about where their quests' people and portals are (1.9.0).
 *
 * <p>A quest giver in an unloaded chunk used to have no position at all, so a finished quest three
 * villages from home said only that its giver "is not nearby". This is the small record that fixes it:
 * where a person the player's own quests concern was last actually read, and which portals the player
 * has actually walked through. Nothing here is searched for, inferred or looked up on demand; every
 * entry was a live reading at the moment it was written, and is labelled as last-known from then on.
 *
 * <p>Bounded and expiring: at most {@link #MAX_PEOPLE} people and {@link #MAX_PORTALS} portals, oldest
 * dropped first. Part of the player's own saved quest data, so it belongs to one world's save and can
 * never carry a place from one server to another.
 *
 * <p>An entry says where somebody <em>was</em>. It is never evidence that they are alive, dead, or
 * still there.
 */
public final class KnownPlaces {

    /** The version of the saved shape. */
    public static final int VERSION = 1;
    public static final int MAX_PEOPLE = 64;
    public static final int MAX_PORTALS = 16;
    /** A person who has not moved this far is not re-recorded, so a standing villager costs no writes. */
    private static final int MOVE_THRESHOLD_SQ = 8 * 8;
    /** Two portal observations this close in the same dimension are the same portal. */
    private static final int SAME_PORTAL_SQ = 16 * 16;

    /** How a sighting came to be recorded. Saved by name; append only. */
    public enum Source {
        /** Read from the giver when the quest was accepted. */
        ACCEPTED,
        /** Read from the loaded person during a guidance pass. */
        SEEN
    }

    /**
     * Where one person was last read.
     *
     * @param gameTime the level's game time at the reading
     */
    public record Person(UUID id, String name, ResourceLocation dimension, BlockPos pos, long gameTime,
                         Source source) {
    }

    /**
     * A portal the player went through: where they stepped in, and where they came out.
     *
     * <p>Both ends are recorded as observed and never computed from one another. Nether coordinate
     * scaling can suggest where a portal ought to lead; only walking through one shows where it does.
     */
    public record Portal(ResourceLocation fromDimension, BlockPos fromPos, ResourceLocation toDimension,
                         BlockPos toPos, long gameTime) {
    }

    private final Map<UUID, Person> people = new LinkedHashMap<>();
    private final List<Portal> portals = new ArrayList<>();

    /**
     * Records that {@code id} was read at {@code pos}.
     *
     * @return whether anything was written, so a caller can skip marking the save dirty
     */
    public boolean observe(UUID id, String name, ResourceLocation dimension, BlockPos pos, long gameTime,
                           Source source) {
        Person previous = people.get(id);
        if (previous != null && previous.dimension().equals(dimension)
                && previous.pos().distSqr(pos) < MOVE_THRESHOLD_SQ
                && gameTime - previous.gameTime() < 1200L) {
            return false;
        }
        people.remove(id); // re-inserted last, so the map stays ordered oldest reading first
        people.put(id, new Person(id, name == null ? "" : name, dimension, pos.immutable(), gameTime, source));
        Iterator<UUID> oldest = people.keySet().iterator();
        while (people.size() > MAX_PEOPLE && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
        return true;
    }

    /** Where {@code id} was last read, when that is on record. */
    public Optional<Person> person(UUID id) {
        return Optional.ofNullable(people.get(id));
    }

    public void forgetPerson(UUID id) {
        people.remove(id);
    }

    /** Records a portal the player has just come through. */
    public void recordPortal(ResourceLocation fromDimension, BlockPos fromPos, ResourceLocation toDimension,
                             BlockPos toPos, long gameTime) {
        portals.removeIf(known -> known.fromDimension().equals(fromDimension)
                && known.toDimension().equals(toDimension)
                && known.fromPos().distSqr(fromPos) < SAME_PORTAL_SQ);
        portals.add(new Portal(fromDimension, fromPos.immutable(), toDimension, toPos.immutable(), gameTime));
        while (portals.size() > MAX_PORTALS) {
            portals.remove(0);
        }
    }

    /** The known portal out of {@code from} into {@code to} nearest {@code near}. */
    public Optional<Portal> portal(ResourceLocation from, ResourceLocation to, BlockPos near) {
        Portal best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Portal portal : portals) {
            if (!portal.fromDimension().equals(from) || !portal.toDimension().equals(to)) {
                continue;
            }
            double distance = portal.fromPos().distSqr(near);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = portal;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Drops a portal observation that turned out to be stale: the portal is no longer there. */
    public boolean forgetPortal(Portal portal) {
        return portals.remove(portal);
    }

    public List<Portal> portals() {
        return List.copyOf(portals);
    }

    public int peopleCount() {
        return people.size();
    }

    /**
     * Drops readings older than {@code maxAgeTicks}; zero or less keeps everything.
     *
     * @return whether anything was dropped
     */
    public boolean expire(long now, long maxAgeTicks) {
        if (maxAgeTicks <= 0L) {
            return false;
        }
        boolean changed = people.values().removeIf(person -> now - person.gameTime() > maxAgeTicks);
        changed |= portals.removeIf(portal -> now - portal.gameTime() > maxAgeTicks);
        return changed;
    }

    public boolean isEmpty() {
        return people.isEmpty() && portals.isEmpty();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", VERSION);
        ListTag peopleTag = new ListTag();
        for (Person person : people.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", person.id());
            entry.putString("name", person.name());
            entry.putString("dim", person.dimension().toString());
            entry.putLong("pos", person.pos().asLong());
            entry.putLong("time", person.gameTime());
            entry.putString("source", person.source().name());
            peopleTag.add(entry);
        }
        tag.put("people", peopleTag);
        ListTag portalTag = new ListTag();
        for (Portal portal : portals) {
            CompoundTag entry = new CompoundTag();
            entry.putString("from", portal.fromDimension().toString());
            entry.putLong("from_pos", portal.fromPos().asLong());
            entry.putString("to", portal.toDimension().toString());
            entry.putLong("to_pos", portal.toPos().asLong());
            entry.putLong("time", portal.gameTime());
            portalTag.add(entry);
        }
        tag.put("portals", portalTag);
        return tag;
    }

    /**
     * Replaces the contents from {@code tag}. An absent tag is "nothing recorded yet", the state of
     * every save from before 1.9.0; a tag from a newer version is left unread rather than misread.
     */
    public void load(CompoundTag tag) {
        people.clear();
        portals.clear();
        if (tag.getInt("v") > VERSION) {
            return;
        }
        ListTag peopleTag = tag.getList("people", Tag.TAG_COMPOUND);
        for (int i = 0; i < peopleTag.size() && people.size() < MAX_PEOPLE; i++) {
            CompoundTag entry = peopleTag.getCompound(i);
            ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("dim"));
            if (!entry.hasUUID("id") || dimension == null) {
                continue;
            }
            Source source;
            try {
                source = Source.valueOf(entry.getString("source"));
            } catch (IllegalArgumentException unknown) {
                source = Source.SEEN;
            }
            people.put(entry.getUUID("id"), new Person(entry.getUUID("id"), entry.getString("name"),
                    dimension, BlockPos.of(entry.getLong("pos")), entry.getLong("time"), source));
        }
        ListTag portalTag = tag.getList("portals", Tag.TAG_COMPOUND);
        for (int i = 0; i < portalTag.size() && portals.size() < MAX_PORTALS; i++) {
            CompoundTag entry = portalTag.getCompound(i);
            ResourceLocation from = ResourceLocation.tryParse(entry.getString("from"));
            ResourceLocation to = ResourceLocation.tryParse(entry.getString("to"));
            if (from == null || to == null) {
                continue;
            }
            portals.add(new Portal(from, BlockPos.of(entry.getLong("from_pos")), to,
                    BlockPos.of(entry.getLong("to_pos")), entry.getLong("time")));
        }
    }
}
