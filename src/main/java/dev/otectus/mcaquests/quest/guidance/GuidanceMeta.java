package dev.otectus.mcaquests.quest.guidance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.QuestText;
import dev.otectus.mcaquests.quest.target.SourceHint;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * A pack author's guidance for a quest or a project phase (1.9.0): stable objective keys, hints,
 * suggested sources, how much may be revealed, and the order to recommend the objectives in.
 *
 * <pre>{@code
 * "guidance": {
 *   "schema_version": 1,
 *   "objectives": [
 *     { "objective": 1, "key": "defeat_blazes",
 *       "sources": [ { "key": "fortress", "provider": "mcaquests:source_hint", "role": "suggested_source",
 *                      "source": { "dimension": "minecraft:the_nether", "structure": "minecraft:fortress" } } ],
 *       "hints": [ { "translate": "mcaquests.guide.nether_relay.blazes" } ],
 *       "reveal": "standard" }
 *   ],
 *   "navigation_order": ["enter_nether", "defeat_blazes", "deliver_rods"]
 * }
 * }</pre>
 *
 * <p><b>It sits beside the objectives, never inside one.</b> A quest's drift fingerprint is taken from
 * each objective's own encoding, so anything added to an objective codec would pause every accepted
 * copy of that quest on upgrade. This block is outside every objective, and adding, editing or
 * removing it never moves a fingerprint.
 *
 * <p><b>It never changes what counts.</b> {@code navigation_order} is the order guidance recommends
 * the objectives in. Credit stays parallel: an objective later in the order still counts the moment
 * its own rule is met. A source is a suggestion for where to look and never a required place.
 *
 * @param schemaVersion the version of this block; a version this build does not read is refused with
 *                      a message rather than half-understood
 * @param objectives    guidance for individual objectives, each bound to an objective by index
 * @param navigationOrder objective keys in the order to recommend them; empty for the mod's own rule
 */
public record GuidanceMeta(int schemaVersion, List<Entry> objectives, List<String> navigationOrder) {

    /** The only schema version this build reads. */
    public static final int SCHEMA_VERSION = 1;
    /** The provider id of the one source kind this version defines. */
    public static final ResourceLocation SOURCE_HINT = ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "source_hint");
    public static final int MAX_HINTS = 4;
    public static final int MAX_SOURCES = 4;
    public static final int MAX_KEY_LENGTH = 48;

    public static final GuidanceMeta NONE = new GuidanceMeta(SCHEMA_VERSION, List.of(), List.of());

    /**
     * How much of an objective's place guidance may show.
     *
     * <p>The pack's choice, capped by the server's {@code guidanceMostExplicitReveal}: a server can make
     * every quest less explicit, and a client preset can never make one more explicit, because what is
     * withheld is not sent.
     */
    public enum Reveal {
        /** The place the mod resolves, as precisely as it is known. */
        STANDARD,
        /** A coarse region only: the place rounded to a wide grid and marked as an area to search. */
        REGION,
        /** No place at all. The hints are the guidance; finding it is the task. */
        WITHHELD;

        public static final Codec<Reveal> CODEC = Codec.STRING.comapFlatMap(name -> {
            for (Reveal reveal : values()) {
                if (reveal.id().equals(name)) {
                    return DataResult.success(reveal);
                }
            }
            return DataResult.error(() -> "unknown guidance reveal '" + name
                    + "' (expected standard, region or withheld)");
        }, Reveal::id);

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The less explicit of the two: what a pack asked for, under what the server allows. */
        public Reveal cappedBy(Reveal most) {
            return ordinal() >= most.ordinal() ? this : most;
        }
    }

    /** What a source is to the objective. One role exists; any other is refused when the pack loads. */
    public enum Role {
        /** A place the goods or creatures may be found. Never a requirement. */
        SUGGESTED_SOURCE;

        public static final Codec<Role> CODEC = Codec.STRING.comapFlatMap(name ->
                "suggested_source".equals(name) ? DataResult.success(SUGGESTED_SOURCE)
                        : DataResult.error(() -> "unsupported guidance source role '" + name
                                + "' (a source can only be a suggested_source; a required place belongs "
                                + "in the objective itself)"), role -> "suggested_source");
    }

    /**
     * One acquisition suggestion.
     *
     * @param key      stable within the objective, so a player's choice of source survives a reload
     * @param provider what resolves it; only {@code mcaquests:source_hint} exists
     */
    public record Source(String key, ResourceLocation provider, Role role, SourceHint source) {

        public static final Codec<Source> CODEC = RecordCodecBuilder.<Source>create(instance -> instance.group(
                Codec.STRING.fieldOf("key").forGetter(Source::key),
                StrictCodecs.strictOptional(ResourceLocation.CODEC, "provider", SOURCE_HINT).forGetter(Source::provider),
                StrictCodecs.strictOptional(Role.CODEC, "role", Role.SUGGESTED_SOURCE).forGetter(Source::role),
                SourceHint.CODEC.fieldOf("source").forGetter(Source::source)
        ).apply(instance, Source::new)).comapFlatMap(source -> SOURCE_HINT.equals(source.provider())
                ? DataResult.success(source)
                : DataResult.error(() -> "unsupported guidance source provider '" + source.provider()
                        + "' (this build provides " + SOURCE_HINT + ")"), source -> source);
    }

    /**
     * Guidance for one objective.
     *
     * @param objective the objective's zero-based index in the quest or phase as written
     * @param key       a stable name for it, unique within the quest or phase, chosen by the author and
     *                  never derived from a translated label
     */
    public record Entry(int objective, String key, List<QuestText> hints, List<Source> sources, Reveal reveal) {

        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("objective").forGetter(Entry::objective),
                Codec.STRING.fieldOf("key").forGetter(Entry::key),
                StrictCodecs.strictOptional(QuestText.CODEC.listOf(), "hints", List.of()).forGetter(Entry::hints),
                StrictCodecs.strictOptional(Source.CODEC.listOf(), "sources", List.of()).forGetter(Entry::sources),
                StrictCodecs.strictOptional(Reveal.CODEC, "reveal", Reveal.STANDARD).forGetter(Entry::reveal)
        ).apply(instance, Entry::new));
    }

    public static final Codec<GuidanceMeta> CODEC = RecordCodecBuilder.<GuidanceMeta>create(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.INT, "schema_version", SCHEMA_VERSION).forGetter(GuidanceMeta::schemaVersion),
            StrictCodecs.strictOptional(Entry.CODEC.listOf(), "objectives", List.of()).forGetter(GuidanceMeta::objectives),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "navigation_order", List.of())
                    .forGetter(GuidanceMeta::navigationOrder)
    ).apply(instance, GuidanceMeta::new)).comapFlatMap(meta -> meta.schemaVersion() == SCHEMA_VERSION
            ? DataResult.success(meta)
            : DataResult.error(() -> "unsupported guidance schema_version " + meta.schemaVersion()
                    + " (this build reads " + SCHEMA_VERSION + ")"), meta -> meta);

    /**
     * The {@code guidance} field as a definition reads it: a block that does not parse is dropped with
     * one warning in the log, and the definition loads without it (1.9.0).
     *
     * <p>Guidance never changes what counts, so a mistake in it is never a reason to refuse a quest a
     * server would otherwise run: the quest loads, with the mod's own guidance in place of the author's.
     */
    public static com.mojang.serialization.MapCodec<java.util.Optional<GuidanceMeta>> lenientField(String name) {
        return com.mojang.serialization.Codec.PASSTHROUGH.optionalFieldOf(name).xmap(
                raw -> raw.flatMap(dynamic -> {
                    var parsed = CODEC.parse(dynamic);
                    if (parsed.error().isPresent()) {
                        dev.otectus.mcaquests.McaQuests.LOGGER.warn("[MCA: Quests] Ignoring a guidance block that "
                                + "does not parse ({}); the definition loads with the built-in guidance.",
                                parsed.error().get().message());
                        return java.util.Optional.empty();
                    }
                    return parsed.result();
                }),
                meta -> meta.map(value -> new com.mojang.serialization.Dynamic<>(
                        com.mojang.serialization.JsonOps.INSTANCE,
                        CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, value)
                                .result().orElse(new com.google.gson.JsonObject()))));
    }

    public boolean isEmpty() {
        return objectives.isEmpty() && navigationOrder.isEmpty();
    }

    /** The authored guidance for the objective at {@code index}, if any. */
    public Optional<Entry> forObjective(int index) {
        for (Entry entry : objectives) {
            if (entry.objective() == index) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    /** The index of the objective an authored key names, or -1. */
    public int indexOfKey(String key) {
        for (Entry entry : objectives) {
            if (entry.key().equals(key)) {
                return entry.objective();
            }
        }
        return -1;
    }

    /**
     * Checks this block against the objectives it sits beside.
     *
     * <p>{@code errors} are mistakes that would bind guidance to the wrong objective or to none: they
     * are reported like any other definition error. {@code warnings} are about quality and never stop
     * a pack loading: a third-party quest with no guidance block at all is not a defect.
     *
     * @param prefix         how to name the definition in a message
     * @param objectiveCount how many objectives the quest or phase has
     */
    public void validate(String prefix, int objectiveCount, List<String> errors, List<String> warnings) {
        Set<String> keys = new HashSet<>();
        Set<Integer> indices = new HashSet<>();
        for (Entry entry : objectives) {
            String where = prefix + " guidance objective " + entry.objective();
            if (entry.objective() >= objectiveCount) {
                errors.add(where + " does not exist (the definition has " + objectiveCount + " objective(s)).");
            }
            if (!indices.add(entry.objective())) {
                errors.add(where + " is described twice.");
            }
            if (entry.key().isBlank() || entry.key().length() > MAX_KEY_LENGTH
                    || !entry.key().chars().allMatch(c -> c == '_' || c == '-' || c == '.'
                    || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) {
                errors.add(where + " key '" + entry.key() + "' must be 1-" + MAX_KEY_LENGTH
                        + " characters of a-z, 0-9, '_', '-' or '.'.");
            } else if (!keys.add(entry.key())) {
                errors.add(where + " key '" + entry.key() + "' is used more than once.");
            }
            if (entry.hints().size() > MAX_HINTS) {
                errors.add(where + " has " + entry.hints().size() + " hints; at most " + MAX_HINTS + " are shown.");
            }
            if (entry.sources().size() > MAX_SOURCES) {
                errors.add(where + " has " + entry.sources().size() + " sources; at most " + MAX_SOURCES + " are used.");
            }
            Set<String> sourceKeys = new HashSet<>();
            for (Source source : entry.sources()) {
                if (source.key().isBlank() || !sourceKeys.add(source.key())) {
                    errors.add(where + " source key '" + source.key() + "' is blank or used more than once.");
                }
                source.source().validate(where + " source '" + source.key() + "'", errors);
            }
            if (entry.hints().isEmpty() && entry.sources().isEmpty() && entry.reveal() == Reveal.STANDARD) {
                warnings.add(where + " ('" + entry.key() + "') names the objective and adds no hint or "
                        + "source; that is fine for a key, but it is not guidance.");
            }
            if (entry.reveal() == Reveal.WITHHELD && entry.hints().isEmpty()) {
                errors.add(where + " withholds its place and gives no hint, which leaves the player "
                        + "nothing to go on. Add a hint, or reveal a region.");
            }
            for (QuestText hint : entry.hints()) {
                if (hint.text().isEmpty() && hint.translate().isEmpty()) {
                    errors.add(where + " has an empty hint.");
                }
            }
        }
        Set<String> ordered = new HashSet<>();
        for (String key : navigationOrder) {
            if (!keys.contains(key)) {
                errors.add(prefix + " guidance navigation_order names '" + key
                        + "', which is not the key of any guidance objective.");
            }
            if (!ordered.add(key)) {
                errors.add(prefix + " guidance navigation_order lists '" + key + "' more than once.");
            }
        }
    }
}
