package dev.otectus.mcaquests.quest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.data.BuiltinPack;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reviewed upgrades for bundled quests a player may already be holding when this mod's own content
 * changes shape (1.8.0).
 *
 * <p>1.8.0 corrects requests that asked the player to hand goods over but were authored as possession
 * ({@code obtain_item}) or as an activity alone ({@code craft_item}, {@code fish_item}). The new files fix
 * new offers; a copy accepted under 1.7.1 still carries the 1.7.1 objective fingerprints, and
 * {@link QuestDrift} would pause it as "definition changed" the first time it was read. Pausing is the
 * right answer to an edit nobody reviewed. These edits were reviewed, so each one is listed here with the
 * exact objective it replaces and the exact objective it becomes, and a held copy is upgraded in place
 * only when it matches that listing:
 *
 * <ul>
 *   <li>the quest's loaded definition came from this mod's own jar or embedded compat pack — a datapack
 *       that overrides the same id keeps its own meaning, however it is spelled;</li>
 *   <li>the loaded definition is the shape 1.8.0 ships at every listed position; and</li>
 *   <li>the copy was accepted with the shape 1.7.1 shipped — the listed old objective at every replaced
 *       or removed position, and the current one everywhere else.</li>
 * </ul>
 *
 * <p>A replaced position starts again from a clean, current-schema delivery ledger with nothing paid:
 * carrying the goods made a possession objective true, but it was never a payment. An appended hand-in
 * starts unpaid on a fresh position, so stale trailing progress cannot leak into it. A removed position
 * is dropped and every later objective's progress moves up one place with it: two requests asked to see
 * the materials of something they also had the player craft, and possession is checked live at turn-in,
 * so the craft used up what the other line still wanted to see. Everything else the
 * copy holds — its identity, giver, bindings, clock, frozen template values and rewards, and every other
 * objective's progress and deposits — is untouched. Each fingerprint is derived through the real codec
 * from the JSON listed below rather than written down as a hash, and a copy that matches nothing listed
 * keeps the ordinary drift protection, with one log line saying why.
 *
 * <p>Runs from {@link ActiveQuest#resolve}, which every reader passes through before it can read progress,
 * pause the copy or take goods for it — once per catalogue generation per copy, and a single map lookup
 * for any quest not listed here. A copy that was upgraded is marked, so the upgrade happens once.
 */
public final class BundledObjectiveMigrations {

    /** The mark an upgraded copy carries ({@link ActiveQuest#contentMigrations()}). */
    public static final String ITEM_HAND_INS_1_8_0 = "1.8.0/item-hand-ins";

    private BundledObjectiveMigrations() {
    }

    /** One reviewed position: the objective 1.7.1 shipped there and the one 1.8.0 ships instead. */
    public record Replacement(int index, String before, String after) {
    }

    /**
     * One reviewed position 1.8.0 no longer has: the objective 1.7.1 shipped there. Every objective after
     * it moves up one place and keeps its progress.
     */
    public record Removal(int index, String before) {
    }

    /**
     * One bundled quest's reviewed change.
     *
     * @param shipped171 how many objectives 1.7.1 shipped, so positions from there on are 1.8.0 appends
     * @param appended   the objectives 1.8.0 appends, as JSON; {@code null} for a template quest, whose
     *                   appended hand-in is checked structurally because its item is a frozen value
     * @param removals   the positions 1.8.0 removes; an entry that removes neither replaces nor appends
     */
    public record Entry(ResourceLocation questId, int shipped171, List<Replacement> replacements,
                 @Nullable List<String> appended, int appendCount, List<Removal> removals) {

        public boolean appends() {
            return appendCount > 0;
        }

        public boolean removes() {
            return !removals.isEmpty();
        }

        /** How many objectives the 1.8.0 definition has. */
        public int shipped180() {
            return shipped171 - removals.size() + appendCount;
        }
    }

    private static final Map<ResourceLocation, Entry> ENTRIES = new LinkedHashMap<>();
    private static final String BERRY_BUSH = "{\"block\":\"minecraft:sweet_berry_bush\"}";
    private static final String FORTRESS = "{\"structure\":\"minecraft:fortress\"}";
    private static final String ANCIENT_CITY = "{\"structure\":\"minecraft:ancient_city\"}";

    static {
        // 5.1: a request for goods authored as possession, now a consuming item_delivery of the same goods.
        replace("armorer_coal_for_winter", 0, obtain("minecraft:coal", 24, null), deliver("minecraft:coal", 24, null));
        replace("butcher_fresh_cuts", 0, obtain("minecraft:beef", 12, null), deliver("minecraft:beef", 12, null));
        replace("jobless_friendship_1_errand", 0, obtain("minecraft:apple", 6, null),
                deliver("minecraft:apple", 6, null));
        replace("jobless_friendship_2b_understanding", 0, obtain("minecraft:sweet_berries", 4, BERRY_BUSH),
                deliver("minecraft:sweet_berries", 4, BERRY_BUSH));
        replace("librarian_knowledge_1_ink", 0, obtain("minecraft:ink_sac", 4, null),
                deliver("minecraft:ink_sac", 4, null));
        replace("librarian_knowledge_2_lost_book", 0, obtain("minecraft:book", 3, null),
                deliver("minecraft:book", 3, null));
        replace("farmer_sow_before_the_rain", 0, obtain("minecraft:wheat_seeds", 16, null),
                deliver("minecraft:wheat_seeds", 16, null));
        replace("fisherman_a_taste_of_the_sea", 0, obtain("minecraft:pufferfish", 2, null),
                deliver("minecraft:pufferfish", 2, null));
        replace("leatherworker_rabbit_run", 0, obtain("minecraft:rabbit_hide", 6, null),
                deliver("minecraft:rabbit_hide", 6, null));
        replace("librarian_ink_and_quill", 0, obtain("minecraft:ink_sac", 4, null),
                deliver("minecraft:ink_sac", 4, null));
        replace("mason_clay_works", 0, obtain("minecraft:clay_ball", 16, null), deliver("minecraft:clay_ball", 16, null));
        replace("honored_envoy", 0, obtain("minecraft:paper", 8, null), deliver("minecraft:paper", 8, null));
        replace("shepherd_spin_a_yarn", 0, obtain("minecraft:string", 16, null), deliver("minecraft:string", 16, null));
        replace("unemployed_berry_picking", 0, obtain("minecraft:sweet_berries", 12, BERRY_BUSH),
                deliver("minecraft:sweet_berries", 12, BERRY_BUSH));
        replace("unemployed_egg_hunt", 0, obtain("minecraft:egg", 6, null), deliver("minecraft:egg", 6, null));
        replace("unemployed_kindling", 0, obtain("minecraft:stick", 16, null), deliver("minecraft:stick", 16, null));
        // 5.6: the wart is handed over at this stage of the Ashen Remedy; nothing later needs it.
        replace("remedy_embers_and_wart", 3, 1, obtain("minecraft:nether_wart", 6, FORTRESS),
                deliver("minecraft:nether_wart", 6, FORTRESS));
        // 5.2: the flower tag. item_delivery takes one item, so the tag-capable explicit hand-in to the giver.
        replace("unemployed_a_splash_of_color", 0,
                "{\"type\":\"mcaquests:obtain_item\",\"tag\":\"minecraft:small_flowers\",\"count\":8}",
                "{\"type\":\"mcaquests:deliver_to_villager\",\"recipient\":{\"mode\":\"self\"},"
                        + "\"tag\":\"minecraft:small_flowers\",\"count\":8,\"consume\":true}");
        // 5.5: the optional Ice and Fire orders. The armour is fitted by the villager, so it is handed over.
        replace("compat/iceandfire/netherite_hippogryph_armor", 0,
                obtain("iceandfire:netherite_hippogryph_armor", 1, null),
                deliver("iceandfire:netherite_hippogryph_armor", 1, null));
        List<Replacement> barding = new ArrayList<>();
        String[] pieces = {"head", "neck", "body", "tail"};
        for (int i = 0; i < pieces.length; i++) {
            String item = "iceandfire:dragonarmor_netherite_" + pieces[i];
            barding.add(new Replacement(i, obtain(item, 1, null), deliver(item, 1, null)));
        }
        put(new Entry(id("compat/iceandfire/netherite_dragon_armor"), 4, List.copyOf(barding), null, 0, List.of()));

        // 5.3 and 5.4: the work stays, and the finished goods are handed over as well.
        append("armorer_forge_ahead", 1, deliver("minecraft:shield", 2, null));
        append("fletcher_a_fine_bow", 1, deliver("minecraft:bow", 1, null));
        append("leatherworker_cobblers_apprentice", 1, deliver("minecraft:leather_boots", 1, null));
        append("shepherd_warm_blankets", 1, deliver("minecraft:white_carpet", 6, null));
        append("toolsmith_a_proper_kit", 1, deliver("minecraft:iron_pickaxe", 1, null));
        append("toolsmith_sharp_and_ready", 1, deliver("minecraft:iron_axe", 1, null));
        append("fisherman_rain_catch", 1, deliver("minecraft:salmon", 5, null));
        append("fisherman_salmon_run", 1, deliver("minecraft:salmon", 5, null));
        append("fisherman_storm_catch", 1, deliver("minecraft:cod", 4, null));
        // The template's hand-in is the frozen {catch} x {count}, so it is checked structurally.
        put(new Entry(id("template_fisherman_catch"), 1, List.of(), null, 1, List.of()));
        // 5.6: reviewed village requests whose goods are received, not merely made.
        append("honey_for_the_healer", 3, deliver("minecraft:honey_block", 4, null));
        append("townstead_commission_ink_and_index", 3, deliver("minecraft:book", 12, null));

        // Two requests asked to see the materials of the thing they also had the player craft, and
        // possession is checked live at turn-in: the recovery compass takes eight echo shards beside the
        // four still to be shown, and a decorated pot made from the two sherds uses them up. The
        // possession line goes; the craft that follows it moves up one place and keeps its progress.
        remove("echoes_below", 3, 1, obtain("minecraft:echo_shard", 4, ANCIENT_CITY));
        remove("relic_beneath_the_well", 3, 1,
                "{\"type\":\"mcaquests:obtain_item\",\"tag\":\"mcaquests:pottery_sherds\",\"count\":2,"
                        + "\"source\":{\"structure_tag\":\"mcaquests:trail_ruins\"}}");
    }

    /** The reviewed entry for a bundled quest id, if 1.8.0 changed that quest. */
    public static Optional<Entry> entry(ResourceLocation questId) {
        return Optional.ofNullable(ENTRIES.get(questId));
    }

    /** Every reviewed quest id, for the content tests. */
    public static Set<ResourceLocation> questIds() {
        return java.util.Collections.unmodifiableSet(ENTRIES.keySet());
    }

    /** What happened to a copy, for the tests and the one log line per outcome. */
    public enum Result {
        /** The quest is not listed, or the copy was upgraded already. */
        NOT_LISTED,
        /** The copy already reads the current definition; nothing to do. */
        CURRENT,
        /** A 1.7.1 copy was upgraded in place. */
        UPGRADED,
        /**
         * A copy saved before fingerprints existed was given clean delivery state, or had a removed position
         * dropped; drift adopts the rest.
         */
        UPGRADED_LEGACY,
        /** The copy matched nothing reviewed and keeps the ordinary drift protection. */
        UNRECOGNIZED
    }

    /**
     * Upgrades {@code active} if it is a listed quest in a listed 1.7.1 shape. Never throws: a failure
     * here leaves the copy exactly as it was, under the ordinary drift protection.
     */
    public static Result reconcile(ActiveQuest active, QuestDefinition base, QuestDefinition resolved) {
        Entry entry = ENTRIES.get(active.questId());
        if (entry == null || active.hasContentMigration(ITEM_HAND_INS_1_8_0)) {
            return Result.NOT_LISTED;
        }
        try {
            return decide(active, entry, resolved);
        } catch (RuntimeException | LinkageError failure) {
            if (REPORTED.add(active.questId() + " threw")) {
                McaQuests.LOGGER.error("[MCA: Quests] Could not check a held copy of '{}' against its 1.8.0 "
                        + "upgrade; it is left as it was", active.questId(), failure);
            }
            return Result.UNRECOGNIZED;
        }
    }

    private static Result decide(ActiveQuest active, Entry entry, QuestDefinition resolved) {
        List<String> accepted = active.objectiveFingerprints();
        List<String> current = QuestDrift.fingerprints(resolved);
        boolean wouldPause = !accepted.isEmpty() && !QuestDrift.compatible(accepted, current);
        String source = QuestRegistry.sourceOf(active.questId()).orElse(null);
        if (!BuiltinPack.isBundledSource(source)) {
            // A datapack's own definition under the bundled id is the author's content, not ours.
            return wouldPause ? unrecognized(active, "its definition comes from '" + source
                    + "', not from MCA: Quests itself, so the bundled upgrade does not apply") : Result.CURRENT;
        }
        List<QuestObjective> objectives = resolved.objectives();
        Optional<String> shipped = shipsCurrentShape(entry, objectives, current);
        if (shipped.isPresent()) {
            return wouldPause ? unrecognized(active, shipped.get()) : Result.CURRENT;
        }
        if (accepted.isEmpty()) {
            return upgradeLegacy(active, entry, objectives);
        }
        if (!wouldPause) {
            if (entry.appends() && accepted.size() == entry.shipped171() && current.size() > accepted.size()) {
                // The 1.8.0 hand-in appended to a copy accepted with the 1.7.1 objectives: the positions
                // after them are new, and anything stored there belongs to some earlier objective.
                for (int i = accepted.size(); i < current.size(); i++) {
                    active.resetProgress(i);
                }
                active.setObjectiveFingerprints(current);
                return upgraded(active, Result.UPGRADED, "the hand-in was appended unpaid; earlier progress is kept");
            }
            return Result.CURRENT;
        }
        if (!entry.replacements().isEmpty() && matches171(entry, accepted, current)) {
            List<String> upgraded = new ArrayList<>(accepted);
            for (Replacement replacement : entry.replacements()) {
                ObjectiveProgress fresh = active.resetProgress(replacement.index());
                DeliveryLedger.initializeClean(fresh, DeliveryLedger.fingerprintOf(objectives.get(replacement.index())));
                upgraded.set(replacement.index(), current.get(replacement.index()));
            }
            active.setObjectiveFingerprints(upgraded);
            return upgraded(active, Result.UPGRADED,
                    "the possession objective became a hand-in that starts with nothing paid");
        }
        if (entry.removes() && matchesRemoval171(entry, accepted, current)) {
            removeReviewedPositions(active, entry);
            active.setObjectiveFingerprints(current);
            return upgraded(active, Result.UPGRADED, "the possession objective that counted the crafting "
                    + "materials twice was removed; the objectives after it keep their progress");
        }
        return unrecognized(active, "its saved objectives match neither the 1.7.1 nor the 1.8.0 bundled quest");
    }

    /**
     * Why the loaded definition is not the one 1.8.0 ships at every listed position, or empty when it is.
     */
    private static Optional<String> shipsCurrentShape(Entry entry, List<QuestObjective> objectives, List<String> current) {
        for (Replacement replacement : entry.replacements()) {
            String after = fingerprint(replacement.after()).orElse(null);
            if (after == null) {
                return Optional.of("its reviewed 1.8.0 objective " + replacement.index() + " cannot be read here");
            }
            if (replacement.index() >= current.size() || !after.equals(current.get(replacement.index()))) {
                return Optional.of("the loaded definition is not the one 1.8.0 ships at objective "
                        + replacement.index());
            }
        }
        if (entry.appends()) {
            if (objectives.size() != entry.shipped171() + entry.appendCount()) {
                return Optional.of("the loaded definition does not have the " + (entry.shipped171() + entry.appendCount())
                        + " objectives 1.8.0 ships");
            }
            for (int i = 0; i < entry.appendCount(); i++) {
                int index = entry.shipped171() + i;
                if (!(objectives.get(index) instanceof ItemDeliveryObjective delivery) || !delivery.consume()
                        || delivery.destination().isTransfer()) {
                    return Optional.of("objective " + index + " is not the consuming hand-in 1.8.0 ships");
                }
                if (entry.appended() != null) {
                    String expected = fingerprint(entry.appended().get(i)).orElse(null);
                    if (expected == null || !expected.equals(current.get(index))) {
                        return Optional.of("objective " + index + " is not the hand-in 1.8.0 ships");
                    }
                }
            }
        }
        if (entry.removes()) {
            if (objectives.size() != entry.shipped180()) {
                return Optional.of("the loaded definition does not have the " + entry.shipped180()
                        + " objectives 1.8.0 ships");
            }
            for (Removal removal : entry.removals()) {
                String before = fingerprint(removal.before()).orElse(null);
                if (before == null) {
                    return Optional.of("its reviewed 1.7.1 objective " + removal.index() + " cannot be read here");
                }
                if (current.contains(before)) {
                    return Optional.of("the loaded definition still has the objective 1.8.0 removes");
                }
            }
        }
        return Optional.empty();
    }

    /** Whether {@code accepted} is exactly what a copy of the 1.7.1 quest was accepted with. */
    private static boolean matches171(Entry entry, List<String> accepted, List<String> current) {
        Map<Integer, String> before = new LinkedHashMap<>();
        for (Replacement replacement : entry.replacements()) {
            String old = fingerprint(replacement.before()).orElse(null);
            if (old == null || replacement.index() >= accepted.size()) {
                return false;
            }
            before.put(replacement.index(), old);
        }
        if (accepted.size() > current.size()) {
            return false;
        }
        for (int i = 0; i < accepted.size(); i++) {
            String saved = accepted.get(i);
            String old = before.get(i);
            if (old != null) {
                if (!old.equals(saved)) {
                    return false; // a replaced position must be exactly the reviewed 1.7.1 objective
                }
                continue;
            }
            String now = current.get(i);
            if (!saved.isEmpty() && !now.isEmpty() && !saved.equals(now)) {
                return false; // some other position changed too: not the reviewed edit
            }
        }
        return true;
    }

    /**
     * Whether {@code accepted} is exactly what a copy of the 1.7.1 quest was accepted with, for an entry
     * that removes: the reviewed old objective at every removed position, and everywhere else the
     * current objectives in order, as they stand once the removed positions are taken out.
     */
    private static boolean matchesRemoval171(Entry entry, List<String> accepted, List<String> current) {
        if (accepted.size() != entry.shipped171() || current.size() != entry.shipped180()) {
            return false;
        }
        Set<Integer> removed = new java.util.HashSet<>();
        for (Removal removal : entry.removals()) {
            String old = fingerprint(removal.before()).orElse(null);
            if (old == null || !old.equals(accepted.get(removal.index()))) {
                return false; // a removed position must be exactly the reviewed 1.7.1 objective
            }
            removed.add(removal.index());
        }
        int now = 0;
        for (int i = 0; i < accepted.size(); i++) {
            if (removed.contains(i)) {
                continue;
            }
            String saved = accepted.get(i);
            String moved = current.get(now++);
            if (!saved.isEmpty() && !moved.isEmpty() && !saved.equals(moved)) {
                return false; // some other position changed too: not the reviewed edit
            }
        }
        return true;
    }

    /** Drops each reviewed position, the last first, so every position still to drop keeps its index. */
    private static void removeReviewedPositions(ActiveQuest active, Entry entry) {
        entry.removals().stream().map(Removal::index).sorted(java.util.Comparator.reverseOrder())
                .forEach(active::removeProgress);
    }

    /**
     * A copy saved before 1.7.0, with no fingerprints to say what it was accepted against. It keeps the
     * established policy — the drift check adopts the current definition — but a position 1.8.0 changed
     * that still holds something from before is given clean delivery state first, so no historical
     * observation is read as a payment. A ledger already recorded there for the very same obligation is
     * kept, and a position holding nothing at all (which includes every position of a copy accepted a
     * moment ago, before its fingerprints were recorded) is left alone and nothing is marked.
     */
    private static Result upgradeLegacy(ActiveQuest active, Entry entry, List<QuestObjective> objectives) {
        if (entry.removes()) {
            return upgradeLegacyRemoval(active, entry);
        }
        List<Integer> positions = new ArrayList<>();
        entry.replacements().forEach(replacement -> positions.add(replacement.index()));
        for (int i = 0; i < entry.appendCount(); i++) {
            positions.add(entry.shipped171() + i);
        }
        boolean changed = false;
        for (int index : positions) {
            if (index >= objectives.size()) {
                continue;
            }
            String fingerprint = DeliveryLedger.fingerprintOf(objectives.get(index));
            ObjectiveProgress progress = active.progress(index);
            if (progress.isEmpty()
                    || (DeliveryLedger.present(progress)
                        && DeliveryLedger.fingerprint(progress).filter(fingerprint::equals).isPresent())) {
                continue;
            }
            DeliveryLedger.initializeClean(active.resetProgress(index), fingerprint);
            changed = true;
        }
        return changed
                ? upgraded(active, Result.UPGRADED_LEGACY,
                        "saved before objective fingerprints; the changed positions start with nothing paid")
                : Result.CURRENT;
    }

    /**
     * A copy saved before 1.7.0 of a quest 1.8.0 shortened. Every position from the first removed one on
     * would be read as the objective after it, so when any of them holds something the reviewed positions
     * are dropped first, and the drift check then adopts the current definition as usual. Every quest
     * listed for a removal has had the same objectives in the same positions since it was added (1.5.0
     * only gave the removed lines a source hint), so a copy with that many positions was accepted with
     * them. A copy with fewer was not — one accepted a moment ago, before its fingerprints were recorded,
     * has exactly the current positions — and is left alone, as is one whose affected positions hold
     * nothing.
     */
    private static Result upgradeLegacyRemoval(ActiveQuest active, Entry entry) {
        List<ObjectiveProgress> stored = active.allProgress();
        int first = entry.removals().stream().mapToInt(Removal::index).min().orElseThrow();
        if (stored.size() < entry.shipped171()
                || stored.subList(first, stored.size()).stream().allMatch(ObjectiveProgress::isEmpty)) {
            return Result.CURRENT;
        }
        removeReviewedPositions(active, entry);
        return upgraded(active, Result.UPGRADED_LEGACY, "saved before objective fingerprints; the removed "
                + "position was dropped and the objectives after it keep their progress");
    }

    private static Result upgraded(ActiveQuest active, Result result, String how) {
        active.addContentMigration(ITEM_HAND_INS_1_8_0);
        if (REPORTED.add(active.questId() + " " + result)) {
            McaQuests.LOGGER.info("[MCA: Quests] Upgraded a held copy of '{}' to its reviewed 1.8.0 definition: {}. "
                    + "Nothing was charged and no deposit was invented. (Logged once per quest.)", active.questId(), how);
        }
        return result;
    }

    private static Result unrecognized(ActiveQuest active, String why) {
        if (REPORTED.add(active.questId() + " unrecognized " + why)) {
            McaQuests.LOGGER.warn("[MCA: Quests] A held copy of '{}' was not upgraded to its reviewed 1.8.0 definition: {}. "
                    + "It keeps the usual protection and stays paused as 'definition changed'; an operator can "
                    + "review it with /mcaquests quest rebase <player> {}", active.questId(), why, active.questId());
        }
        return Result.UNRECOGNIZED;
    }

    /** One line per quest and outcome, not one per read. */
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    // ---------------------------------------------------------------------------------------------
    // Fingerprints of the reviewed JSON, through the same codec and canonical form QuestDrift uses
    // ---------------------------------------------------------------------------------------------

    private static final Map<String, Optional<String>> FINGERPRINTS = new ConcurrentHashMap<>();

    /**
     * The drift fingerprint of one reviewed objective, decoded and re-encoded through
     * {@link ObjectiveTypes#CODEC} exactly as {@link QuestDrift#fingerprints} encodes a loaded one. Empty
     * when the objective cannot be decoded here — an Ice and Fire item on an installation without Ice
     * and Fire — in which case nothing that depends on it is upgraded.
     */
    public static Optional<String> fingerprint(String objectiveJson) {
        Optional<String> known = FINGERPRINTS.get(objectiveJson);
        if (known != null) {
            return known;
        }
        Optional<String> computed;
        try {
            computed = ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(objectiveJson)).result()
                    .flatMap(objective -> DefinitionFingerprint.of(ObjectiveTypes.CODEC, objective));
        } catch (RuntimeException unreadable) {
            computed = Optional.empty();
        }
        if (computed.isPresent()) {
            FINGERPRINTS.put(objectiveJson, computed);
        }
        return computed;
    }

    // ---------------------------------------------------------------------------------------------

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, path);
    }

    private static void put(Entry entry) {
        if (ENTRIES.put(entry.questId(), entry) != null) {
            throw new IllegalStateException("Duplicate reviewed upgrade for " + entry.questId());
        }
    }

    private static void replace(String path, int index, String before, String after) {
        replace(path, 1, index, before, after);
    }

    private static void replace(String path, int shipped171, int index, String before, String after) {
        put(new Entry(id(path), shipped171, List.of(new Replacement(index, before, after)), null, 0, List.of()));
    }

    private static void append(String path, int shipped171, String appended) {
        put(new Entry(id(path), shipped171, List.of(), List.of(appended), 1, List.of()));
    }

    private static void remove(String path, int shipped171, int index, String before) {
        if (index < 0 || index >= shipped171) {
            throw new IllegalStateException("Reviewed removal " + index + " is not one of " + path + "'s "
                    + shipped171 + " objectives");
        }
        put(new Entry(id(path), shipped171, List.of(), null, 0, List.of(new Removal(index, before))));
    }

    private static String obtain(String item, int count, @Nullable String source) {
        return "{\"type\":\"mcaquests:obtain_item\",\"item\":\"" + item + "\",\"count\":" + count
                + (source == null ? "" : ",\"source\":" + source) + "}";
    }

    private static String deliver(String item, int count, @Nullable String source) {
        return "{\"type\":\"mcaquests:item_delivery\",\"item\":\"" + item + "\",\"count\":" + count
                + ",\"consume\":true" + (source == null ? "" : ",\"source\":" + source) + "}";
    }
}
