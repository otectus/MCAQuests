package dev.otectus.mcaquests.compat.mobcompat;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure classification model for every character family bridged by {@code mcamobcompat}
 * ({@code MCA: Mob Compatibility}).
 *
 * <p>Kept dependency-free (Java stdlib only) so adapter/sub-role resolution, exclusive offer rules,
 * crime exemptions, and cinematic badge presentation can all be tested directly without Forge.
 */
public enum MobCompatArchetype {
    PILLAGER("pillager", "illager"),
    ILLAGER_WARRIOR("illager_warrior", "illager"),
    ILLAGER_CASTER("illager_caster", "illager"),
    ILLAGER_ARTIFICER("illager_artificer", "illager"),
    WITCH("witch", "witch"),
    WANDERING_TRADER("wandering_trader", "wanderer"),
    WANDERING_WINEMAKER("wandering_winemaker", "winemaker"),
    IRONS_WIZARD("irons_wizard", "wizard"),
    RIBBIT("ribbit", "ribbit"),
    GUARD_RIBBIT("guard_ribbit", "guard_ribbit"),
    KOBOLD("kobold", "kobold"),
    DWARF("dwarf", "dwarf"),
    GOBLIN("goblin", "goblin"),
    SEA_DWELLER("sea_dweller", "sea_dweller"),
    GUARD_VILLAGER("guard_villager", "guard"),
    RECRUIT("recruit", "recruit"),
    WORKER("worker", "worker"),
    OTHER("other", "guest");

    private static final Map<String, Set<String>> KNOWN_SUB_ROLES = Map.ofEntries(
            Map.entry("pillager", Set.of("captain", "raider")),
            Map.entry("illager_warrior", Set.of("vindicator")),
            Map.entry("illager_caster", Set.of("evoker", "illusioner")),
            Map.entry("irons_wizard", Set.of("priest", "apothecarist", "pyromancer", "cryomancer")),
            Map.entry("ribbit", Set.of("nitwit", "gardener", "sorcerer", "fisherman", "merchant")),
            Map.entry("kobold", Set.of("warrior", "enchanter", "engineer", "pirate", "captain", "rascal")),
            Map.entry("dwarf", Set.of("villager", "blacksmith", "innkeeper", "jeweler", "guard", "king")),
            Map.entry("goblin", Set.of("bartender", "merchant", "wanderer", "blacksmith", "bard", "drunk")),
            Map.entry("sea_dweller", Set.of(
                    "resident", "farmer", "blacksmith", "architect", "hunter", "collector",
                    "coral_orange", "coral_yellow", "polar", "river", "cavern")),
            Map.entry("recruit", Set.of(
                    "recruit", "bowman", "crossbowman", "horseman", "nomad", "shieldman", "scout",
                    "messenger", "captain", "commander", "patrol_leader", "villager_noble",
                    "siege_engineer", "assassin", "governor")),
            Map.entry("worker", Set.of(
                    "farmer", "lumberjack", "miner", "builder", "merchant", "fisherman",
                    "animal_farmer", "courier", "cook", "craftsman", "storekeeper"))
    );

    private static final Set<String> CASTER_KEYWORDS = Set.of(
            "evoker", "illusioner", "sorcerer", "necromancer", "archivist", "alchemist",
            "enchanter", "iceologer", "cryomancer", "pyromancer", "mage", "caster",
            "conjurer", "provoker", "invoker", "freakager", "magispeller", "spiritcaller"
    );

    private static final Set<String> ARTIFICER_KEYWORDS = Set.of(
            "engineer", "artificer", "firecaller", "bomber", "grenadier", "tinker", "ragno", "twittollager"
    );

    private final String id;
    private final String badgeSlug;

    MobCompatArchetype(String id, String badgeSlug) {
        this.id = id;
        this.badgeSlug = badgeSlug;
    }

    /** Stable lowercase serialization id used in {@code mcaquests:mobcompat_character}. */
    public String id() {
        return id;
    }

    /** Looks up an archetype by id (case-insensitive), returning {@link #OTHER} if unknown. */
    public static MobCompatArchetype fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (MobCompatArchetype archetype : values()) {
            if (archetype.id.equals(norm)) {
                return archetype;
            }
        }
        return OTHER;
    }

    /** True for Pillagers, Vindicators, Evokers, Illusioners, and modded Illagers. */
    public boolean isIllagerFamily() {
        return this == PILLAGER
                || this == ILLAGER_WARRIOR
                || this == ILLAGER_CASTER
                || this == ILLAGER_ARTIFICER;
    }

    /** True for bridged vanilla and modded Witches. */
    public boolean isWitch() {
        return this == WITCH;
    }

    /** True for natively hostile factions (Illager family and Witches). */
    public boolean isOutlaw() {
        return isIllagerFamily() || isWitch();
    }

    /**
     * True for distinct non-villager species and traveling visitors that must only draw quests
     * targeting MobCompat characters rather than generic human villager quests (when exclusive
     * offers are enabled; outlaws are always exclusive).
     */
    public boolean isSpeciesExclusive() {
        return isOutlaw()
                || this == RIBBIT
                || this == GUARD_RIBBIT
                || this == KOBOLD
                || this == DWARF
                || this == GOBLIN
                || this == SEA_DWELLER
                || this == WANDERING_TRADER
                || this == WANDERING_WINEMAKER
                || this == IRONS_WIZARD;
    }

    /** True for ephemeral traveling visitors whose quest turn-ins work best via self-complete. */
    public boolean isVisitorDefault() {
        return this == WANDERING_TRADER
                || this == WANDERING_WINEMAKER
                || this == IRONS_WIZARD;
    }

    /**
     * Outlaws and Goblins deal with wanted/outlaw players rather than refusing service under
     * MCA: Crime's {@code allGiversRefuseWanted}.
     */
    public boolean isCrimeExempt() {
        return isOutlaw() || this == GOBLIN;
    }

    /** Outlaws do not grant default human village reputation on completion unless explicitly authored. */
    public boolean suppressesDefaultVillageReputation() {
        return isOutlaw();
    }

    public String badgeKey() {
        return "mcaquests.gui.cinematic.badge.mobcompat." + badgeSlug;
    }

    public String crestKind() {
        if (isOutlaw()) {
            return "crime";
        }
        if (this == GUARD_RIBBIT || this == GUARD_VILLAGER || this == RECRUIT) {
            return "guard";
        }
        return "mobcompat";
    }

    public String defaultRoleKey() {
        return "mcaquests.mobcompat.role." + id;
    }

    /** Translation key for a redeemed former outlaw's new civilian title. */
    public String redeemedRoleKey() {
        if (isOutlaw()) {
            return "mcaquests.mobcompat.role.redeemed." + id;
        }
        return "mcaquests.mobcompat.role.redeemed.outlaw";
    }

    /**
     * Returns a curated translation key for this archetype and optional sub-role, falling back to
     * {@link #defaultRoleKey()} when an external add-on introduces an unrecognized sub-role id so no
     * raw internal identifier is ever surfaced to the player.
     */
    public String roleKey(@Nullable String subRole) {
        if (subRole != null && !subRole.isBlank()) {
            String norm = subRole.trim().toLowerCase(Locale.ROOT);
            Set<String> known = KNOWN_SUB_ROLES.get(id);
            if (known != null && known.contains(norm)) {
                return "mcaquests.mobcompat.role." + id + "." + norm;
            }
        }
        return defaultRoleKey();
    }

    /**
     * Classifies a MobCompat character from its adapter id, native actor entity id, and standing.
     */
    public static MobCompatArchetype classify(@Nullable String adapter,
                                              @Nullable String actorType,
                                              @Nullable String standing) {
        String ad = normalize(adapter);
        String at = normalize(actorType);
        String path = resourcePath(at);

        if (ad.equals("mcamobcompat:hunters_return") || at.equals("hunters_return:hunter")
                || ad.equals("mcamobcompat:magic_realms_hostiles") || at.equals("magic_realms:bandit")) {
            return ILLAGER_WARRIOR;
        }
        if (ad.equals("mcamobcompat:magic_realms") || at.startsWith("magic_realms:")) {
            return path.equals("tavernkeep") ? WORKER : RECRUIT;
        }
        if (ad.equals("mcamobcompat:valarian_conquest") || at.startsWith("valarian_conquest:")) {
            return path.endsWith("_citizen") ? WORKER : GUARD_VILLAGER;
        }
        if (ad.equals("mcamobcompat:visiting_villagers") || at.startsWith("visitingvillagers:")) {
            return WANDERING_TRADER;
        }
        if (at.equals("bountiful_npc:receptionist")) return WORKER;

        if (!ad.isEmpty()) {
            switch (ad) {
                case "mcamobcompat:pillagers":
                    return PILLAGER;
                case "mcamobcompat:witches":
                    return WITCH;
                case "mcamobcompat:vindicators":
                    return ILLAGER_WARRIOR;
                case "mcamobcompat:evokers":
                case "mcamobcompat:illusioners":
                case "mcamobcompat:enchant_with_mob":
                case "mcamobcompat:irons_spellbooks":
                case "mcamobcompat:goety":
                    return ILLAGER_CASTER;
                case "mcamobcompat:irons_artifice":
                case "mcamobcompat:illage_and_spillage":
                    return ILLAGER_ARTIFICER;
                case "mcamobcompat:illager_invasion":
                case "mcamobcompat:savage_and_ravage":
                case "mcamobcompat:it_takes_a_pillage":
                case "mcamobcompat:friends_and_foes":
                case "mcamobcompat:other_illagers":
                    return classifyModdedIllager(path);
                case "mcamobcompat:wandering_traders":
                    return (at.startsWith("vinery:") || path.contains("winemaker"))
                            ? WANDERING_WINEMAKER : WANDERING_TRADER;
                case "mcamobcompat:irons_wizards":
                    return IRONS_WIZARD;
                case "mcamobcompat:guard_ribbits":
                    return GUARD_RIBBIT;
                case "mcamobcompat:ribbits":
                    return RIBBIT;
                case "mcamobcompat:kobolds":
                    return KOBOLD;
                case "mcamobcompat:dwarfs_tyranny":
                    return DWARF;
                case "mcamobcompat:goblins_tyranny":
                    return GOBLIN;
                case "mcamobcompat:sea_dwellers":
                    return SEA_DWELLER;
                case "mcamobcompat:guardvillagers":
                    return GUARD_VILLAGER;
                case "mcamobcompat:recruits":
                    return RECRUIT;
                case "mcamobcompat:workers":
                    return WORKER;
                default:
                    break;
            }
        }

        if (!at.isEmpty()) {
            if (at.equals("minecraft:pillager") || path.equals("pillager")) {
                return PILLAGER;
            }
            if (at.equals("minecraft:witch") || path.contains("witch")) {
                return WITCH;
            }
            if (at.equals("minecraft:vindicator")) {
                return ILLAGER_WARRIOR;
            }
            if (at.equals("minecraft:evoker") || at.equals("minecraft:illusioner")) {
                return ILLAGER_CASTER;
            }
            if (at.equals("minecraft:wandering_trader")) {
                return WANDERING_TRADER;
            }
            if (at.startsWith("vinery:")) {
                return WANDERING_WINEMAKER;
            }
            if (at.startsWith("irons_spellbooks:")) {
                return IRONS_WIZARD;
            }
            if (at.startsWith("guardribbits:")) {
                return GUARD_RIBBIT;
            }
            if (at.startsWith("ribbits:")) {
                return RIBBIT;
            }
            if (at.startsWith("kobolds:")) {
                return KOBOLD;
            }
            if (at.startsWith("dwarfs_tyranny:")) {
                return DWARF;
            }
            if (at.startsWith("goblins_tyranny:")) {
                return GOBLIN;
            }
            if (at.startsWith("seadwellers:")) {
                return SEA_DWELLER;
            }
            if (at.startsWith("guardvillagers:")) {
                return GUARD_VILLAGER;
            }
            if (at.startsWith("recruits:")) {
                return RECRUIT;
            }
            if (at.startsWith("workers:")) {
                return WORKER;
            }
        }
        return OTHER;
    }

    /**
     * Derives the normalized sub-role token from a runtime override (such as Ribbit profession id
     * or Pillager patrol leader status) or from {@code actorType}'s path.
     */
    public static String inferSubRole(MobCompatArchetype archetype,
                                      @Nullable String actorType,
                                      @Nullable String detectedSubRole) {
        if (detectedSubRole != null && !detectedSubRole.isBlank()) {
            String clean = resourcePath(normalize(detectedSubRole));
            if (!clean.isEmpty()) {
                return clean;
            }
        }
        String path = resourcePath(normalize(actorType));
        return switch (archetype) {
            case SEA_DWELLER -> {
                if (path.startsWith("mermorph_")) {
                    yield path.substring("mermorph_".length());
                }
                yield "mermorph".equals(path) ? "resident" : (path.isEmpty() ? "resident" : path);
            }
            case DWARF -> {
                if (path.startsWith("dwarf_")) {
                    yield path.substring("dwarf_".length());
                }
                yield path.isEmpty() ? "villager" : path;
            }
            case GOBLIN -> switch (path) {
                case "bartender_goblin" -> "bartender";
                case "wanderer_goblin" -> "wanderer";
                case "blacksmith_goblin" -> "blacksmith";
                case "drunk_gobs" -> "drunk";
                default -> path.isEmpty() ? "goblin" : path;
            };
            case KOBOLD -> {
                if (path.startsWith("kobold_")) {
                    yield path.substring("kobold_".length());
                }
                yield path.isEmpty() ? "kobold" : path;
            }
            case RIBBIT -> "nitwit";
            case PILLAGER -> "raider";
            case IRONS_WIZARD, RECRUIT, WORKER, ILLAGER_WARRIOR, ILLAGER_CASTER, ILLAGER_ARTIFICER ->
                    path.isEmpty() ? archetype.id : path;
            case WITCH, WANDERING_TRADER, WANDERING_WINEMAKER, GUARD_RIBBIT, GUARD_VILLAGER, OTHER ->
                    archetype.id;
        };
    }

    private static MobCompatArchetype classifyModdedIllager(String path) {
        if (path.equals("pillager")) {
            return PILLAGER;
        }
        for (String kw : CASTER_KEYWORDS) {
            if (path.contains(kw)) {
                return ILLAGER_CASTER;
            }
        }
        for (String kw : ARTIFICER_KEYWORDS) {
            if (path.contains(kw)) {
                return ILLAGER_ARTIFICER;
            }
        }
        return ILLAGER_WARRIOR;
    }

    private static String normalize(@Nullable String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String resourcePath(String value) {
        int colon = value.indexOf(':');
        return colon >= 0 && colon + 1 < value.length() ? value.substring(colon + 1) : value;
    }
}
