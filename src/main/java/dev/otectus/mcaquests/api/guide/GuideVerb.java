package dev.otectus.mcaquests.api.guide;

/**
 * What the player does next for an objective, as one verb (1.9.0).
 *
 * <p>The tracker, the world marker and the journal lead with it, so "84 blocks, ahead-right" says what
 * is waiting there: somebody to talk to, goods to hand over, a place to build.
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum GuideVerb {

    /** A task with no better verb: an add-on objective known only by its description. */
    DO,
    /** Hold a conversation with somebody. */
    TALK,
    /** Hand goods to a recipient. */
    DELIVER,
    /** Show goods that are kept. */
    SHOW,
    /** Obtain goods by any means the objective permits. */
    GATHER,
    /** Craft goods; owning them is not crafting them. */
    CRAFT,
    /** Catch something with a fishing rod. */
    FISH,
    /** Use an item. */
    USE,
    /** Use a block. */
    INTERACT,
    /** Break blocks. */
    BREAK,
    /** Place blocks anywhere. */
    PLACE,
    /** Place blocks inside a work area. */
    BUILD,
    /** Complete trades with a villager. */
    TRADE,
    /** Travel to another dimension or toward a distant place. */
    TRAVEL,
    /** Step inside a structure or a biome. */
    ENTER,
    /** Arrive at a place. */
    REACH,
    /** Defeat threats inside a defended area. */
    DEFEND,
    /** Keep somebody alive for a time. */
    PROTECT,
    /** Walk somebody to a destination. */
    ESCORT,
    /** Defeat creatures. */
    DEFEAT,
    /** Tend somebody with a remedy. */
    TEND,
    /** Cure an infected villager. */
    CURE,
    /** Search for and find somebody. */
    FIND,
    /** Breed animals. */
    BREED,
    /** Tame an animal. */
    TAME,
    /** Sleep. */
    REST,
    /** Nothing to do but wait: a condition is being observed. */
    WAIT,
    /** Bring about a condition in a village or a resident, by whatever means work. */
    HELP,
    /** Give goods to a shared village project. */
    DONATE,
    /** Go back and hand the finished quest in. */
    RETURN,
    /** Look around an area whose target is not precisely known. */
    SEARCH,
    /** Examine a person or a feature. */
    INSPECT,
    /** Nothing can be done until the quest resumes. */
    PAUSED;

    private static final GuideVerb[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static GuideVerb byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }

    /** The translation key of this value's player-facing label. */
    public String key() {
        return "mcaquests.guide.verb." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** This value's player-facing label. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(key());
    }
}
