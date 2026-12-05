package dev.otectus.mcaquests.compat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * One independently-bindable Townstead feature (Townstead spec §3.2).
 *
 * <p>The unit of failure for the whole integration: a binding miss disables exactly the capability
 * that needed it, makes the content declaring it ineligible, and produces one actionable diagnostic
 * — it never disables the bridge and never throws. Datapacks gate on these ids through
 * {@code mcaquests:townstead_available}, so the names are part of the public pack contract and must
 * not be renamed without a migration note.
 */
public enum TownsteadCapability {

    /** The villager snapshot: identity, life stage, age, personality, fertility, heritage. */
    READ_VILLAGER,
    /** World day, season, weekday and the active calendar profile. */
    READ_CALENDAR,
    /** The registered building at a position: type, size, bounds, owning village. */
    READ_BUILDING,
    /** A root (species/ancestry/lineage) definition and its life cycle. */
    READ_ROOT,
    /** A gene definition and its variants. */
    READ_GENE,
    /** Hunger, thirst, fatigue, collapse and the gated flag. */
    READ_NEEDS,
    /** Shift mode, template, current and planned activity. */
    READ_SCHEDULE,
    /** Profession id, tier and XP, plus the progression spec behind them. */
    READ_PROFESSION,
    /**
     * The progression <em>track</em> behind a profession: how many tiers exist, what the XP ceiling
     * is, and whether the profession advances at all. Independent of {@link #READ_PROFESSION}, which
     * only says where a villager currently stands — a villager can report profession XP of 0 whether
     * their trade has a hundred tiers or none, and 1.4.0 shipped quests that could not tell.
     */
    READ_PROFESSION_SPEC,
    /**
     * Townstead's data-driven skill registry, used to prove a skill id exists before a condition
     * tests it or a reward tries to teach it. Bundled content declares no skills; this exists so a
     * datapack's typo fails loudly instead of silently mutating nothing.
     */
    READ_SKILL_REGISTRY,
    /**
     * Village spirit totals, tier and classification. The one read that has to reach past
     * Townstead's public facade, so it is also the one most likely to report missing.
     */
    READ_SPIRIT,

    /** Writing hunger/thirst/fatigue back through Townstead's own setters. */
    MUTATE_NEEDS,
    /** Awarding profession XP through Townstead's progression, caps included. */
    AWARD_PROFESSION_XP,
    /** Learning and forgetting profession skills. */
    MUTATE_SKILLS,
    /** Playing a Townstead reaction on a quest, project or situation transition. */
    DISPATCH_REACTION,

    // ---- Townstead 0.8 api.v1 only (1.8.2). The reflective 0.7.x binding never offers these. ----

    /**
     * The world's Townstead settings: which systems run in this world ({@code careers}, {@code work},
     * {@code shifts}, ...), the per-need switches and whether a Townstead block or item is enabled.
     * Bound only when the installed Townstead actually implements its settings API -- a build whose
     * {@code settings()} is the permissive default answers "everything is on" and is not evidence.
     */
    READ_SETTINGS,
    /**
     * Career profiles: a named career's own stored progress whether or not it is practised now, the
     * careers a villager or player has held or acquired, and each career's definition -- canonical id,
     * aliases and rank names. Without it a profession goal can only read the career practised now.
     */
    READ_CAREERS,
    /**
     * Each need with its own scale: value, range, neutral point, Townstead's band word, the crisis flag
     * and whether the need is simulated for this villager at all -- temperature included.
     */
    READ_NEED_LEVELS,
    /** Worksites and their production orders. Orders are a reorderable list, never an identity. */
    READ_WORK,
    /** Townstead's report that a worker finished a unit of work, the only evidence of production. */
    OBSERVE_WORK,
    /** Items counted across a village's recognised storage. A count is an observation, not a donation. */
    READ_STOCK,
    /** Hangout visits: where a villager is spending its free time, and whether a visit succeeded. */
    READ_HANGOUTS,
    /** Townstead's report that two villagers held a conversation. Never a player's conversation. */
    OBSERVE_CONVERSATIONS,
    /** Recording a moment in Townstead's Chronicles. Narrative only; nothing is ever paid from it. */
    RECORD_CHRONICLES,
    /** Factions, governance and Townstead-scoped authority. Read-only: MCA: Quests writes no politics. */
    READ_POLITICS;

    /**
     * The fifteen capabilities Townstead 0.7.x can offer through the reflective binding, which is also
     * every capability that existed before 1.8.2. A bridge reports {@code FULL} when it binds every
     * capability <em>its</em> binding path can offer, so a 0.7.x install is not called partial for lacking
     * features its Townstead never had.
     */
    public static final java.util.Set<TownsteadCapability> LEGACY =
            java.util.Collections.unmodifiableSet(java.util.EnumSet.range(READ_VILLAGER, DISPATCH_REACTION));

    /** True for a capability only Townstead's public {@code api.v1} can provide. */
    public boolean requiresApi() {
        return !LEGACY.contains(this);
    }

    private static final Map<String, TownsteadCapability> BY_NAME = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(c -> c.name().toLowerCase(Locale.ROOT), Function.identity()));

    /**
     * Accepts the constant name in either case, so a pack may write {@code READ_NEEDS} or
     * {@code read_needs}. An unknown id is a parse error naming the valid set rather than a silently
     * ungated definition -- a capability gate that quietly matched nothing would be worse than absent.
     */
    public static final Codec<TownsteadCapability> CODEC = Codec.STRING.flatXmap(
            raw -> {
                TownsteadCapability capability = BY_NAME.get(raw.toLowerCase(Locale.ROOT));
                return capability != null ? DataResult.success(capability) : DataResult.error(
                        () -> "Unknown Townstead capability '" + raw + "'; expected one of " + BY_NAME.keySet());
            },
            capability -> DataResult.success(capability.name()));
}
