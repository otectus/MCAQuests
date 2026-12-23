package dev.otectus.mcaquests.compat.mca;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.server.level.ServerLevel;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves Minecraft Comes Alive: Reborn at <em>runtime</em>, by name, so one MCA: Quests jar works
 * across MCA's package-root migrations instead of hard-linking one of them.
 *
 * <h2>Why this exists</h2>
 *
 * <p>MCA repackaged mid-line. Through 7.6.20 it shipped a Forgix-merged jar whose Forge classes live
 * at {@code forge.net.mca.*}; a later 7.7 build dropped the merge and renamed the base package to
 * {@code net.conczin.mca.*}. Because {@code McaCompat} used to {@code import forge.net.mca.*}, the
 * very first MCA reference on a renamed build threw
 * {@code NoClassDefFoundError: forge/net/mca/entity/VillagerEntityMCA} — from an
 * {@code EntityInteract} handler, so a dedicated server died the instant any player right-clicked any
 * entity.
 *
 * <p><b>The root cannot be inferred from the version number</b>: 7.7.0-beta.2 still ships
 * {@code forge.net.mca} while later 7.7 builds do not. So this is a class probe, never a version
 * comparison. Class-relative names are identical across every layout seen, so the whole difference is
 * the one prefix in {@link #CANDIDATE_ROOTS}.
 *
 * <h2>The contract</h2>
 *
 * <p><b>Resolution never throws and never returns null.</b> An unresolved member becomes a
 * <em>constant stub</em>: a {@link MethodHandle} of the identical erased type that returns the type's
 * default ({@code null}/{@code 0}/{@code false}/nothing). That is what makes per-member degradation
 * free — callers need no null checks, and a member MCA removed simply reads as "absent" rather than
 * exploding. Whole-class failures degrade the same way, via {@link Resolution#cls} returning null and
 * every dependent member falling back to a stub.
 *
 * <p>Members are declared in {@link #MANIFEST} as {@link Member} constants, which are the only keys
 * {@link McaHandles} uses — so the manifest is the single source of truth for what this mod needs
 * from MCA, and {@code McaBindingProbeTest} can replay it against any MCA jar in a throwaway
 * {@link ClassLoader} without loading a single MCA class into the test JVM.
 *
 * @see McaHandles for the resolved handles themselves
 */
public final class McaBinding {

    /**
     * Package roots to probe, in order. Each ends with a dot and is stored <em>dotted</em>, never in
     * internal slash form — that is what lets {@code NoMcaStaticLinkTest} byte-scan compiled classes
     * for slash-form MCA references and treat any hit as a regression.
     *
     * <p>Both axes vary independently, so all four combinations are listed. MCA 7.7.1-alpha.1 renamed
     * the base package {@code net.mca} to {@code net.conczin.mca} but <em>kept</em> the Forgix merge,
     * so the live root is {@code forge.net.conczin.mca} — the combination this list originally missed,
     * which left every 7.7.1 user with "none of the known package roots matched".
     */
    private static final String[] CANDIDATE_ROOTS = {
            "forge.net.conczin.mca.", // MCA 7.7.1-alpha.1 and later: Forgix merge, renamed base package
            "forge.net.mca.",         // MCA 7.6.x through 7.7.0-beta.2: Forgix merge, legacy base package
            "net.conczin.mca.",       // un-merged layout, renamed base package
            "net.mca.",               // un-merged layout, legacy base package
    };

    /** The class whose presence identifies a root. Every layout has it at this relative name. */
    private static final String PROBE_CLASS = "entity.VillagerEntityMCA";

    public enum Status {
        /** No MCA on the classloader at all. */
        ABSENT,
        /** MCA is loaded but no candidate root matched — an unknown future layout. */
        UNBINDABLE,
        /** Root found, but at least one required member did not resolve. */
        PARTIAL,
        /** Everything required resolved. */
        BOUND
    }

    // ---------------------------------------------------------------------------------------------
    // Member descriptors
    // ---------------------------------------------------------------------------------------------

    private enum Kind { CLASS, VIRTUAL, STATIC, GETTER }

    /**
     * One thing this mod needs from MCA, named relative to the package root. Identity-compared, so
     * {@link McaHandles} refers to members by constant rather than by a string that could typo.
     */
    public static final class Member {
        private final Kind kind;
        private final String ownerRelative;
        private final String name;
        private final Class<?> returnType;
        private final int arity;
        private final Class<?> firstParamHint;
        private final boolean required;

        private Member(Kind kind, String ownerRelative, String name, Class<?> returnType, int arity,
                       Class<?> firstParamHint, boolean required) {
            this.kind = kind;
            this.ownerRelative = ownerRelative;
            this.name = name;
            this.returnType = returnType;
            this.arity = arity;
            this.firstParamHint = firstParamHint;
            this.required = required;
        }

        /** {@code true} when a miss should fail the build rather than merely degrade a feature. */
        public boolean required() {
            return required;
        }

        @Override
        public String toString() {
            return switch (kind) {
                case CLASS -> ownerRelative;
                case GETTER -> ownerRelative + "." + name;
                default -> ownerRelative + "#" + name + "/" + arity;
            };
        }

        /**
         * The erased handle shape. Every parameter is {@link Object} (including the receiver for a
         * virtual) and {@code asType} does the boxing, so callers pass plain references; only the
         * return type is kept faithful, so a primitive stub can be a real {@code 0}/{@code false}.
         */
        private MethodType erasedType() {
            int params = switch (kind) {
                case VIRTUAL, GETTER -> arity + 1; // receiver first
                case STATIC -> arity;
                case CLASS -> 0;
            };
            return MethodType.methodType(returnType, Collections.nCopies(params, Object.class));
        }
    }

    private static Member cls(String ownerRelative) {
        return new Member(Kind.CLASS, ownerRelative, "<class>", void.class, 0, null, true);
    }

    private static Member virtual(String ownerRelative, String name, Class<?> ret, int arity) {
        return new Member(Kind.VIRTUAL, ownerRelative, name, ret, arity, null, true);
    }

    private static Member virtual(String ownerRelative, String name, Class<?> ret, int arity, Class<?> hint) {
        return new Member(Kind.VIRTUAL, ownerRelative, name, ret, arity, hint, true);
    }

    /** As {@link #virtual}, but a miss is recorded and tolerated instead of failing the probe test. */
    private static Member optionalVirtual(String ownerRelative, String name, Class<?> ret, int arity) {
        return new Member(Kind.VIRTUAL, ownerRelative, name, ret, arity, null, false);
    }

    private static Member statik(String ownerRelative, String name, Class<?> ret, int arity) {
        return new Member(Kind.STATIC, ownerRelative, name, ret, arity, null, true);
    }

    /** As {@link #statik}, but a miss is recorded and tolerated instead of failing the probe test. */
    private static Member optionalStatik(String ownerRelative, String name, Class<?> ret, int arity) {
        return new Member(Kind.STATIC, ownerRelative, name, ret, arity, null, false);
    }

    private static Member getter(String ownerRelative, String field) {
        return new Member(Kind.GETTER, ownerRelative, field, Object.class, 0, null, true);
    }

    /** As {@link #getter}, but a miss is recorded and tolerated instead of failing the probe test. */
    private static Member optionalGetter(String ownerRelative, String field) {
        return new Member(Kind.GETTER, ownerRelative, field, Object.class, 0, null, false);
    }

    // ---------------------------------------------------------------------------------------------
    // The manifest — every MCA class and member MCA: Quests depends on.
    //
    // Verified present and unambiguous by name in both 7.6.20+1.20.1 (forge.net.mca) and
    // 7.7.0-beta.2+1.20.1. Four MCA members are overloaded and are disambiguated by arity, except
    // Village#getResidents whose two overloads share arity 1 and needs the ServerLevel param hint.
    // ---------------------------------------------------------------------------------------------

    private static final String C_VILLAGER = "entity.VillagerEntityMCA";
    private static final String C_VILLAGER_LIKE = "entity.VillagerLike";
    private static final String C_BRAIN = "entity.ai.brain.VillagerBrain";
    private static final String C_MEMORIES = "entity.ai.Memories";
    private static final String C_MOOD = "entity.ai.Mood";
    private static final String C_MOVE_STATE = "entity.ai.MoveState";
    private static final String C_RESIDENCY = "entity.ai.Residency";
    private static final String C_RELATIONSHIP = "entity.ai.relationship.EntityRelationship";
    private static final String C_GENDER = "entity.ai.relationship.Gender";
    private static final String C_PERSONALITY = "entity.ai.relationship.Personality";
    private static final String C_FAMILY_TREE = "server.world.data.FamilyTree";
    private static final String C_FAMILY_NODE = "server.world.data.FamilyTreeNode";
    private static final String C_PLAYER_SAVE = "server.world.data.PlayerSaveData";
    private static final String C_VILLAGE = "server.world.data.Village";
    private static final String C_BUILDING = "server.world.data.Building";
    private static final String C_VILLAGE_MANAGER = "server.world.data.VillageManager";
    private static final String C_COMMAND_HANDLER = "entity.interaction.EntityCommandHandler";
    private static final String C_BUILDING_TYPES = "resources.BuildingTypes";
    private static final String C_BUILDING_TYPE = "resources.data.BuildingType";

    // Classes ------------------------------------------------------------------------------------
    public static final Member VILLAGER_CLASS = cls(C_VILLAGER);
    public static final Member VILLAGER_LIKE_CLASS = cls(C_VILLAGER_LIKE);
    public static final Member MOVE_STATE_CLASS = cls(C_MOVE_STATE);
    public static final Member PERSONALITY_CLASS = cls(C_PERSONALITY);

    // VillagerEntityMCA --------------------------------------------------------------------------
    public static final Member GET_VILLAGER_BRAIN = virtual(C_VILLAGER, "getVillagerBrain", Object.class, 0);
    public static final Member GET_RESIDENCY = virtual(C_VILLAGER, "getResidency", Object.class, 0);
    public static final Member GET_INFECTION_PROGRESS = virtual(C_VILLAGER, "getInfectionProgress", float.class, 0);
    public static final Member SET_PROFESSION = virtual(C_VILLAGER, "setProfession", void.class, 1);

    // VillagerLike (covers player-backed pseudo-villagers, which are not VillagerEntityMCA) --------
    public static final Member GET_PROFESSION_ID = virtual(C_VILLAGER_LIKE, "getProfessionId", Object.class, 0);
    public static final Member GET_PROFESSION_TEXT = virtual(C_VILLAGER_LIKE, "getProfessionText", Object.class, 0);
    public static final Member GET_AGE_STATE = virtual(C_VILLAGER_LIKE, "getAgeState", Object.class, 0);
    public static final Member INITIALIZE = virtual(C_VILLAGER_LIKE, "initialize", void.class, 1);
    public static final Member SET_NAME = virtual(C_VILLAGER_LIKE, "setName", void.class, 1);
    public static final Member GET_GENETICS = optionalVirtual(C_VILLAGER_LIKE, "getGenetics", Object.class, 0);
    public static final Member GENETICS_GENDER = optionalVirtual("entity.ai.Genetics", "getGender", Object.class, 0);

    // VillagerBrain ------------------------------------------------------------------------------
    public static final Member GET_MEMORIES_FOR_PLAYER = virtual(C_BRAIN, "getMemoriesForPlayer", Object.class, 1);
    public static final Member REWARD_HEARTS = virtual(C_BRAIN, "rewardHearts", void.class, 2);
    public static final Member SET_MOVE_STATE = virtual(C_BRAIN, "setMoveState", void.class, 2);
    public static final Member GET_MOVE_STATE = virtual(C_BRAIN, "getMoveState", Object.class, 0);
    public static final Member GET_PERSONALITY = virtual(C_BRAIN, "getPersonality", Object.class, 0);
    /**
     * {@code Personality#getId()} (MCA 7.7.36+ / 7.8+): returns {@link net.minecraft.resources.ResourceLocation}
     * after MCA refactored {@code Personality} from an {@code enum} into an extensible registry class.
     * Absent on older builds where {@code Personality} is an {@code Enum}.
     */
    public static final Member PERSONALITY_GET_ID = optionalVirtual(C_PERSONALITY, "getId", Object.class, 0);
    public static final Member GET_MOOD_VALUE = virtual(C_BRAIN, "getMoodValue", int.class, 0);
    public static final Member GET_MOOD = virtual(C_BRAIN, "getMood", Object.class, 0);

    public static final Member GET_HEARTS = virtual(C_MEMORIES, "getHearts", int.class, 0);
    public static final Member MOOD_GET_NAME = virtual(C_MOOD, "getName", Object.class, 0);

    // Residency ----------------------------------------------------------------------------------
    public static final Member GET_HOME_VILLAGE = virtual(C_RESIDENCY, "getHomeVillage", Object.class, 0);
    public static final Member GET_HOME = virtual(C_RESIDENCY, "getHome", Object.class, 0);
    public static final Member GET_WORKPLACE = virtual(C_RESIDENCY, "getWorkplace", Object.class, 0);

    // EntityRelationship (PlayerSaveData implements it, so isMarried/getFamilyEntry bind here) -----
    public static final Member RELATIONSHIP_OF = statik(C_RELATIONSHIP, "of", Object.class, 1);
    public static final Member IS_MARRIED_TO = virtual(C_RELATIONSHIP, "isMarriedTo", boolean.class, 1);
    public static final Member IS_MARRIED = virtual(C_RELATIONSHIP, "isMarried", boolean.class, 0);
    public static final Member GET_RELATIONSHIP_STATE = virtual(C_RELATIONSHIP, "getRelationshipState", Object.class, 0);
    public static final Member GET_FAMILY_ENTRY = virtual(C_RELATIONSHIP, "getFamilyEntry", Object.class, 0);
    public static final Member GET_FAMILY_TREE = virtual(C_RELATIONSHIP, "getFamilyTree", Object.class, 0);

    // Gender -------------------------------------------------------------------------------------
    public static final Member GENDER_RANDOM = statik(C_GENDER, "getRandom", Object.class, 0);
    public static final Member GENDER_BINARY = virtual(C_GENDER, "binary", Object.class, 0);
    public static final Member GENDER_VILLAGER_TYPE = virtual(C_GENDER, "getVillagerType", Object.class, 0);

    // FamilyTree / FamilyTreeNode ----------------------------------------------------------------
    public static final Member FAMILY_TREE_GET = statik(C_FAMILY_TREE, "get", Object.class, 1);
    public static final Member FAMILY_TREE_GET_OR_EMPTY = virtual(C_FAMILY_TREE, "getOrEmpty", Object.class, 1);
    public static final Member FAMILY_TREE_REMOVE = virtual(C_FAMILY_TREE, "remove", void.class, 1);

    public static final Member NODE_ID = virtual(C_FAMILY_NODE, "id", Object.class, 0);
    public static final Member NODE_IS_DECEASED = virtual(C_FAMILY_NODE, "isDeceased", boolean.class, 0);
    public static final Member NODE_IS_PLAYER = virtual(C_FAMILY_NODE, "isPlayer", boolean.class, 0);
    public static final Member NODE_PROBABLY_GENERATED = virtual(C_FAMILY_NODE, "probablyGenerated", boolean.class, 0);
    public static final Member NODE_GENDER = virtual(C_FAMILY_NODE, "gender", Object.class, 0);
    public static final Member NODE_GET_NAME = virtual(C_FAMILY_NODE, "getName", Object.class, 0);
    public static final Member NODE_GET_PROFESSION = virtual(C_FAMILY_NODE, "getProfession", Object.class, 0);
    public static final Member NODE_PARTNER = virtual(C_FAMILY_NODE, "partner", Object.class, 0);
    public static final Member NODE_STREAM_PARENTS = virtual(C_FAMILY_NODE, "streamParents", Object.class, 0);
    public static final Member NODE_STREAM_CHILDREN = virtual(C_FAMILY_NODE, "streamChildren", Object.class, 0);
    public static final Member NODE_SIBLINGS = virtual(C_FAMILY_NODE, "siblings", Object.class, 0);
    public static final Member NODE_IS_RELATIVE = virtual(C_FAMILY_NODE, "isRelative", boolean.class, 1);
    public static final Member NODE_IS_PARENT = virtual(C_FAMILY_NODE, "isParent", boolean.class, 1);
    public static final Member NODE_GET_PARENTS = virtual(C_FAMILY_NODE, "getParents", Object.class, 0);

    // PlayerSaveData — arity 1 picks get(ServerPlayer) over get(ServerLevel, UUID) -----------------
    public static final Member PLAYER_SAVE_GET = statik(C_PLAYER_SAVE, "get", Object.class, 1);

    // Village ------------------------------------------------------------------------------------
    public static final Member VILLAGE_GET_ID = virtual(C_VILLAGE, "getId", int.class, 0);
    public static final Member VILLAGE_GET_NAME = virtual(C_VILLAGE, "getName", Object.class, 0);
    public static final Member VILLAGE_GET_CENTER = virtual(C_VILLAGE, "getCenter", Object.class, 0);
    /** Arity 2 picks {@code isWithinBorder(BlockPos,int)} over {@code isWithinBorder(Entity)}. */
    public static final Member VILLAGE_IS_WITHIN_BORDER = virtual(C_VILLAGE, "isWithinBorder", boolean.class, 2);
    public static final Member VILLAGE_RESIDENT_UUIDS = virtual(C_VILLAGE, "getResidentsUUIDs", Object.class, 0);
    /** Both overloads take one argument, so the {@link ServerLevel} hint is what separates them. */
    public static final Member VILLAGE_GET_RESIDENTS =
            virtual(C_VILLAGE, "getResidents", Object.class, 1, ServerLevel.class);
    /**
     * Removed in the later 7.7 line, so this one is allowed to miss; {@code McaCompat} falls back to
     * scanning {@link #VILLAGE_RESIDENT_UUIDS}, which exists everywhere.
     */
    public static final Member VILLAGE_HAS_RESIDENT = optionalVirtual(C_VILLAGE, "hasResident", boolean.class, 1);
    public static final Member VILLAGE_STORAGE_BUFFER = getter(C_VILLAGE, "storageBuffer");

    // Buildings. MCA owns the registry; Townstead only adds types to it, so counting docks in a village
    // is an MCA read cross-referenced against Townstead's type ids, not a Townstead call. Both members
    // take/return only vanilla and MCA types, and getBuildingsOfType's one parameter is a String.
    public static final Member VILLAGE_GET_BUILDINGS = virtual(C_VILLAGE, "getBuildings", Object.class, 0);
    public static final Member VILLAGE_BUILDINGS_OF_TYPE =
            virtual(C_VILLAGE, "getBuildingsOfType", Object.class, 1);
    public static final Member BUILDING_GET_ID = virtual(C_BUILDING, "getId", int.class, 0);
    public static final Member BUILDING_GET_TYPE = virtual(C_BUILDING, "getType", Object.class, 0);
    /**
     * The building's floor footprint in cells. 7.8.0-beta.1 dropped {@code getSize()} (which held the scanned
     * footprint's cell count) for {@code getFloorCells()}, the same cells as a set; both are optional since 1.9.1
     * and {@code McaHandles.buildingSize} reads whichever bound. {@code McaBindingProbeTest} requires one.
     */
    public static final Member BUILDING_GET_SIZE = optionalVirtual(C_BUILDING, "getSize", int.class, 0);
    public static final Member BUILDING_GET_FLOOR_FOOTPRINT_AREA =
            optionalVirtual(C_BUILDING, "getFloorFootprintArea", long.class, 0);
    public static final Member BUILDING_GET_FLOOR_CELLS = optionalVirtual(C_BUILDING, "getFloorCells", Object.class, 0);
    public static final Member BUILDING_IS_FUNCTIONAL_ROOM =
            optionalVirtual(C_BUILDING, "isFunctionalRoom", boolean.class, 0);
    public static final Member BUILDING_CONTRIBUTES_TO_MAIN =
            optionalVirtual(C_BUILDING, "contributesToMain", boolean.class, 0);
    public static final Member BUILDING_GET_CENTER = virtual(C_BUILDING, "getCenter", Object.class, 0);
    public static final Member BUILDING_GET_POS0 = optionalVirtual(C_BUILDING, "getPos0", Object.class, 0);
    public static final Member BUILDING_GET_POS1 = optionalVirtual(C_BUILDING, "getPos1", Object.class, 0);
    public static final Member BUILDING_GET_BLOCK_COUNT = optionalVirtual(C_BUILDING, "getBlockCount", int.class, 0);
    public static final Member BUILDING_GET_BLOCKS = optionalVirtual(C_BUILDING, "getBlocks", Object.class, 0);
    public static final Member VILLAGE_IS_MAIN_ROOM = optionalVirtual(C_VILLAGE, "isMainRoom", boolean.class, 1);
    public static final Member VILLAGE_IS_BUILDING_INHERITANCE_ENABLED =
            optionalVirtual(C_VILLAGE, "isBuildingInheritanceEnabled", boolean.class, 1);
    public static final Member VILLAGE_GET_EFFECTIVE_BUILDING_TYPE =
            optionalVirtual(C_VILLAGE, "getEffectiveBuildingType", Object.class, 1);
    /**
     * {@code Village.getEffectiveBlocks(Building)} (MCA 7.8): the block map MCA's own tax delivery fills,
     * which for a functional room includes the points of interest its logical building lends it. Absent
     * before 7.8, where {@link #BUILDING_GET_BLOCKS} is the same thing (2.0.5).
     */
    public static final Member VILLAGE_GET_EFFECTIVE_BLOCKS =
            optionalVirtual(C_VILLAGE, "getEffectiveBlocks", Object.class, 1);
    public static final Member VILLAGE_GET_EFFECTIVE_FLOOR_CELLS =
            optionalVirtual(C_VILLAGE, "getEffectiveFloorCells", Object.class, 1);
    public static final Member VILLAGE_ABSORBED_IDS = optionalGetter(C_VILLAGE, "absorbedVillageIds");

    // Build-area geometry and building completeness (1.7.0). All optional: each only sharpens what a
    // player is shown, and every caller has an honest fallback when a future MCA drops one.
    /**
     * {@code Village.getBox()}: the box spanned by the village's registered buildings, as MCA's own
     * {@code BlockBoxExtended}, a subclass of vanilla {@code BoundingBox}. {@code isWithinBorder(pos, m)}
     * is exactly "this box, inflated by m, contains pos", which is what lets the build-area outline a
     * player sees and the placement credit the server grants be the same predicate.
     */
    public static final Member VILLAGE_GET_BOX = optionalVirtual(C_VILLAGE, "getBox", Object.class, 0);
    /** {@code Building.isComplete()}: every block group the type requires is present. */
    public static final Member BUILDING_IS_COMPLETE = optionalVirtual(C_BUILDING, "isComplete", boolean.class, 0);
    /** {@code BuildingTypes.getInstance()}, the data-driven building-type registry. */
    public static final Member BUILDING_TYPES_GET = optionalStatik(C_BUILDING_TYPES, "getInstance", Object.class, 0);
    public static final Member BUILDING_TYPES_GET_TYPE =
            optionalVirtual(C_BUILDING_TYPES, "getBuildingType", Object.class, 1);
    /** {@code BuildingTypes.getBuildingTypes()}: every loaded type, by id. */
    public static final Member BUILDING_TYPES_ALL =
            optionalVirtual(C_BUILDING_TYPES, "getBuildingTypes", Object.class, 0);
    /**
     * {@code BuildingType.getGroups()}: what a building of this type must contain, block or block-tag id
     * to count. Arity 0 picks it over the {@code getGroups(Map)} overload that matches blocks.
     */
    public static final Member BUILDING_TYPE_GROUPS = optionalVirtual(C_BUILDING_TYPE, "getGroups", Object.class, 0);
    public static final Member BUILDING_TYPE_NAME = optionalVirtual(C_BUILDING_TYPE, "name", Object.class, 0);
    public static final Member BUILDING_TYPE_MIN_BLOCKS =
            optionalVirtual(C_BUILDING_TYPE, "getMinBlocks", int.class, 0);

    // EntityCommandHandler — the owner of an MCA interaction, for the Gift bridge -------------------
    // Both members are read from the handler instance the gift mixin is compiled into, which is how
    // that mixin can carry no MCA type at all: it hands `this` over as an Object and this layer says
    // which villager it belongs to and who is talking to it.
    /**
     * {@code EntityCommandHandler.entity}: the villager (or player-backed villager-like) this handler
     * speaks for. Declared {@code protected final T} with {@code T extends Entity}, so its erased type
     * is vanilla {@link net.minecraft.world.entity.Entity} and nothing MCA-shaped crosses the boundary.
     */
    public static final Member COMMAND_HANDLER_ENTITY = getter(C_COMMAND_HANDLER, "entity");
    /**
     * {@code EntityCommandHandler.getInteractingPlayer()}: the player MCA currently considers to be in
     * this conversation, as an {@code Optional<Player>}.
     *
     * <p>Bound as the public accessor rather than the protected field behind it, because that is the
     * member MCA publishes. The gift bridge checks it so a command cannot be routed on behalf of
     * somebody who is not the one talking to this villager.
     */
    public static final Member COMMAND_HANDLER_INTERACTING_PLAYER =
            virtual(C_COMMAND_HANDLER, "getInteractingPlayer", Object.class, 0);

    // VillageManager — arity 2 picks findNearestVillage(BlockPos,int) over (Entity) ----------------
    public static final Member VILLAGE_MANAGER_GET = statik(C_VILLAGE_MANAGER, "get", Object.class, 1);
    public static final Member VILLAGE_MANAGER_GET_OR_EMPTY = virtual(C_VILLAGE_MANAGER, "getOrEmpty", Object.class, 1);
    public static final Member FIND_NEAREST_VILLAGE = virtual(C_VILLAGE_MANAGER, "findNearestVillage", Object.class, 2);
    public static final Member VILLAGE_MANAGER_UNREADABLE =
            optionalVirtual(C_VILLAGE_MANAGER, "hasUnreadableSavedData", boolean.class, 0);

    /** Every member above, in declaration order. The single source of truth for what MCA must provide. */
    public static final List<Member> MANIFEST = List.of(
            VILLAGER_CLASS, VILLAGER_LIKE_CLASS, MOVE_STATE_CLASS, PERSONALITY_CLASS,
            GET_VILLAGER_BRAIN, GET_RESIDENCY, GET_INFECTION_PROGRESS, SET_PROFESSION,
            GET_PROFESSION_ID, GET_PROFESSION_TEXT, GET_AGE_STATE, INITIALIZE, SET_NAME,
            GET_GENETICS, GENETICS_GENDER,
            GET_MEMORIES_FOR_PLAYER, REWARD_HEARTS, SET_MOVE_STATE, GET_MOVE_STATE,
            GET_PERSONALITY, PERSONALITY_GET_ID, GET_MOOD_VALUE, GET_MOOD, GET_HEARTS, MOOD_GET_NAME,
            GET_HOME_VILLAGE, GET_HOME, GET_WORKPLACE,
            RELATIONSHIP_OF, IS_MARRIED_TO, IS_MARRIED, GET_RELATIONSHIP_STATE, GET_FAMILY_ENTRY, GET_FAMILY_TREE,
            GENDER_RANDOM, GENDER_BINARY, GENDER_VILLAGER_TYPE,
            FAMILY_TREE_GET, FAMILY_TREE_GET_OR_EMPTY, FAMILY_TREE_REMOVE,
            NODE_ID, NODE_IS_DECEASED, NODE_IS_PLAYER, NODE_PROBABLY_GENERATED, NODE_GENDER,
            NODE_GET_NAME, NODE_GET_PROFESSION, NODE_PARTNER, NODE_STREAM_PARENTS, NODE_STREAM_CHILDREN,
            NODE_SIBLINGS, NODE_IS_RELATIVE, NODE_IS_PARENT, NODE_GET_PARENTS,
            PLAYER_SAVE_GET,
            VILLAGE_GET_ID, VILLAGE_GET_NAME, VILLAGE_GET_CENTER, VILLAGE_IS_WITHIN_BORDER,
            VILLAGE_RESIDENT_UUIDS, VILLAGE_GET_RESIDENTS, VILLAGE_HAS_RESIDENT, VILLAGE_STORAGE_BUFFER,
            VILLAGE_GET_BUILDINGS, VILLAGE_BUILDINGS_OF_TYPE,
            BUILDING_GET_ID, BUILDING_GET_TYPE, BUILDING_GET_SIZE, BUILDING_GET_FLOOR_FOOTPRINT_AREA,
            BUILDING_GET_FLOOR_CELLS, BUILDING_IS_FUNCTIONAL_ROOM, BUILDING_CONTRIBUTES_TO_MAIN,
            BUILDING_GET_CENTER, BUILDING_GET_POS0, BUILDING_GET_POS1, BUILDING_GET_BLOCK_COUNT, BUILDING_GET_BLOCKS,
            VILLAGE_IS_MAIN_ROOM, VILLAGE_IS_BUILDING_INHERITANCE_ENABLED, VILLAGE_GET_EFFECTIVE_BUILDING_TYPE,
            VILLAGE_GET_EFFECTIVE_BLOCKS, VILLAGE_GET_EFFECTIVE_FLOOR_CELLS, VILLAGE_ABSORBED_IDS,
            VILLAGE_GET_BOX, BUILDING_IS_COMPLETE, BUILDING_TYPES_GET, BUILDING_TYPES_GET_TYPE, BUILDING_TYPES_ALL,
            BUILDING_TYPE_GROUPS, BUILDING_TYPE_NAME, BUILDING_TYPE_MIN_BLOCKS,
            VILLAGE_MANAGER_GET, VILLAGE_MANAGER_GET_OR_EMPTY, FIND_NEAREST_VILLAGE, VILLAGE_MANAGER_UNREADABLE,
            COMMAND_HANDLER_ENTITY, COMMAND_HANDLER_INTERACTING_PLAYER);

    // ---------------------------------------------------------------------------------------------
    // Resolution
    // ---------------------------------------------------------------------------------------------

    /**
     * The outcome of resolving {@link #MANIFEST} against one {@link ClassLoader}. Immutable once
     * built; {@link McaHandles} keeps one for the game's lifetime and the probe test builds a
     * throwaway one per MCA jar.
     */
    public static final class Resolution {

        private final Status status;
        private final String root;
        private final Map<Member, Object> resolved;
        private final List<String> unresolvedRequired;
        private final List<String> unresolvedOptional;

        private Resolution(Status status, String root, Map<Member, Object> resolved,
                           List<String> unresolvedRequired, List<String> unresolvedOptional) {
            this.status = status;
            this.root = root;
            this.resolved = resolved;
            this.unresolvedRequired = List.copyOf(unresolvedRequired);
            this.unresolvedOptional = List.copyOf(unresolvedOptional);
        }

        public Status status() {
            return status;
        }

        /** The matched package root (dotted, trailing dot), or {@code null} when nothing matched. */
        public String root() {
            return root;
        }

        public List<String> unresolvedRequired() {
            return unresolvedRequired;
        }

        public List<String> unresolvedOptional() {
            return unresolvedOptional;
        }

        /** The resolved class for a {@code CLASS} member, or {@code null} when it did not resolve. */
        public Class<?> cls(Member member) {
            Object value = resolved.get(member);
            return value instanceof Class<?> c ? c : null;
        }

        /**
         * The handle for a method/field member. <b>Never null</b> — an unresolved member yields a
         * constant stub of the same erased type returning that type's default, so call sites need no
         * guard of their own.
         */
        public MethodHandle handle(Member member) {
            Object value = resolved.get(member);
            return value instanceof MethodHandle h ? h : MethodHandles.empty(member.erasedType());
        }

        /**
         * True when this member actually bound. Only worth asking for an {@code optional} member whose
         * absence selects a different code path — everything else can just call through the stub.
         */
        public boolean has(Member member) {
            return resolved.get(member) instanceof MethodHandle;
        }

        /**
         * An enum constant on a resolved MCA enum class, or {@code null}. Reads (age state, mood,
         * personality, relationship state) go through {@code Enum#name} instead and need no binding;
         * this is only for the handful of places that must pass a real MCA enum <em>value</em> back in.
         */
        public Object enumConstant(Member enumClass, String constant) {
            Class<?> type = cls(enumClass);
            if (type == null || !type.isEnum()) {
                return null;
            }
            for (Object candidate : type.getEnumConstants()) {
                if (candidate instanceof Enum<?> e && e.name().equals(constant)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    /**
     * A resolution in which nothing is bound. Used as the last-ditch value when even
     * {@link #resolveAgainst} fails, so {@link McaHandles} always has a non-null {@code Resolution}
     * and every handle it hands out is a working stub.
     */
    public static Resolution absent() {
        return new Resolution(Status.ABSENT, null, Map.of(), List.of(), List.of());
    }

    /**
     * Resolves the whole manifest against {@code loader}. Never throws: any failure is recorded and
     * turned into a stub, because this runs from a {@code <clinit>} whose escape would reintroduce
     * exactly the {@code NoClassDefFoundError} cascade this class exists to remove.
     */
    public static Resolution resolveAgainst(ClassLoader loader) {
        Map<Member, Object> resolved = new IdentityHashMap<>();
        List<String> missingRequired = new ArrayList<>();
        List<Member> missingOptionalMembers = new ArrayList<>();

        String root = probeRoot(loader);
        if (root == null) {
            return new Resolution(mcaOnClasspath(loader) ? Status.UNBINDABLE : Status.ABSENT,
                    null, resolved, missingRequired, List.of());
        }

        MethodHandles.Lookup lookup = MethodHandles.lookup();
        Map<String, Class<?>> classes = new java.util.HashMap<>();
        for (Member member : MANIFEST) {
            try {
                Class<?> owner = classes.computeIfAbsent(member.ownerRelative,
                        relative -> loadOrNull(loader, root + relative));
                if (owner == null) {
                    record(member, missingRequired, missingOptionalMembers);
                    continue;
                }
                Object value = switch (member.kind) {
                    case CLASS -> owner;
                    case GETTER -> bindGetter(lookup, owner, member);
                    default -> bindMethod(lookup, owner, member);
                };
                if (value == null) {
                    record(member, missingRequired, missingOptionalMembers);
                } else {
                    resolved.put(member, value);
                }
            } catch (Throwable t) {
                record(member, missingRequired, missingOptionalMembers);
            }
        }

        List<String> missingOptional = new ArrayList<>();
        for (Member member : missingOptionalMembers) {
            if (!satisfiedByAlternative(member, resolved, classes)) {
                missingOptional.add(member.toString());
            }
        }

        Status status = missingRequired.isEmpty() ? Status.BOUND : Status.PARTIAL;
        return new Resolution(status, root, resolved, missingRequired, missingOptional);
    }

    private static void record(Member member, List<String> required, List<Member> optional) {
        if (member.required) {
            required.add(member.toString());
        } else {
            optional.add(member);
        }
    }

    /**
     * True when an optional member is absent only because this MCA version uses a different (bound)
     * representation for the same capability, so logging it as an absent member would be noise.
     */
    private static boolean satisfiedByAlternative(Member member, Map<Member, Object> resolved,
                                                  Map<String, Class<?>> classes) {
        if (member == VILLAGE_HAS_RESIDENT) {
            return resolved.containsKey(VILLAGE_RESIDENT_UUIDS);
        }
        if (member == BUILDING_GET_SIZE) {
            return resolved.containsKey(BUILDING_GET_FLOOR_FOOTPRINT_AREA)
                    || resolved.containsKey(BUILDING_GET_FLOOR_CELLS)
                    || resolved.containsKey(BUILDING_GET_BLOCK_COUNT);
        }
        if (member == BUILDING_GET_FLOOR_FOOTPRINT_AREA || member == BUILDING_GET_FLOOR_CELLS) {
            return resolved.containsKey(BUILDING_GET_SIZE)
                    || resolved.containsKey(BUILDING_GET_FLOOR_FOOTPRINT_AREA)
                    || resolved.containsKey(BUILDING_GET_FLOOR_CELLS);
        }
        if (member == PERSONALITY_GET_ID) {
            Class<?> personality = classes.get(C_PERSONALITY);
            return personality != null && personality.isEnum();
        }
        if (member == BUILDING_IS_FUNCTIONAL_ROOM
                || member == BUILDING_CONTRIBUTES_TO_MAIN
                || member == VILLAGE_IS_MAIN_ROOM
                || member == VILLAGE_IS_BUILDING_INHERITANCE_ENABLED
                || member == VILLAGE_GET_EFFECTIVE_BUILDING_TYPE
                || member == VILLAGE_GET_EFFECTIVE_BLOCKS
                || member == VILLAGE_GET_EFFECTIVE_FLOOR_CELLS
                || member == VILLAGE_ABSORBED_IDS
                || member == VILLAGE_MANAGER_UNREADABLE) {
            return resolved.containsKey(BUILDING_GET_TYPE) && resolved.containsKey(BUILDING_GET_BLOCKS);
        }
        return false;
    }

    /** The first candidate root whose probe class loads, or {@code null}. */
    private static String probeRoot(ClassLoader loader) {
        for (String root : CANDIDATE_ROOTS) {
            if (loadOrNull(loader, root + PROBE_CLASS) != null) {
                return root;
            }
        }
        return null;
    }

    /**
     * MCA-specific resources at a jar root, used only to tell "MCA absent" (fine, and the expected
     * state in unit tests) apart from "MCA present in a layout we do not know" (worth an ERROR).
     * Several, because MCA has renamed these too: {@code mca.png} in 7.6, {@code mca.classtweaker} from
     * 7.7. Only the diagnostic differs — behaviour is identical either way.
     */
    private static final String[] MCA_MARKER_RESOURCES = {
            "mca.png", "mca.classtweaker", "mca.mixins.json", "forge-mca.mixin.json", "fabric-mca.mixin.json"};

    /** True when MCA looks installed even though no candidate root matched. */
    private static boolean mcaOnClasspath(ClassLoader loader) {
        if (loader == null) {
            return false;
        }
        for (String marker : MCA_MARKER_RESOURCES) {
            if (loader.getResource(marker) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code initialize = false} is deliberate: {@code VillagerEntityMCA}'s static initialiser builds
     * MCA's tracked-data parameter set, and a mere probe must not force that.
     */
    private static Class<?> loadOrNull(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Finds a method by name, arity, and staticness — never by exact parameter types, which would
     * mean naming MCA types. Every member in the manifest is unique under that key in both known MCA
     * layouts, except {@code Village#getResidents}, whose two one-argument overloads are separated by
     * {@link Member#firstParamHint}. A key that still matches two methods is left unbound rather than
     * guessed, so a future overload shows up in {@code McaBindingProbeTest} instead of at random.
     */
    private static MethodHandle bindMethod(MethodHandles.Lookup lookup, Class<?> owner, Member member) {
        Method match = null;
        for (Method candidate : owner.getMethods()) {
            // Bridges are skipped, not merely deprioritised. A covariant override leaves two arity-0
            // entries with the same name -- VillagerEntityMCA#getInteractions is the live example,
            // declaring both the real VillagerCommandHandler return and an EntityCommandHandler
            // bridge -- and getMethods() has no defined order, so binding whichever came first would
            // be a coin flip that a passing probe test could not distinguish.
            if (candidate.isBridge()
                    || !candidate.getName().equals(member.name)
                    || candidate.getParameterCount() != member.arity
                    || Modifier.isStatic(candidate.getModifiers()) != (member.kind == Kind.STATIC)) {
                continue;
            }
            if (member.firstParamHint != null
                    && (member.arity == 0 || !candidate.getParameterTypes()[0].equals(member.firstParamHint))) {
                continue;
            }
            if (match != null) {
                // Two non-bridge methods under one key: refuse to guess, for the same reason bridges
                // are skipped. An unbound member is a named probe failure; a guessed one is not.
                return null;
            }
            match = candidate;
        }
        if (match == null) {
            return null;
        }
        try {
            match.setAccessible(true);
            return lookup.unreflect(match).asType(member.erasedType());
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Binds a field read by name, walking the class and its superclasses.
     *
     * <p>{@code getField} alone was enough while every bound field was public. It is not enough for
     * {@code EntityCommandHandler.entity}, which is {@code protected final} — and that field is the
     * only way to learn which villager a command handler belongs to without naming an MCA type. So the
     * declared fields of each class in the hierarchy are searched in turn and access is requested
     * explicitly.
     *
     * <p>Failure is still just "absent": an inaccessible or renamed field yields {@code null} and the
     * member becomes a stub, exactly as before. Nothing here can throw at a caller.
     */
    private static MethodHandle bindGetter(MethodHandles.Lookup lookup, Class<?> owner, Member member) {
        for (Class<?> type = owner; type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(member.name);
                field.setAccessible(true);
                return lookup.unreflectGetter(field).asType(member.erasedType());
            } catch (NoSuchFieldException missing) {
                // Declared further up, or not at all. Keep walking; the loop ending is the real answer.
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Production surface
    // ---------------------------------------------------------------------------------------------

    private static boolean logged;

    private McaBinding() {
    }

    /**
     * Logs the binding outcome exactly once, from common setup — after Forge has constructed every
     * mod, so the classloader is authoritative. Deliberately one line per state rather than a warning
     * per failed call: a partially-bound MCA would otherwise flood the log during an eligibility pass.
     */
    public static synchronized void init() {
        if (logged) {
            return;
        }
        logged = true;
        Resolution resolution = McaHandles.resolution();
        switch (resolution.status()) {
            case BOUND -> McaQuests.LOGGER.info(
                    "[MCA: Quests] Bound to Minecraft Comes Alive at '{}' ({} members).",
                    resolution.root(), MANIFEST.size());
            case PARTIAL -> McaQuests.LOGGER.warn(
                    "[MCA: Quests] Bound to Minecraft Comes Alive at '{}', but {} required member(s) did not "
                            + "resolve: {}. The features that need them are disabled; everything else works. "
                            + "Please report this with your MCA version.",
                    resolution.root(), resolution.unresolvedRequired().size(), resolution.unresolvedRequired());
            case UNBINDABLE -> McaQuests.LOGGER.error(
                    "[MCA: Quests] Minecraft Comes Alive is installed but none of the known package roots {} "
                            + "matched, so MCA-backed features are disabled: no quests will be offered and no "
                            + "villager menus will open. Your server will NOT crash. Please report this with "
                            + "your MCA version.", String.join(", ", CANDIDATE_ROOTS));
            case ABSENT -> McaQuests.LOGGER.info(
                    "[MCA: Quests] Minecraft Comes Alive was not found on the classpath; MCA-backed features "
                            + "are inactive.");
        }
        if (!resolution.unresolvedOptional().isEmpty()) {
            McaQuests.LOGGER.info("[MCA: Quests] Optional MCA members absent in this version (expected on "
                    + "newer builds; a fallback is used): {}", resolution.unresolvedOptional());
        }
    }

    private static boolean giftHookLogged;

    /**
     * The Gift bridge's once-per-session line.
     *
     * <p><b>Not called from {@link #init()}, on purpose.</b> A mixin applies when its target class is
     * first loaded, and MCA's command handler is loaded when somebody talks to a villager — long after
     * common setup. Reporting the hook during setup would print "did not apply" on a perfectly healthy
     * installation. So this is called from the delivery layer instead, at the first moment the answer
     * actually decides something, and reports once thereafter.
     *
     * <p>Three cases, one of them a problem. Applied: say so, because "Gift pays my delivery" is a
     * claim the interface makes and a bug report needs it confirmed. MCA absent: nothing to say. MCA
     * present with no variant applied: warn, because the quest menu is then the only route and a
     * player told otherwise would hand their quest item over as an ordinary present.
     *
     * <p>Emitted from here rather than from the probe because the probe is written during mixin
     * bootstrap and deliberately knows nothing about logging.
     */
    public static synchronized void logGiftHookOnce() {
        if (giftHookLogged) {
            return;
        }
        giftHookLogged = true;
        if (McaGiftHookProbe.applied()) {
            McaQuests.LOGGER.info("[MCA: Quests] MCA Gift can pay quest deliveries ({}).",
                    McaGiftHookProbe.describe());
            return;
        }
        if (!McaGiftHookProbe.mcaPresent() && McaHandles.resolution().status() == Status.ABSENT) {
            return;
        }
        McaQuests.LOGGER.warn("[MCA: Quests] MCA is installed but the Gift delivery hook did not apply, so "
                + "Gift stays an ordinary MCA gift and deliveries must go through the quest menu's "
                + "Deliver action. Everything else is unaffected. Details: {}. Please report this with "
                + "your MCA version.", McaGiftHookProbe.describe());
    }

    /** A one-line human-readable summary, for {@code /mcaquests debug mca}. */
    public static String describe() {
        Resolution resolution = McaHandles.resolution();
        String ver = !McaGiftHookProbe.loadedVersion().isEmpty()
                ? McaGiftHookProbe.loadedVersion()
                : dev.otectus.mcaquests.compat.CompatRegistry.loadedModVersion("mca");
        return "status=" + resolution.status()
                + " version=" + ver
                + " root=" + (resolution.root() == null ? "<none>" : resolution.root())
                + " members=" + MANIFEST.size()
                + " missingRequired=" + resolution.unresolvedRequired()
                + " missingOptional=" + resolution.unresolvedOptional()
                + " " + McaGiftHookProbe.describe();
    }
}
