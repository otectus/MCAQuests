package dev.otectus.mcaquests.project.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.TownsteadNames;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * A project phase that finishes when enough of the village can do the job (Townstead spec 5.4).
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_workforce_project",
 *   "professions": ["minecraft:farmer", "minecraft:fisherman"], "minimum_tier": 2, "count": 3 }
 * }</pre>
 *
 * <p>The tier is Townstead's <b>career rank</b> — earned by residents completing work tasks in their trade
 * under a daily XP cap, with the career's own rank names where Townstead has them. It is not the vanilla
 * trading level and not the player's experience, and the project card says so in those words.
 *
 * <h2>Which trades count ({@code profession_policy}, 1.7.0)</h2>
 * <ul>
 *   <li>{@code "listed"} (the default): only the {@code professions} named, each still required to have a
 *       Townstead track that reaches {@code minimum_tier}.</li>
 *   <li>{@code "any_progressive"}: any trade whose Townstead track reaches {@code minimum_tier}. The
 *       {@code professions} list is then only an example shown to the player.</li>
 * </ul>
 *
 * <h2>Which of a resident's careers ({@code career_scope}, 1.8.2)</h2>
 * <ul>
 *   <li>{@code "current"} (the default, and every pack written before 1.8.2): the career a resident
 *       practises now.</li>
 *   <li>{@code "any_acquired"}: any career a resident has acquired or practised, read from its own stored
 *       progress (Townstead 0.8's career profiles). A resident with several qualifying careers still counts
 *       once.</li>
 * </ul>
 *
 * <h2>What the count means ({@code count_mode}, 1.8.2)</h2>
 * <ul>
 *   <li>{@code "high_water"} (the default, and the only behaviour before 1.8.2): the most qualified residents
 *       seen together in one sweep, never going down. A resident who walks out of loaded range has not stopped
 *       being qualified -- but neither are five sweeps that each saw one resident evidence of five.</li>
 *   <li>{@code "current_roster"}: the residents qualified <em>now</em>, by individual evidence. Each resident is
 *       remembered by UUID as last observed, an unloaded one keeps their last observation while MCA still lists
 *       them as a resident, and one who dies or leaves the village stops counting. A rank reached before the
 *       project began counts.</li>
 *   <li>{@code "distinct_trained"}: distinct residents trained <em>during</em> the project -- observed below the
 *       rank after the phase began and later at it. A training achievement is kept even if the resident later
 *       leaves; a resident first seen already at the rank is not counted, because nothing shows when they got
 *       there.</li>
 * </ul>
 *
 * <p>Only loaded residents can be read live. {@code last_known_max_age_days} (default {@code 0}, off) lets a
 * fresh-enough record from Townstead's resident register stand in for an unloaded resident's current career,
 * under the same rule as the wellbeing objectives. What was observed -- who qualified, who is below the rank,
 * whose trade has no such rank, who was not seen -- is kept with the progress so the card can say why.
 */
public record TownsteadWorkforceProjectObjective(List<String> professions, int minimumTier, int count,
                                                 ProfessionPolicy professionPolicy, CareerScope careerScope,
                                                 CountMode countMode, int lastKnownMaxAgeDays)
        implements TownsteadProjectObjective {

    /** Which residents' trades may count. */
    public enum ProfessionPolicy {
        LISTED, ANY_PROGRESSIVE;

        static final Codec<ProfessionPolicy> CODEC = Codec.STRING.flatXmap(raw -> switch (raw.toLowerCase(Locale.ROOT)) {
            case "listed" -> DataResult.success(LISTED);
            case "any_progressive" -> DataResult.success(ANY_PROGRESSIVE);
            default -> DataResult.error(() -> "Unknown profession_policy '" + raw
                    + "'; expected listed or any_progressive");
        }, policy -> DataResult.success(policy.name().toLowerCase(Locale.ROOT)));
    }

    /** Which of a resident's careers may count (1.8.2). */
    public enum CareerScope {
        CURRENT, ANY_ACQUIRED;

        static final Codec<CareerScope> CODEC = Codec.STRING.flatXmap(raw -> switch (raw.toLowerCase(Locale.ROOT)) {
            case "current" -> DataResult.success(CURRENT);
            case "any_acquired" -> DataResult.success(ANY_ACQUIRED);
            default -> DataResult.error(() -> "Unknown career_scope '" + raw + "'; expected current or any_acquired");
        }, scope -> DataResult.success(scope.name().toLowerCase(Locale.ROOT)));
    }

    /** What the count measures (1.8.2). */
    public enum CountMode {
        HIGH_WATER, CURRENT_ROSTER, DISTINCT_TRAINED;

        static final Codec<CountMode> CODEC = Codec.STRING.flatXmap(raw -> switch (raw.toLowerCase(Locale.ROOT)) {
            case "high_water" -> DataResult.success(HIGH_WATER);
            case "current_roster" -> DataResult.success(CURRENT_ROSTER);
            case "distinct_trained" -> DataResult.success(DISTINCT_TRAINED);
            default -> DataResult.error(() -> "Unknown count_mode '" + raw
                    + "'; expected high_water, current_roster or distinct_trained");
        }, mode -> DataResult.success(mode.name().toLowerCase(Locale.ROOT)));
    }

    static final String K_OBSERVED = "workforce_observed";
    static final String K_BELOW = "workforce_below_tier";
    static final String K_NO_TRACK = "workforce_no_track";
    static final String K_TRADES = "workforce_qualifying_trades";
    /** 1.8.2: per-resident evidence, keyed by UUID; see {@link Evidence}. */
    static final String K_EVIDENCE = "workforce_evidence";
    /** 1.8.2: residents on MCA's roll that the last sweep could not observe at all. */
    static final String K_UNOBSERVED = "workforce_unobserved";
    /** 1.8.2: residents whose ranks were taken when the phase began, for {@code distinct_trained}. */
    static final String K_BASELINE = "workforce_baseline";
    /** Most residents remembered; the oldest observations are dropped first. */
    static final int MAX_EVIDENCE = 256;
    /** Names a card lists in one line before saying "and N more". */
    static final int NAMES_SHOWN = 6;
    public static final MapCodec<TownsteadWorkforceProjectObjective> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    Codec.STRING.listOf().fieldOf("professions")
                            .forGetter(TownsteadWorkforceProjectObjective::professions),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "minimum_tier", 1)
                            .forGetter(TownsteadWorkforceProjectObjective::minimumTier),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1)
                            .forGetter(TownsteadWorkforceProjectObjective::count),
                    StrictCodecs.strictOptional(ProfessionPolicy.CODEC, "profession_policy", ProfessionPolicy.LISTED)
                            .forGetter(TownsteadWorkforceProjectObjective::professionPolicy),
                    StrictCodecs.strictOptional(CareerScope.CODEC, "career_scope", CareerScope.CURRENT)
                            .forGetter(TownsteadWorkforceProjectObjective::careerScope),
                    StrictCodecs.strictOptional(CountMode.CODEC, "count_mode", CountMode.HIGH_WATER)
                            .forGetter(TownsteadWorkforceProjectObjective::countMode),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "last_known_max_age_days", 0)
                            .forGetter(TownsteadWorkforceProjectObjective::lastKnownMaxAgeDays)
            ).apply(instance, TownsteadWorkforceProjectObjective::new));

    public TownsteadWorkforceProjectObjective {
        professions = List.copyOf(professions);
        professionPolicy = professionPolicy == null ? ProfessionPolicy.LISTED : professionPolicy;
        careerScope = careerScope == null ? CareerScope.CURRENT : careerScope;
        countMode = countMode == null ? CountMode.HIGH_WATER : countMode;
    }

    /** The 1.7.0 shape: current careers, high-water count. */
    public TownsteadWorkforceProjectObjective(List<String> professions, int minimumTier, int count,
                                              ProfessionPolicy professionPolicy) {
        this(professions, minimumTier, count, professionPolicy, CareerScope.CURRENT, CountMode.HIGH_WATER, 0);
    }

    /** The pre-1.7.0 shape: listed professions only. */
    public TownsteadWorkforceProjectObjective(List<String> professions, int minimumTier, int count) {
        this(professions, minimumTier, count, ProfessionPolicy.LISTED);
    }

    @Override
    public ProjectObjectiveType<?> type() {
        return ProjectObjectiveTypes.TOWNSTEAD_WORKFORCE;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        // Reading acquired careers needs the career profiles Townstead 0.8 publishes.
        return careerScope == CareerScope.ANY_ACQUIRED
                ? Set.of(TownsteadCapability.READ_PROFESSION, TownsteadCapability.READ_PROFESSION_SPEC,
                        TownsteadCapability.READ_CAREERS)
                : Set.of(TownsteadCapability.READ_PROFESSION, TownsteadCapability.READ_PROFESSION_SPEC);
    }

    /** Careers only advance while Townstead's careers system runs in this world (1.8.2). */
    @Override
    public Set<String> requiredSystems() {
        return Set.of(dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.CAREERS);
    }

    @Override
    public void validate(net.minecraft.resources.ResourceLocation projectId, String phaseKey, int index,
                         List<String> errors) {
        if (professionPolicy == ProfessionPolicy.LISTED && professions.isEmpty()) {
            errors.add("Project '" + projectId + "': phase '" + phaseKey + "' objective[" + index
                    + "] townstead_workforce_project must list at least one profession when "
                    + "profession_policy is 'listed'.");
        }
    }

    @Override
    public boolean isAvailable(ServerLevel level, ProjectState state) {
        return TownsteadProjectObjective.super.isAvailable(level, state)
                && (professionPolicy != ProfessionPolicy.LISTED || !professions.isEmpty());
    }

    @Override
    public int required() {
        return count;
    }

    /** One resident as last observed (1.8.2). */
    record Evidence(UUID uuid, String name, String career, int tier, boolean qualified, boolean seenBelow,
                    boolean trained, long seenAt) {

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("uuid", uuid);
            tag.putString("name", name);
            tag.putString("career", career);
            tag.putInt("tier", tier);
            tag.putBoolean("qualified", qualified);
            tag.putBoolean("below", seenBelow);
            tag.putBoolean("trained", trained);
            tag.putLong("seen", seenAt);
            return tag;
        }

        static Evidence load(CompoundTag tag) {
            return new Evidence(tag.getUUID("uuid"), tag.getString("name"), tag.getString("career"), tag.getInt("tier"),
                    tag.getBoolean("qualified"), tag.getBoolean("below"), tag.getBoolean("trained"), tag.getLong("seen"));
        }
    }

    /** One resident's best qualifying reading this sweep; {@code career} empty when nothing qualifies or is eligible. */
    private record Observation(String career, int tier, boolean qualified, boolean eligible, boolean noTrack) {
    }

    /**
     * Takes the ranks the residents hold as the phase opens, so {@code distinct_trained} can tell training done
     * during the project from training that came with the village. Unloaded residents are simply absent from
     * it: no rank is invented for them.
     */
    @Override
    public void onPhaseEntered(MinecraftServer server, ServerLevel level, ProjectDefinition definition,
                               ProjectState state, int objectiveIndex, SharedObjectiveProgress progress) {
        if (countMode != CountMode.DISTINCT_TRAINED || state.villageId().isEmpty()
                || progress.extra().contains(K_BASELINE)) {
            return;
        }
        TownsteadEvaluation evaluation = new TownsteadEvaluation();
        CompoundTag baseline = new CompoundTag();
        for (Entity resident : McaCompat.loadedVillageResidents(level, state.villageId().getAsInt())) {
            Observation seen = observe(resident, evaluation);
            if (seen != null && seen.eligible()) {
                baseline.putBoolean(resident.getUUID().toString(), seen.qualified());
            }
        }
        progress.extra().put(K_BASELINE, baseline);
    }

    @Override
    public boolean poll(MinecraftServer server, ServerLevel level, ProjectDefinition definition,
                        ProjectState state, SharedObjectiveProgress progress) {
        OptionalInt village = state.villageId();
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (village.isEmpty() || !bridge.has(TownsteadCapability.READ_PROFESSION)
                || !bridge.has(TownsteadCapability.READ_PROFESSION_SPEC)
                || !level.dimension().location().equals(state.anchorDimension())) {
            // Without the track registry we cannot tell a real tier from an unreachable one, so the
            // phase waits rather than counting residents it may be lying about. The village is a world and
            // an id together: never judged from another world's village with the same number.
            return false;
        }
        TownsteadEvaluation evaluation = new TownsteadEvaluation();
        Tally tally = new Tally();
        long now = level.getGameTime();
        Map<UUID, Evidence> evidence = loadEvidence(progress.extra());
        CompoundTag baseline = progress.extra().getCompound(K_BASELINE);
        Set<UUID> roll = McaCompat.villageResidentUuids(level, village.getAsInt());
        Set<UUID> observed = new HashSet<>();
        for (Entity resident : McaCompat.loadedVillageResidents(level, village.getAsInt())) {
            if (!observed.add(resident.getUUID())) {
                continue;
            }
            Observation seen = observe(resident, evaluation);
            if (seen == null) {
                observed.remove(resident.getUUID()); // unreadable: missing, not observed
                continue;
            }
            tally.observed++;
            record(tally, evidence, baseline, resident.getUUID(), McaCompat.getVillagerDisplayName(resident).getString(),
                    seen, now);
        }
        // Unloaded residents, from Townstead's register, when the definition accepts records that old.
        if (lastKnownMaxAgeDays > 0 && careerScope == CareerScope.CURRENT) {
            long worldDay = evaluation.calendar(server).map(c -> c.worldDay()).orElse(-1L);
            int consulted = 0;
            for (UUID uuid : roll) {
                if (observed.contains(uuid) || worldDay < 0 || consulted >= 256) {
                    continue;
                }
                consulted++;
                var recorded = bridge.lastKnownResident(server, uuid).orElse(null);
                if (recorded == null || recorded.loaded() || !dev.otectus.mcaquests.quest.objective.TownsteadResidentEvidence
                        .acceptable(recorded, state.anchorDimension(), village.getAsInt(), worldDay, lastKnownMaxAgeDays)) {
                    continue;
                }
                observed.add(uuid);
                tally.observed++;
                record(tally, evidence, baseline, uuid, recorded.name(),
                        judge(TownsteadCareersBridge.trade(recorded.professionId()), recorded.professionTier(),
                                evaluation), now);
            }
        }
        // Dead residents and residents who left stop counting toward the current roster.
        Set<UUID> departed = new HashSet<>();
        for (UUID uuid : evidence.keySet()) {
            if (!roll.contains(uuid)) {
                departed.add(uuid);
            }
        }
        int unobserved = 0;
        for (UUID uuid : roll) {
            if (!observed.contains(uuid)) {
                unobserved++;
            }
        }
        tally.unobserved = unobserved;
        tally.record(progress.extra());
        saveEvidence(progress.extra(), evidence);

        int next = switch (countMode) {
            case HIGH_WATER -> Math.max(progress.count(), tally.qualified);
            case CURRENT_ROSTER -> (int) evidence.values().stream()
                    .filter(e -> e.qualified() && !departed.contains(e.uuid())).count();
            case DISTINCT_TRAINED -> (int) evidence.values().stream().filter(Evidence::trained).count();
        };
        next = Math.min(count, next);
        if (next == progress.count()) {
            return false;
        }
        if (countMode == CountMode.HIGH_WATER && next < progress.count()) {
            return false; // a villager who wandered out of range has not stopped being a farmer
        }
        progress.setCount(next);
        return true;
    }

    /** Folds one resident's observation into the tally and their evidence. */
    private void record(Tally tally, Map<UUID, Evidence> evidence, CompoundTag baseline, UUID uuid, String name,
                        Observation seen, long now) {
        if (seen.noTrack()) {
            tally.noTrack++;
        }
        if (!seen.eligible()) {
            return;
        }
        tally.trades.add(seen.career());
        Evidence before = evidence.get(uuid);
        boolean seenBelow = (before != null && before.seenBelow()) || !seen.qualified()
                || (baseline.contains(uuid.toString()) && !baseline.getBoolean(uuid.toString()));
        boolean trained = (before != null && before.trained()) || (seen.qualified() && seenBelow);
        if (seen.qualified()) {
            tally.qualified++;
        } else {
            tally.below++;
        }
        evidence.put(uuid, new Evidence(uuid, name, seen.career(), seen.tier(), seen.qualified(), seenBelow, trained, now));
    }

    /**
     * One resident's best qualifying career this sweep, or {@code null} when the resident cannot be read at all.
     * Counted once whatever the number of careers: the first qualifying one wins, otherwise the highest-ranked
     * eligible one is reported as "below".
     */
    @javax.annotation.Nullable
    private Observation observe(Entity resident, TownsteadEvaluation evaluation) {
        TownsteadVillagerView view = evaluation.villager(resident).orElse(null);
        if (view == null) {
            return null;
        }
        if (careerScope == CareerScope.CURRENT) {
            // The jobless practise no career, however Townstead spells that (minecraft:none on 0.8).
            return judge(TownsteadCareersBridge.trade(view.professionId()), view.professionLevel(), evaluation);
        }
        // Any acquired career, each read from its own stored progress.
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        Set<String> careers = new LinkedHashSet<>();
        bridge.career(resident).ifPresent(profile -> {
            profile.primaryVocation().ifPresent(careers::add);
            careers.addAll(profile.acquiredCareers());
            careers.addAll(profile.careerHistory());
        });
        String practised = TownsteadCareersBridge.trade(view.professionId());
        if (!practised.isEmpty()) {
            careers.add(practised);
        }
        Observation best = new Observation("", 0, false, false, false);
        for (String career : careers) {
            int tier = bridge.careerProgress(resident, career).map(p -> p.tier()).orElse(0);
            Observation seen = judge(TownsteadCareersBridge.trade(career), tier, evaluation);
            if (seen.qualified()) {
                return seen;
            }
            if (seen.eligible() && (!best.eligible() || seen.tier() > best.tier())) {
                best = seen;
            } else if (!best.eligible() && seen.noTrack()) {
                best = seen;
            }
        }
        return best;
    }

    /** Whether one career at one rank counts, is below, or has no track that reaches the rank. */
    private Observation judge(String career, int tier, TownsteadEvaluation evaluation) {
        if (career.isEmpty() || !eligibleTrade(career)) {
            return new Observation("", 0, false, false, false);
        }
        if (!evaluation.professionTrack(career).supportsTier(minimumTier)) {
            return new Observation(career, tier, false, false, true);
        }
        return new Observation(career, tier, tier >= minimumTier, true, false);
    }

    /** Whether this trade is one the definition lets count, before asking about its track. */
    boolean eligibleTrade(String professionId) {
        return professionPolicy == ProfessionPolicy.ANY_PROGRESSIVE || listed(professionId);
    }

    private boolean listed(String professionId) {
        for (String wanted : professions) {
            if (TownsteadCareersBridge.same(professionId, wanted)) {
                return true;
            }
        }
        return false;
    }

    private static Map<UUID, Evidence> loadEvidence(CompoundTag extra) {
        Map<UUID, Evidence> out = new LinkedHashMap<>();
        ListTag list = extra.getList(K_EVIDENCE, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            if (tag.hasUUID("uuid")) {
                Evidence entry = Evidence.load(tag);
                out.put(entry.uuid(), entry);
            }
        }
        return out;
    }

    private static void saveEvidence(CompoundTag extra, Map<UUID, Evidence> evidence) {
        List<Evidence> entries = new ArrayList<>(evidence.values());
        // Training achievements are kept before anything else; the oldest observations go first.
        entries.sort(Comparator.comparing(Evidence::trained).reversed().thenComparing(Comparator.comparingLong(Evidence::seenAt).reversed()));
        ListTag list = new ListTag();
        for (int i = 0; i < entries.size() && i < MAX_EVIDENCE; i++) {
            list.add(entries.get(i).save());
        }
        extra.put(K_EVIDENCE, list);
    }

    /** One sweep's observation of the residents. */
    private static final class Tally {
        int observed;
        int qualified;
        int below;
        int noTrack;
        int unobserved;
        final Set<String> trades = new TreeSet<>();

        void record(CompoundTag extra) {
            extra.putInt(K_OBSERVED, observed);
            extra.putInt(K_BELOW, below);
            extra.putInt(K_NO_TRACK, noTrack);
            extra.putInt(K_UNOBSERVED, unobserved);
            ListTag list = new ListTag();
            trades.forEach(trade -> list.add(StringTag.valueOf(trade)));
            extra.put(K_TRADES, list);
        }
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.project.objective.townstead_workforce_tier",
                count, minimumTier, Component.translatable("townstead.profession.level." + minimumTier));
    }

    @Override
    public ProjectObjectiveStatus status(ProjectObjectiveContext context) {
        ProjectObjectiveStatus base = TownsteadProjectObjective.super.status(context);
        if (base != ProjectObjectiveStatus.IN_PROGRESS) {
            return base;
        }
        // Nothing could be seen: not a failure, just not observed yet.
        return context.progress().extra().contains(K_OBSERVED) && context.progress().extra().getInt(K_OBSERVED) == 0
                ? ProjectObjectiveStatus.UNOBSERVED : base;
    }

    @Override
    public List<Component> explain(ProjectObjectiveContext context) {
        List<Component> lines = new ArrayList<>(blockerLines());
        Component tierName = Component.translatable("townstead.profession.level." + minimumTier);
        Component village = context.state() != null && context.level() != null && context.state().villageId().isPresent()
                ? McaCompat.villageName(context.level(), context.state().villageId().getAsInt())
                        .<Component>map(Component::literal)
                        .orElseGet(() -> Component.translatable("mcaquests.project.help.this_village"))
                : Component.translatable("mcaquests.project.help.this_village");
        lines.add(Component.translatable("mcaquests.project.help.workforce.rule", count, village, minimumTier, tierName));
        lines.add(Component.translatable("mcaquests.project.help.workforce.not_vanilla"));
        if (professionPolicy == ProfessionPolicy.LISTED) {
            lines.add(Component.translatable("mcaquests.project.help.workforce.listed", tradeList(professions)));
        } else {
            lines.add(Component.translatable("mcaquests.project.help.workforce.any", minimumTier));
        }
        if (careerScope == CareerScope.ANY_ACQUIRED) {
            lines.add(Component.translatable("mcaquests.project.help.workforce.any_acquired"));
        }
        lines.add(Component.translatable("mcaquests.project.help.workforce.mode."
                + countMode.name().toLowerCase(Locale.ROOT)));
        CompoundTag extra = context.progress().extra();
        if (extra.contains(K_OBSERVED)) {
            ListTag trades = extra.getList(K_TRADES, Tag.TAG_STRING);
            List<String> seen = new ArrayList<>();
            for (int i = 0; i < trades.size(); i++) {
                seen.add(trades.getString(i));
            }
            lines.add(Component.translatable("mcaquests.project.help.workforce.observed",
                    extra.getInt(K_OBSERVED), context.progress().count(), extra.getInt(K_BELOW)));
            Map<UUID, Evidence> evidence = loadEvidence(extra);
            List<String> qualified = evidence.values().stream()
                    .filter(e -> countMode == CountMode.DISTINCT_TRAINED ? e.trained() : e.qualified())
                    .map(e -> e.name() + " (" + TownsteadNames.profession(e.career()).getString() + ", " + e.tier() + ")")
                    .toList();
            List<String> below = evidence.values().stream().filter(e -> !e.qualified())
                    .map(e -> e.name() + " (" + TownsteadNames.profession(e.career()).getString() + ", " + e.tier() + ")")
                    .toList();
            if (!qualified.isEmpty()) {
                lines.add(Component.translatable("mcaquests.project.help.workforce.qualified_names", names(qualified)));
            }
            if (!below.isEmpty()) {
                lines.add(Component.translatable("mcaquests.project.help.workforce.below_names", names(below)));
            }
            if (!seen.isEmpty()) {
                lines.add(Component.translatable("mcaquests.project.help.workforce.trades_seen", tradeList(seen)));
            }
            if (extra.getInt(K_NO_TRACK) > 0) {
                lines.add(Component.translatable("mcaquests.project.help.workforce.no_track",
                        extra.getInt(K_NO_TRACK), minimumTier));
            }
            if (extra.getInt(K_UNOBSERVED) > 0) {
                lines.add(Component.translatable("mcaquests.project.help.workforce.unobserved",
                        extra.getInt(K_UNOBSERVED)));
            }
        } else {
            lines.add(Component.translatable("mcaquests.project.help.workforce.not_observed"));
        }
        lines.add(Component.translatable("mcaquests.project.help.workforce.how"));
        lines.add(Component.translatable("mcaquests.project.help.workforce.assign"));
        return lines;
    }

    /** A bounded, comma-separated list of names: "Ada (Farmer, 3), Bo (Baker, 2) and 4 more". */
    private static Component names(List<String> names) {
        String shown = String.join(", ", names.subList(0, Math.min(NAMES_SHOWN, names.size())));
        return names.size() > NAMES_SHOWN
                ? Component.translatable("mcaquests.project.help.workforce.and_more", shown, names.size() - NAMES_SHOWN)
                : Component.literal(shown);
    }

    private static Component tradeList(List<String> ids) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                out.append(Component.literal(", "));
            }
            out.append(TownsteadNames.profession(ids.get(i)));
        }
        return out;
    }

    /** {@code quest.TownsteadCareers}, reached from the project package under a shorter name. */
    private static final class TownsteadCareersBridge {
        static boolean same(String a, String b) {
            return dev.otectus.mcaquests.quest.TownsteadCareers.same(a, b);
        }

        static String trade(String professionId) {
            return dev.otectus.mcaquests.quest.TownsteadCareers.trade(professionId);
        }
    }
}
