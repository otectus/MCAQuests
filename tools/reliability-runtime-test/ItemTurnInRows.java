package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.data.BuiltinPack;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.BundledObjectiveMigrations;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.delivery.DeliveryRequest;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.template.RegistryKind;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import dev.otectus.mcaquests.quest.template.ResolvedValue;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import it.unimi.dsi.fastutil.ints.IntSets;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The 1.8.0 item hand-in rows, against the real loader, the real bundled quests, real MCA villagers, MCA's
 * own Gift handler and the real turn-in path (phase {@code turnin}). Never shipped.
 *
 * <p>Copies are recorded the way {@code QuestManager.accept} records them (identity, giver, clock and the
 * definition's fingerprints) without forcing an offer draw, and everything after that — deposits, Gift,
 * Deliver &amp; complete, turn-in, rewards, history — is the production path. Nothing is marked complete
 * by hand: a row that should not complete is asked to, and has to refuse.
 */
final class ItemTurnInRows {

    static final ResourceLocation EGG_HUNT = mcaq("unemployed_egg_hunt");
    static final ResourceLocation INK = mcaq("librarian_ink_and_quill");
    static final ResourceLocation CONTROL = mcaq("cartographer_spare_parchment");
    static final ResourceLocation FLOWERS = mcaq("unemployed_a_splash_of_color");
    static final ResourceLocation BOW = mcaq("fletcher_a_fine_bow");
    static final ResourceLocation FISH = mcaq("template_fisherman_catch");
    static final ResourceLocation LEDGER = mcaq("drowned_ledger");
    static final ResourceLocation KINDLING = mcaq("unemployed_kindling");

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Consumer<String> sink;
    private int spot;
    private final List<Villager> spawned = new ArrayList<>();
    /** A 1.7.1 Egg Hunt with two eggs paid, kept across the /reload the fixture runs afterwards. */
    private ActiveQuest reloadCopy;
    private int generationBeforeReload;

    ItemTurnInRows(MinecraftServer server, Consumer<String> record) {
        this.server = server;
        this.level = server.overworld();
        this.sink = record;
    }

    void run() throws Exception {
        source();
        eggTen();
        eggSix();
        eggFive();
        eggSplit();
        eggDepositedEarly();
        eggAllDeposited();
        ink();
        control();
        flowers();
        craft();
        fishTemplate();
        upgrade171();
        twoCopies();
        override();
        debugDelivery();
        // The givers have done their part; left standing, twenty-odd MCA villagers by spawn would tick through
        // every row measured after this one (the single run's guidance timings).
        spawned.forEach(villager -> villager.discard());
        record("turn-in rows removed " + spawned.size() + " giver(s)");
        spawned.clear();
    }

    // ------------------------------------------------------------------ rows

    private void source() {
        String source = QuestRegistry.sourceOf(EGG_HUNT).orElse("?");
        record("turn-in source of " + EGG_HUNT + " = " + source + " (BuiltinPack's own 'mod:' prefix test would say "
                + source.startsWith("mod:") + ")");
        record("TURNIN-SOURCE " + (BuiltinPack.isBundledSource(source) ? "PASS" : "FAIL")
                + " expected: the loader names the jar's own quests as bundled, so reviewed upgrades can apply");
    }

    private void eggTen() {
        Row row = row("RTEgg10", EGG_HUNT, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));
        int xp = row.player.totalExperience;
        boolean turned = QuestManager.turnIn(row.player, row.giver, EGG_HUNT);
        int eggs = count(row, Items.EGG);
        int completions = row.data.history().completionCount(EGG_HUNT);
        boolean cooldown = row.data.history().onCooldown(EGG_HUNT, row.giver.getUUID(), level.getGameTime());
        record("egg-10 turnIn=" + turned + " questGone=" + !row.data.active().contains(row.active) + " eggs 10->" + eggs
                + " xp+" + (row.player.totalExperience - xp) + " completions=" + completions + " cooldown=" + cooldown);
        record("EGG-10 " + (turned && eggs == 4 && !row.data.active().contains(row.active) && completions == 1
                && row.player.totalExperience - xp == 12 && cooldown ? "PASS" : "FAIL")
                + " expected: exactly six eggs taken, four kept, one completion, one payout, cooldown set");
    }

    private void eggSix() {
        Row row = row("RTEgg6", EGG_HUNT, null);
        row.player.getInventory().setItem(5, new ItemStack(Items.EGG, 6));
        boolean turned = QuestManager.turnIn(row.player, row.giver, EGG_HUNT);
        boolean empty = row.player.getInventory().getItem(5).isEmpty();
        record("EGG-6 " + (turned && empty && count(row, Items.EGG) == 0 ? "PASS" : "FAIL") + " turnIn=" + turned
                + " slotEmpty=" + empty + " expected: an exact stack of six is emptied on the server");
    }

    private void eggFive() {
        Row row = row("RTEgg5", EGG_HUNT, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.EGG, 5));
        int xp = row.player.totalExperience;
        boolean turned = QuestManager.turnIn(row.player, row.giver, EGG_HUNT);
        boolean active = row.data.active().contains(row.active);
        int completions = row.data.history().completionCount(EGG_HUNT);
        boolean cooldown = row.data.history().onCooldown(EGG_HUNT, row.giver.getUUID(), level.getGameTime());
        record("EGG-5 " + (!turned && active && count(row, Items.EGG) == 5 && completions == 0 && !cooldown
                && row.player.totalExperience == xp ? "PASS" : "FAIL") + " turnIn=" + turned + " stillActive=" + active
                + " eggs=" + count(row, Items.EGG) + " expected: no completion, reward, cooldown or debit");
    }

    private void eggSplit() {
        Row row = row("RTEggSplit", EGG_HUNT, null);
        row.player.getInventory().setItem(2, new ItemStack(Items.EGG, 2));
        row.player.getInventory().setItem(20, new ItemStack(Items.EGG, 4));
        row.player.getInventory().setItem(3, new ItemStack(Items.BREAD, 5));
        row.player.getInventory().setItem(21, new ItemStack(Items.WHEAT, 7));
        boolean turned = QuestManager.turnIn(row.player, row.giver, EGG_HUNT);
        record("EGG-SPLIT " + (turned && count(row, Items.EGG) == 0 && count(row, Items.BREAD) == 5
                && count(row, Items.WHEAT) == 7 ? "PASS" : "FAIL") + " turnIn=" + turned + " eggs=" + count(row, Items.EGG)
                + " expected: six eggs across the hotbar and the pack paid once; nothing else touched");
    }

    private void eggDepositedEarly() {
        Row row = row("RTEggEarly", EGG_HUNT, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.EGG, 2));
        deliver(row, EGG_HUNT, 0, false);
        int deposited = DeliveryLedger.units(row.def().objectives().get(0), row.active.progress(0));
        row.player.getInventory().setItem(1, new ItemStack(Items.EGG, 10));
        boolean turned = QuestManager.turnIn(row.player, row.giver, EGG_HUNT);
        int paid = DeliveryLedger.units(row.def().objectives().get(0), row.active.progress(0));
        record("EGG-EARLY " + (deposited == 2 && turned && count(row, Items.EGG) == 6 && paid == 6 ? "PASS" : "FAIL")
                + " deposited=" + deposited + " turnIn=" + turned + " eggs=" + count(row, Items.EGG) + " paid=" + paid
                + " expected: two handed over early, four more at turn-in, six kept from ten");
    }

    private void eggAllDeposited() {
        Row row = row("RTEggAll", EGG_HUNT, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.EGG, 6));
        deliver(row, EGG_HUNT, 0, false);
        row.player.getInventory().setItem(1, new ItemStack(Items.EGG, 10));
        boolean turned = QuestManager.turnIn(row.player, row.giver, EGG_HUNT);
        record("EGG-ALL " + (turned && count(row, Items.EGG) == 10 ? "PASS" : "FAIL") + " turnIn=" + turned
                + " eggs=" + count(row, Items.EGG) + " expected: six deposited by Deliver, nothing more taken at turn-in");
    }

    private void ink() {
        Row row = row("RTInk", INK, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.INK_SAC, 9));
        boolean turned = QuestManager.turnIn(row.player, row.giver, INK);
        record("INK " + (turned && count(row, Items.INK_SAC) == 5 ? "PASS" : "FAIL") + " turnIn=" + turned
                + " ink=" + count(row, Items.INK_SAC) + " expected: four ink sacs taken from nine");
    }

    private void control() {
        Row row = row("RTControl", CONTROL, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.PAPER, 15));
        boolean turned = QuestManager.turnIn(row.player, row.giver, CONTROL);
        record("CONTROL " + (turned && count(row, Items.PAPER) == 3 ? "PASS" : "FAIL") + " turnIn=" + turned
                + " paper=" + count(row, Items.PAPER) + " expected: an always-correct delivery is charged exactly as before");
    }

    private void flowers() throws Exception {
        Row row = row("RTFlowers", FLOWERS, null);
        row.player.getInventory().selected = 0;
        row.player.getInventory().setItem(0, new ItemStack(Items.POPPY, 1));
        row.player.getInventory().setItem(9, new ItemStack(Items.DANDELION, 4));
        row.player.getInventory().setItem(10, new ItemStack(Items.CORNFLOWER, 6));
        row.player.getInventory().setItem(11, new ItemStack(Items.OAK_SAPLING, 5));
        boolean early = QuestManager.turnIn(row.player, row.giver, FLOWERS);
        Object gift = gift(row);
        int afterGift = DeliveryLedger.units(row.def().objectives().get(0), row.active.progress(0));
        deliver(row, FLOWERS, 0, true);
        int paid = DeliveryLedger.units(row.def().objectives().get(0), row.active.progress(0));
        boolean gone = !row.data.active().contains(row.active);
        int flowersLeft = count(row, Items.POPPY) + count(row, Items.DANDELION) + count(row, Items.CORNFLOWER);
        record("flowers carriedOnlyTurnIn=" + early + " gift=" + gift + " afterGift=" + afterGift + " paid=" + paid
                + " questGone=" + gone + " flowersLeft=" + flowersLeft + " saplings=" + count(row, Items.OAK_SAPLING));
        record("FLOWERS " + (!early && paid == 8 && gone && flowersLeft == 3 && count(row, Items.OAK_SAPLING) == 5
                ? "PASS" : "FAIL") + " expected: carrying flowers is not handing them over; Gift and Deliver & complete pay"
                + " any mixture of small flowers, exactly eight, and the sapling and the surplus stay");
    }

    private void craft() {
        Row row = row("RTBow", BOW, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.BOW));
        boolean bought = QuestManager.turnIn(row.player, row.giver, BOW);
        net.neoforged.neoforge.event.EventHooks.firePlayerCraftingEvent(row.player, new ItemStack(Items.BOW),
                new SimpleContainer(9));
        int credit = row.active.progress(0).count();
        row.player.getInventory().clearContent();
        boolean withoutGoods = QuestManager.turnIn(row.player, row.giver, BOW);
        row.player.getInventory().setItem(4, new ItemStack(Items.BOW));
        boolean turned = QuestManager.turnIn(row.player, row.giver, BOW);
        record("CRAFT " + (!bought && credit == 1 && !withoutGoods && turned && count(row, Items.BOW) == 0
                ? "PASS" : "FAIL") + " boughtOnly=" + bought + " craftCredit=" + credit + " creditNoBow=" + withoutGoods
                + " turnIn=" + turned + " bows=" + count(row, Items.BOW)
                + " expected: a bought bow alone does not complete; crafting credit stays; one bow handed over at turn-in");
    }

    private void fishTemplate() {
        Map<String, ResolvedValue> values = new LinkedHashMap<>();
        values.put("catch", new ResolvedValue.IdValue(RegistryKind.ITEM, ResourceLocation.withDefaultNamespace("cod")));
        values.put("count", new ResolvedValue.IntValue(2));
        Row row = row("RTFish", FISH, new ResolvedTemplate(values));
        List<QuestObjective> objectives = row.def().objectives();
        row.player.getInventory().setItem(0, new ItemStack(Items.COD, 3));
        boolean carriedOnly = QuestManager.turnIn(row.player, row.giver, FISH);
        row.active.progress(0).setCount(2); // the catch, as ItemFishedEvent credits it
        boolean turned = QuestManager.turnIn(row.player, row.giver, FISH);
        record("FISH-TEMPLATE " + (objectives.size() == 2 && !carriedOnly && turned && count(row, Items.COD) == 1
                ? "PASS" : "FAIL") + " objectives=" + objectives.stream().map(o -> o.describe().getString()).toList()
                + " carriedOnly=" + carriedOnly + " turnIn=" + turned + " cod=" + count(row, Items.COD)
                + " expected: the frozen catch (2 cod) must be caught and handed over");
    }

    /** Copies saved by 1.7.1, read through a save round trip, then played on. */
    private void upgrade171() {
        Row egg = row("RTUpgrade", EGG_HUNT, null);
        String old = BundledObjectiveMigrations.entry(EGG_HUNT).orElseThrow().replacements().get(0).before();
        egg.active.setObjectiveFingerprints(List.of(BundledObjectiveMigrations.fingerprint(old).orElseThrow()));
        ActiveQuest reloaded = roundTrip(egg);
        QuestDefinition def = reloaded.resolve(QuestRegistry.get(EGG_HUNT).orElseThrow());
        boolean marked = reloaded.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0);
        boolean paused = QuestDrift.drifted(reloaded, def);
        int units = DeliveryLedger.units(def.objectives().get(0), reloaded.progress(0));
        egg.player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));
        boolean turned = QuestManager.turnIn(egg.player, egg.giver, EGG_HUNT);
        record("UPGRADE-EGG " + (marked && !paused && units == 0 && turned && count(egg, Items.EGG) == 4 ? "PASS" : "FAIL")
                + " marked=" + marked + " paused=" + paused + " units=" + units + " turnIn=" + turned
                + " eggs=" + count(egg, Items.EGG) + " expected: a 1.7.1 copy is upgraded, unpaid, not paused, and pays six");

        Row bow = row("RTUpgradeBow", BOW, null);
        bow.active.setObjectiveFingerprints(QuestDrift.fingerprints(bow.def()).subList(0, 1));
        bow.active.progress(0).setCount(1);
        ActiveQuest bowCopy = roundTrip(bow);
        QuestDefinition bowDef = bowCopy.resolve(QuestRegistry.get(BOW).orElseThrow());
        boolean bowComplete = QuestManager.isComplete(bow.player, bowDef, bowCopy);
        bow.player.getInventory().setItem(0, new ItemStack(Items.BOW));
        boolean bowTurned = QuestManager.turnIn(bow.player, bow.giver, BOW);
        record("UPGRADE-BOW " + (!bowComplete && bowTurned && count(bow, Items.BOW) == 0
                && bowCopy.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0) ? "PASS" : "FAIL")
                + " completeWithoutBow=" + bowComplete + " turnIn=" + bowTurned + " expected: a crafted 1.7.1 copy keeps"
                + " its credit and now waits for the bow");

        Row flowers = row("RTUpgradeFlw", FLOWERS, null);
        String oldFlowers = BundledObjectiveMigrations.entry(FLOWERS).orElseThrow().replacements().get(0).before();
        flowers.active.setObjectiveFingerprints(List.of(BundledObjectiveMigrations.fingerprint(oldFlowers).orElseThrow()));
        flowers.active.progress(0).setCount(1);
        ActiveQuest flowerCopy = roundTrip(flowers);
        QuestDefinition flowerDef = flowerCopy.resolve(QuestRegistry.get(FLOWERS).orElseThrow());
        int flowerUnits = DeliveryLedger.units(flowerDef.objectives().get(0), flowerCopy.progress(0));
        flowers.player.getInventory().setItem(0, new ItemStack(Items.POPPY, 8));
        boolean flowerComplete = QuestManager.isComplete(flowers.player, flowerDef, flowerCopy);
        record("UPGRADE-FLOWERS " + (flowerUnits == 0 && !flowerComplete ? "PASS" : "FAIL") + " units=" + flowerUnits
                + " completeByCarrying=" + flowerComplete + " expected: no historical observation becomes a donation");

        // Kept for the /reload check: an upgraded copy with two eggs genuinely paid.
        Row kept = row("RTReload", EGG_HUNT, null);
        kept.active.setObjectiveFingerprints(List.of(BundledObjectiveMigrations.fingerprint(old).orElseThrow()));
        ActiveQuest keptCopy = roundTrip(kept);
        keptCopy.resolve(QuestRegistry.get(EGG_HUNT).orElseThrow());
        kept.player.getInventory().setItem(0, new ItemStack(Items.EGG, 2));
        deliver(new Row(kept.player, kept.giver, kept.data, keptCopy, EGG_HUNT), EGG_HUNT, 0, false);
        reloadCopy = keptCopy;
        generationBeforeReload = QuestRegistry.generation();
        record("reload copy holds " + DeliveryLedger.units(QuestRegistry.get(EGG_HUNT).orElseThrow().objectives().get(0),
                keptCopy.progress(0)) + " paid eggs before the /reload");
    }

    /**
     * Phase {@code upgrade171}: the quest data the published 1.7.1 jar saved in the previous boot of this
     * world ({@link Repro171Rows#save}), loaded and played on under 1.8.0.
     */
    void upgradeFromSave() throws Exception {
        if (!java.nio.file.Files.exists(Repro171Rows.SAVE)) {
            record("UPGRADE171 SKIPPED: no 1.7.1 save at " + Repro171Rows.SAVE.toAbsolutePath());
            return;
        }
        net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(Repro171Rows.SAVE,
                net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        FakePlayer player = FakePlayerFactory.get(level, new GameProfile(Repro171Rows.SAVED_PLAYER, "RPSaved"));
        PlayerQuestData data = QuestCapabilities.get(player).orElseThrow();
        data.load(tag);
        UUID giverId = UUID.fromString(tag.getString("mcaqrt_giver"));
        Villager giver = level.getEntity(giverId) instanceof Villager loaded ? loaded : null;
        if (giver == null) {
            giver = villager(level.getSharedSpawnPos().offset(-6, 0, -6), giverId);
        }
        player.moveTo(giver.getX() - 1.5, giver.getY(), giver.getZ(), 0, 0);
        List<String> problems = new ArrayList<>();
        for (ActiveQuest active : new ArrayList<>(data.active())) {
            QuestDefinition def = active.resolve(QuestRegistry.get(active.questId()).orElseThrow());
            boolean marked = active.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0);
            boolean paused = QuestDrift.drifted(active, def);
            List<String> state = new ArrayList<>();
            for (int i = 0; i < def.objectives().size(); i++) {
                QuestObjective objective = def.objectives().get(i);
                state.add(i + ":" + objective.type().id().getPath() + " count=" + active.progress(i).count()
                        + (DeliveryLedger.requiredUnits(objective) > 0
                        ? " paid=" + DeliveryLedger.units(objective, active.progress(i)) + "/" + DeliveryLedger.requiredUnits(objective)
                        : ""));
            }
            record("upgrade171 " + active.questId().getPath() + " upgraded=" + marked + " paused=" + paused + " " + state);
            if (!marked || paused) {
                problems.add(active.questId().getPath() + " not upgraded cleanly");
            }
            switch (active.questId().getPath()) {
                case "unemployed_egg_hunt", "unemployed_a_splash_of_color" -> expectPaid(problems, active, def, 0, 0);
                case "fletcher_a_fine_bow" -> {
                    expectCount(problems, active, 0, 1);
                    expectPaid(problems, active, def, 1, 0);
                }
                case "template_fisherman_catch" -> {
                    expectCount(problems, active, 0, 3);
                    expectPaid(problems, active, def, 1, 0);
                    if (!(def.objectives().get(1) instanceof dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective d)
                            || d.item() != Items.SALMON || d.count() != 3) {
                        problems.add("the template's hand-in is not the frozen 3 salmon: " + def.objectives().get(1).describe().getString());
                    }
                }
                case "honey_for_the_healer" -> {
                    expectCount(problems, active, 1, 4);
                    expectPaid(problems, active, def, 2, 3);
                    expectPaid(problems, active, def, 3, 0);
                }
                default -> problems.add("unexpected copy " + active.questId());
            }
        }
        ActiveQuest egg = data.active().stream().filter(a -> a.questId().equals(EGG_HUNT)).findFirst().orElse(null);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));
        boolean turned = QuestManager.turnIn(player, giver, EGG_HUNT);
        int eggs = player.getInventory().countItem(Items.EGG);
        record("UPGRADE171 " + (problems.isEmpty() && data.active().size() == 4 && egg != null && turned && eggs == 4
                ? "PASS" : "FAIL") + " problems=" + problems + " eggTurnIn=" + turned + " eggs=" + eggs
                + " expected: every affected copy saved by the 1.7.1 jar is upgraded in place, keeps its genuine progress"
                + " and deposits, starts the new hand-ins unpaid, and the Egg Hunt then takes six eggs");
    }

    private static void expectPaid(List<String> problems, ActiveQuest active, QuestDefinition def, int index, int paid) {
        int units = DeliveryLedger.units(def.objectives().get(index), active.progress(index));
        if (units != paid) {
            problems.add(active.questId().getPath() + "[" + index + "] paid " + units + " not " + paid);
        }
    }

    private static void expectCount(List<String> problems, ActiveQuest active, int index, int count) {
        if (active.progress(index).count() != count) {
            problems.add(active.questId().getPath() + "[" + index + "] count " + active.progress(index).count() + " not " + count);
        }
    }

    /** Called after the fixture's /reload has completed. */
    void afterReload() {
        if (reloadCopy == null) {
            return;
        }
        QuestDefinition def = reloadCopy.resolve(QuestRegistry.get(EGG_HUNT).orElseThrow());
        int units = DeliveryLedger.units(def.objectives().get(0), reloadCopy.progress(0));
        boolean paused = QuestDrift.drifted(reloadCopy, def);
        record("RELOAD-PAID " + (QuestRegistry.generation() != generationBeforeReload && units == 2 && !paused
                && reloadCopy.contentMigrations().size() == 1 ? "PASS" : "FAIL") + " generation " + generationBeforeReload
                + "->" + QuestRegistry.generation() + " paid=" + units + " paused=" + paused
                + " expected: /reload keeps the paid amount; nothing lost, duplicated or upgraded twice");
    }

    private void twoCopies() {
        Row row = row("RTTwoCopies", EGG_HUNT, null);
        ActiveQuest first = row.active;
        DeliveryLedger.credit(first.progress(0), DeliveryLedger.fingerprintOf(row.def().objectives().get(0)), 6, 6);
        ActiveQuest second = copyFor(row, EGG_HUNT, null);
        row.player.getInventory().setItem(0, new ItemStack(Items.EGG, 6));
        deliver(new Row(row.player, row.giver, row.data, second, EGG_HUNT), EGG_HUNT, 0, true);
        boolean secondGone = !row.data.active().contains(second);
        boolean firstKept = row.data.active().contains(first);
        record("TWO-COPIES " + (secondGone && firstKept && count(row, Items.EGG) == 0
                && row.data.history().completionCount(EGG_HUNT) == 1 ? "PASS" : "FAIL") + " paidCopyCompleted="
                + secondGone + " otherCopyKept=" + firstKept + " expected: Deliver & complete finishes the copy it paid,"
                + " never the other copy of the same quest");
    }

    /** Only when the row mounted a world datapack overriding Kindling with its 1.7.1 possession shape. */
    private void override() {
        String source = QuestRegistry.sourceOf(KINDLING).orElse("?");
        if (BuiltinPack.isBundledSource(source)) {
            record("OVERRIDE SKIPPED: no datapack overrides " + KINDLING + " in this row");
            return;
        }
        Row row = row("RTOverride", KINDLING, null);
        String old = BundledObjectiveMigrations.entry(KINDLING).orElseThrow().replacements().get(0).before();
        row.active.setObjectiveFingerprints(List.of(BundledObjectiveMigrations.fingerprint(old).orElseThrow()));
        ActiveQuest copy = roundTrip(row);
        QuestDefinition def = copy.resolve(QuestRegistry.get(KINDLING).orElseThrow());
        boolean marked = copy.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0);
        boolean paused = QuestDrift.drifted(copy, def);
        row.player.getInventory().setItem(0, new ItemStack(Items.STICK, 16));
        boolean turned = QuestManager.turnIn(row.player, row.giver, KINDLING);
        record("OVERRIDE " + (!marked && !paused && turned && count(row, Items.STICK) == 16 ? "PASS" : "FAIL")
                + " source=" + source + " upgraded=" + marked + " paused=" + paused + " turnIn=" + turned
                + " sticks=" + count(row, Items.STICK) + " expected: the datapack's own possession meaning stays"
                + " authoritative; no bundled upgrade is forced on it");
    }

    private void debugDelivery() {
        Row row = row("RTDebug", EGG_HUNT, null);
        copyFor(row, LEDGER, null);
        ActiveQuest paused = copyFor(row, EGG_HUNT, null);
        paused.setObjectiveFingerprints(List.of(BundledObjectiveMigrations.fingerprint(
                "{\"type\":\"mcaquests:obtain_item\",\"item\":\"minecraft:egg\",\"count\":5}").orElseThrow()));
        ActiveQuest upgraded = copyFor(row, INK, null);
        upgraded.setObjectiveFingerprints(List.of(BundledObjectiveMigrations.fingerprint(
                BundledObjectiveMigrations.entry(INK).orElseThrow().replacements().get(0).before()).orElseThrow()));
        // As a restart reads them: saved 1.7.1 shapes arrive on freshly loaded copies.
        roundTrip(new Row(row.player, row.giver, row.data, upgraded, INK));
        row.player.getInventory().setItem(0, new ItemStack(Items.EGG, 7));
        row.player.getInventory().setItem(1, new ItemStack(Items.PRISMARINE_CRYSTALS, 3));
        List<String> lines = new ArrayList<>();
        CommandSource capture = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                lines.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack stack = new CommandSourceStack(capture, row.player.position(), Vec2.ZERO, level, 4,
                "RTDebug", Component.literal("RTDebug"), server, row.player);
        server.getCommands().performPrefixedCommand(stack, "mcaquests debug delivery");
        String all = String.join("\n", lines);
        lines.forEach(line -> record("  debug> " + line));
        // The loaders spell the jar's pack differently (mod/mcaquests, or the jar's file name on Forge).
        String source = "source: " + QuestRegistry.sourceOf(EGG_HUNT).orElse("?");
        record("DEBUG-DELIVERY " + (all.contains("taken and used up") && all.contains("possession only (obtain_item)")
                && all.contains("paused:") && all.contains("upgraded in place") && all.contains(source)
                ? "PASS" : "FAIL") + " expected: a real hand-in, kept goods, a paused copy, an upgraded copy and"
                + " the pack source are each named");
    }

    // ------------------------------------------------------------------ plumbing

    private void record(String line) {
        sink.accept(line);
    }

    private record Row(FakePlayer player, Villager giver, PlayerQuestData data, ActiveQuest active, ResourceLocation id) {
        QuestDefinition def() {
            return active.resolve(QuestRegistry.get(id).orElseThrow());
        }
    }

    private Row row(String name, ResourceLocation questId, ResolvedTemplate template) {
        FakePlayer player = FakePlayerFactory.get(level, new GameProfile(
                UUID.nameUUIDFromBytes(("mcaqrt-172-" + name).getBytes(StandardCharsets.UTF_8)), name));
        // A compact grid inside the always-loaded spawn chunks: a giver outside them cannot be looked up by
        // UUID, which is what the Deliver button and MCA's Gift do.
        BlockPos pos = level.getSharedSpawnPos().offset(-6 - 4 * (spot % 6), 0, 6 + 4 * (spot / 6));
        spot++;
        Villager giver = villager(pos);
        // These test copies bypass the offer draw. Give them the profession the real draw requires.
        QuestRegistry.get(questId).orElseThrow().giver().professions().stream().findFirst()
                .flatMap(net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION::getOptional)
                .ifPresent(job -> giver.setVillagerData(giver.getVillagerData().setProfession(job)));
        player.moveTo(giver.getX() - 1.5, giver.getY(), giver.getZ(), 0, 0);
        player.getInventory().clearContent();
        PlayerQuestData data = QuestCapabilities.get(player).orElseThrow();
        new ArrayList<>(data.active()).forEach(data::remove);
        Row partial = new Row(player, giver, data, null, questId);
        return new Row(player, giver, data, copyFor(partial, questId, template), questId);
    }

    /** A copy recorded the way QuestManager.accept records one, without forcing an offer draw. */
    private ActiveQuest copyFor(Row row, ResourceLocation questId, ResolvedTemplate template) {
        QuestDefinition base = QuestRegistry.get(questId).orElseThrow(() -> new IllegalStateException(questId + " not loaded"));
        ActiveQuest probe = ActiveQuest.create(questId, row.giver.getUUID(), Component.literal("giver"),
                net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(
                        row.giver.getVillagerData().getProfession()), level.dimension().location(), level.getGameTime(),
                OptionalLong.of(level.getDayTime()), OptionalInt.empty(), 0, template, null);
        QuestDefinition resolved = probe.resolve(base);
        ActiveQuest active = ActiveQuest.create(questId, row.giver.getUUID(), Component.literal("giver"),
                net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(
                        row.giver.getVillagerData().getProfession()), level.dimension().location(), level.getGameTime(),
                OptionalLong.of(level.getDayTime()), OptionalInt.empty(), resolved.objectives().size(), template, null);
        QuestDrift.capture(active, active.resolve(base));
        row.data.add(active);
        return active;
    }

    /** The player's data saved and loaded again, as a restart reads it; returns the reloaded copy. */
    private ActiveQuest roundTrip(Row row) {
        int index = row.data.active().indexOf(row.active);
        net.minecraft.nbt.CompoundTag saved = row.data.save();
        row.data.load(saved);
        return row.data.active().get(index);
    }

    private void deliver(Row row, ResourceLocation questId, int objective, boolean thenComplete) {
        int revision = DeliveryLedger.units(row.def().objectives().get(objective), row.active.progress(objective));
        QuestManager.deliver(row.player, row.giver.getUUID(), DeliveryRequest.fromMenuPacket(row.active.instance(), questId,
                objective, row.giver.getUUID(), DeliveryRequest.ALL_UNITS, IntSets.EMPTY_SET, revision, UUID.randomUUID()),
                thenComplete);
    }

    /** MCA's own Gift gesture, through its command handler and therefore through the real mixin. */
    private Object gift(Row row) throws Exception {
        Object handler = row.giver.getClass().getMethod("getInteractions").invoke(row.giver);
        java.lang.reflect.Method handle = handler.getClass().getMethod("handle",
                net.minecraft.server.level.ServerPlayer.class, String.class);
        row.player.setItemInHand(InteractionHand.MAIN_HAND, row.player.getInventory().getItem(0));
        return handle.invoke(handler, row.player, "gift");
    }

    private Villager villager(BlockPos pos) {
        return villager(pos, null);
    }

    private Villager villager(BlockPos pos, UUID id) {
        Entity entity = EntityType.byString("mca:female_villager").map(t -> t.create(level)).orElse(null);
        if (!(entity instanceof Villager villager)) {
            throw new IllegalStateException("MCA villager could not be created: " + entity);
        }
        if (id != null) {
            villager.setUUID(id); // the giver the saved copies name, when its chunk did not load with the world
        }
        villager.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.COMMAND, null);
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.NONE));
        level.addFreshEntity(villager);
        spawned.add(villager);
        return villager;
    }

    private static int count(Row row, Item item) {
        return row.player.getInventory().countItem(item);
    }

    private static ResourceLocation mcaq(String path) {
        return ResourceLocation.fromNamespaceAndPath("mcaquests", path);
    }
}
