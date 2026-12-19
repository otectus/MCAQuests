package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.TurnInMode;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.quest.guidance.GuidancePlanner;
import dev.otectus.mcaquests.quest.guidance.GuidanceService;
import dev.otectus.mcaquests.quest.guidance.GuidanceSnapshot;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.GuidanceSelection;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The Wayfinder (1.9.0) Milestone A rows, on a production server with real MCA villagers, the real planner
 * and the hand-in's own predicates (part of the single run). Never shipped.
 *
 * <ul>
 *   <li>{@code WAYFINDER-OFF} (W01): guidance off sends no place for any task and outlines nobody, while
 *       every task still says what to do.</li>
 *   <li>{@code WAYFINDER-FOCUS} (W02): a followed quest with nowhere to point keeps the marker slot; the
 *       quest beside it that could point somewhere is not substituted.</li>
 *   <li>{@code WAYFINDER-TURNIN} (W03): for every hand-in mode, with the giver loaded and missing, guidance
 *       points at a villager {@link QuestManager#canTurnInAt} accepts, whenever one is in reach.</li>
 *   <li>{@code WAYFINDER-ROUTE} (W04): a trip to the Nether, the End and a dimension the mod cannot route
 *       to always carries an instruction and an explicit route state, and no portal is invented.</li>
 *   <li>{@code WAYFINDER-PAUSED} (W05): a copy paused by a changed definition points nowhere and outlines
 *       nobody, while an unpaused copy of the same quest does point.</li>
 *   <li>{@code WAYFINDER-SHARED-STOCK} (W21): two delivery rows that each read done on the same eight bread
 *       show the sixteen they need together, from the reservation the hand-in uses. The loader refuses two
 *       rows for one item in a datapack quest, so the case is reached the way a world reaches it: a
 *       template whose two item variables were both rolled to bread.</li>
 *   <li>{@code WAYFINDER-WITHHELD} (G42): a place the pack withholds is neither sent nor outlined, while the
 *       same errand without the block is.</li>
 * </ul>
 */
final class WayfinderRows {

    private static final ResourceLocation TALK = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_talk");
    private static final ResourceLocation DELIVER = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_deliver");
    private static final ResourceLocation TWO_GIFTS = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_wf_two_gifts");
    private static final ResourceLocation STANDARD = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_wf_standard");
    private static final ResourceLocation WITHHELD = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_wf_withheld");
    private static final ResourceLocation CARTOGRAPHER = ResourceLocation.withDefaultNamespace("cartographer");
    /** How far guidance looks for somebody to hand a quest to (TurnInCandidates.RADIUS). */
    private static final double HAND_IN_RADIUS = 48.0D;

    private final ServerLevel level;
    private final Consumer<String> sink;
    private final List<Entity> spawned = new ArrayList<>();
    private BlockPos base;
    /** A cartographer: the giver of every "giver loaded" copy. */
    private Villager giver;
    /** Another cartographer, farther off. */
    private Villager colleague;
    private Villager farmer;

    /** Where the rows stand: more than the hand-in radius away from every other row's villagers. */
    private static BlockPos origin(ServerLevel level) {
        return level.getSharedSpawnPos().offset(-96, 0, 96);
    }

    /**
     * Forces the chunks the rows use, some ticks before they run, so a villager spawned there is tracked
     * as soon as it is added and can be found by the lookups guidance makes. Released by {@link #run}.
     */
    static void prepare(MinecraftServer server) {
        forceChunks(server.overworld(), true);
    }

    private static void forceChunks(ServerLevel level, boolean force) {
        BlockPos origin = origin(level);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced((origin.getX() >> 4) + dx, (origin.getZ() >> 4) + dz, force);
            }
        }
    }

    WayfinderRows(MinecraftServer server, Consumer<String> sink) {
        this.level = server.overworld();
        this.sink = sink;
    }

    void run() {
        try {
            // Loaded since tick 20 (prepare), and more than the hand-in radius away from every other
            // row's villagers.
            base = surface(origin(level));
            giver = spawn(base.offset(3, 0, 0), VillagerProfession.CARTOGRAPHER);
            colleague = spawn(base.offset(10, 0, 0), VillagerProfession.CARTOGRAPHER);
            farmer = spawn(base.offset(6, 0, 4), VillagerProfession.FARMER);
            if (giver == null || colleague == null || farmer == null) {
                sink.accept("WAYFINDER SKIPPED: could not spawn MCA villagers");
                return;
            }
            row("WAYFINDER-OFF", this::off);
            row("WAYFINDER-FOCUS", this::focus);
            row("WAYFINDER-TURNIN", this::turnIn);
            row("WAYFINDER-ROUTE", this::routes);
            row("WAYFINDER-PAUSED", this::paused);
            row("WAYFINDER-SHARED-STOCK", this::sharedStock);
            row("WAYFINDER-WITHHELD", this::withheld);
        } finally {
            // Nobody left standing for the rows that follow, the guidance timings above all.
            spawned.forEach(Entity::discard);
            forceChunks(level, false);
        }
    }

    /** Runs one row; a row that throws is a failed row, not an end to the others. */
    private void row(String name, Runnable body) {
        try {
            body.run();
        } catch (Throwable failure) {
            sink.accept(name + " FAIL threw " + failure);
            for (StackTraceElement element : failure.getStackTrace()) {
                if (element.getClassName().startsWith("dev.otectus")) {
                    sink.accept("  at " + element);
                }
            }
        }
    }

    // ------------------------------------------------------------------ W01: off is off

    private void off() {
        RtPlayer player = player(1, "RTWayOff");
        PlayerQuestData data = data(player);
        ActiveQuest talk = hold(data, TALK, giver.getUUID());
        ActiveQuest deliver = hold(data, DELIVER, giver.getUUID());
        data.setSelection(GuidanceSelection.AUTO);
        GuidanceSnapshot auto = GuidanceService.snapshot(player, level, data);
        Optional<LivingEntity> autoOutline = GuidanceService.update(player, level, data);
        data.setSelection(GuidanceSelection.OFF);
        GuidanceSnapshot off = GuidanceService.snapshot(player, level, data);
        Optional<LivingEntity> offOutline = GuidanceService.update(player, level, data);
        boolean everyTaskAnswers = off.tasks().size() == 2
                && off.tasks().stream().noneMatch(task -> task.action().getString().isBlank());
        boolean pass = !auto.all().isEmpty() && autoOutline.isPresent()
                && off.mode() == GuidanceMode.OFF && off.primary() < 0 && off.all().isEmpty()
                && offOutline.isEmpty() && everyTaskAnswers;
        sink.accept("wayfinder off: under auto " + auto.all().size() + " place(s), primary " + auto.primary()
                + ", outline " + name(autoOutline.orElse(null)) + "; under off mode " + off.mode() + ", primary "
                + off.primary() + ", places " + off.all().size() + ", outline " + name(offOutline.orElse(null))
                + ", tasks " + off.tasks().stream().map(WayfinderRows::describe).toList());
        sink.accept("WAYFINDER-OFF " + verdict(pass) + " expected: with guidance off no task carries a place and"
                + " nobody is outlined, while every task still says what to do; auto marks and outlines (W01)");
        data.remove(talk);
        data.remove(deliver);
    }

    // ------------------------------------------------------------------ W02: no substitution

    private void focus() {
        RtPlayer player = player(2, "RTWayFocus");
        PlayerQuestData data = data(player);
        // The goods are missing and there is no source: nowhere to point.
        ActiveQuest deliver = hold(data, DELIVER, giver.getUUID());
        // A cartographer stands three blocks away: somewhere to point.
        ActiveQuest talk = hold(data, TALK, giver.getUUID());
        data.setSelection(GuidanceSelection.quest(deliver, ""));
        GuidanceSnapshot snapshot = GuidanceService.snapshot(player, level, data);
        Optional<LivingEntity> outline = GuidanceService.update(player, level, data);
        TaskGuide primary = snapshot.primaryTask().orElse(null);
        TaskGuide other = taskOf(snapshot, talk);
        boolean pass = snapshot.mode() == GuidanceMode.FOCUS && primary != null
                && primary.instanceKey().equals(QuestManager.logInstanceKey(deliver))
                && primary.target().isEmpty() && !primary.action().getString().isBlank()
                && snapshot.primaryGuidance().isEmpty() && outline.isEmpty()
                && other != null && other.target().isPresent();
        sink.accept("wayfinder focus: primary " + describe(primary) + "; the other quest " + describe(other)
                + "; outline " + name(outline.orElse(null)));
        sink.accept("WAYFINDER-FOCUS " + verdict(pass) + " expected: the followed quest keeps the marker slot with"
                + " its own explanation and no place, and the other quest's place is not substituted (W02)");
        data.remove(deliver);
        data.remove(talk);
    }

    // ------------------------------------------------------------------ W03: every hand-in mode

    private void turnIn() {
        RtPlayer player = player(3, "RTWayTurnIn");
        PlayerQuestData data = data(player);
        List<String> cases = new ArrayList<>();
        boolean pass = true;
        for (TurnInMode mode : List.of(TurnInMode.ORIGINAL_GIVER, TurnInMode.SAME_PROFESSION,
                TurnInMode.SPECIFIED_PROFESSION, TurnInMode.ANY_VILLAGER)) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_wf_turnin_" + mode.name().toLowerCase(Locale.ROOT));
            QuestDefinition def = definition(id);
            for (boolean giverLoaded : new boolean[] {true, false}) {
                ActiveQuest copy = hold(data, id, giverLoaded ? giver.getUUID() : UUID.randomUUID());
                copy.progress(0).setCount(1); // the one objective is done: only the hand-in is left
                GuidancePlanner.Plan plan = plan(player, data, copy);
                TaskGuide task = plan.task();
                // Who the hand-in itself would take, among the loaded villagers in reach.
                List<LivingEntity> accepted = level.getEntitiesOfClass(LivingEntity.class,
                        player.getBoundingBox().inflate(HAND_IN_RADIUS),
                        entity -> entity.isAlive() && McaCompat.isMcaVillager(entity)
                                && QuestManager.canTurnInAt(copy, def, entity));
                Entity pointed = entityOf(task.target());
                // The giver first when the hand-in takes them, otherwise the nearest who can.
                Entity expected = giverLoaded && QuestManager.canTurnInAt(copy, def, giver) ? giver
                        : accepted.stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(player)))
                        .orElse(null);
                Entity named = switch (mode) {
                    case ORIGINAL_GIVER -> giverLoaded ? giver : accepted.isEmpty() ? null : giver;
                    case SAME_PROFESSION, ANY_VILLAGER -> giver; // the giver, or the nearest cartographer
                    case SPECIFIED_PROFESSION -> farmer;
                    default -> null;
                };
                boolean ok = QuestManager.isComplete(player, def, copy) && task.ready()
                        && task.verb() == GuideVerb.RETURN
                        && (pointed == null || QuestManager.canTurnInAt(copy, def, pointed))
                        && (accepted.isEmpty() ? task.location() != LocationState.LIVE
                        : pointed != null && task.location() == LocationState.LIVE)
                        && pointed == expected && pointed == named
                        && plan.villager().map(villager -> villager == pointed).orElse(pointed == null)
                        && !task.action().getString().isBlank();
                pass &= ok;
                cases.add(mode.name().toLowerCase(Locale.ROOT) + (giverLoaded ? "/giver loaded" : "/giver missing")
                        + ": accepted " + accepted.size() + ", pointed " + name(pointed) + ", "
                        + task.location() + (ok ? "" : " WRONG (expected " + name(expected) + ")"));
                data.remove(copy);
            }
        }
        sink.accept("wayfinder hand-in: " + String.join("; ", cases));
        sink.accept("WAYFINDER-TURNIN " + verdict(pass) + " expected: for every hand-in mode, with the giver loaded"
                + " and missing, guidance points at a villager the hand-in accepts whenever one is in reach, the"
                + " giver first, and at nobody otherwise (W03)");
    }

    // ------------------------------------------------------------------ W04: a route is never silent

    private void routes() {
        RtPlayer player = player(4, "RTWayRoute");
        PlayerQuestData data = data(player);
        List<String> cases = new ArrayList<>();
        boolean pass = true;
        for (String path : List.of("rt_wf_nether", "rt_wf_end", "rt_wf_nowhere")) {
            ActiveQuest copy = hold(data, ResourceLocation.fromNamespaceAndPath("mcaqrt", path), giver.getUUID());
            data.setSelection(GuidanceSelection.quest(copy, ""));
            GuidanceSnapshot snapshot = GuidanceService.snapshot(player, level, data);
            TaskGuide task = taskOf(snapshot, copy);
            boolean said = task != null && !task.action().getString().isBlank();
            boolean ok = said && (task.target().isPresent()
                    ? !fabricatedPortal(task.target().get())
                    : task.location() != LocationState.NONE && task.detail().isPresent());
            ok &= switch (path) {
                // A flat world without structures has no portal and no stronghold yet.
                case "rt_wf_nether" -> task != null && task.location() == LocationState.UNKNOWN;
                case "rt_wf_end" -> task != null && (task.location() == LocationState.SEARCHING
                        || task.location() == LocationState.DEFERRED || task.location() == LocationState.UNKNOWN
                        || task.location() == LocationState.APPROXIMATE);
                default -> task != null && task.location() == LocationState.UNSUPPORTED;
            };
            // The test dimension is absent from the registry. The availability gate precedes routing.
            if (path.equals("rt_wf_nowhere")) {
                ok = said && task.execution() == ExecutionStatus.UNAVAILABLE && task.target().isEmpty()
                        && task.detail().isPresent() && task.location() == LocationState.NONE;
            }
            pass &= ok;
            cases.add(path + ": " + describe(task) + (ok ? "" : " WRONG"));
            data.remove(copy);
        }
        sink.accept("wayfinder routes: " + String.join("; ", cases));
        sink.accept("WAYFINDER-ROUTE " + verdict(pass) + " expected: a trip to the Nether, the End and an unroutable"
                + " dimension each says what to do and how well the way is known, and no portal is invented (W04)");
    }

    /** A portal leg that names a place where no portal stands. */
    private boolean fabricatedPortal(GuidanceTarget target) {
        if (target.kind() != dev.otectus.mcaquests.quest.guidance.GuidanceKind.PORTAL) {
            return false;
        }
        BlockPos pos = target.pos();
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-2, -2, -2), pos.offset(2, 2, 2))) {
            if (level.getBlockState(near).is(Blocks.NETHER_PORTAL) || level.getBlockState(near).is(Blocks.END_PORTAL)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ W05: paused is paused

    private void paused() {
        RtPlayer player = player(5, "RTWayPaused");
        PlayerQuestData data = data(player);
        QuestDefinition def = definition(TALK);
        ActiveQuest live = hold(data, TALK, giver.getUUID());
        GuidancePlanner.Plan livePlan = plan(player, data, live);
        data.remove(live);
        ActiveQuest drifted = hold(data, TALK, giver.getUUID());
        // Accepted against an objective that is no longer the one in the definition.
        drifted.setObjectiveFingerprints(List.of("rt-wayfinder-drifted"));
        GuidancePlanner.Plan pausedPlan = plan(player, data, drifted);
        TaskGuide task = pausedPlan.task();
        boolean pass = livePlan.task().target().isPresent()
                && QuestManager.executionGate(player, def, drifted).isPresent()
                && task.execution() == ExecutionStatus.PAUSED && task.verb() == GuideVerb.PAUSED
                && task.target().isEmpty() && pausedPlan.villager().isEmpty()
                && !task.action().getString().isBlank();
        sink.accept("wayfinder paused: unpaused copy " + describe(livePlan.task()) + "; paused copy " + describe(task)
                + ", outline " + name(pausedPlan.villager().orElse(null)));
        sink.accept("WAYFINDER-PAUSED " + verdict(pass) + " expected: a copy paused by a changed definition says why,"
                + " points nowhere and outlines nobody, while the same quest unpaused points at a cartographer (W05)");
        data.remove(drifted);
    }

    // ------------------------------------------------------------------ W21: rows sharing one stack

    private void sharedStock() {
        RtPlayer player = player(6, "RTWayStock");
        PlayerQuestData data = data(player);
        player.getInventory().add(new ItemStack(Items.BREAD, 8));
        // Each variable is rolled on its own at offer time, so both landing on bread is an ordinary roll.
        java.util.Map<String, dev.otectus.mcaquests.quest.template.ResolvedValue> rolled = new java.util.LinkedHashMap<>();
        ResourceLocation breadId = ResourceLocation.withDefaultNamespace("bread");
        rolled.put("first", new dev.otectus.mcaquests.quest.template.ResolvedValue.IdValue(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, breadId));
        rolled.put("second", new dev.otectus.mcaquests.quest.template.ResolvedValue.IdValue(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, breadId));
        QuestDefinition base = definition(TWO_GIFTS);
        ActiveQuest copy = ActiveQuest.create(TWO_GIFTS, giver.getUUID(), Component.literal("RT Giver"), CARTOGRAPHER,
                level.dimension().location(), level.getGameTime(), 2,
                new dev.otectus.mcaquests.quest.template.ResolvedTemplate(rolled));
        QuestDefinition def = copy.resolve(base);
        QuestDrift.capture(copy, def);
        data.add(copy);
        if (def.objectives().size() != 2) {
            sink.accept("WAYFINDER-SHARED-STOCK FAIL the template resolved to " + def.objectives().size() + " rows");
            data.remove(copy);
            return;
        }
        boolean rowsDone = def.objectives().get(0).isSatisfied(player, copy.progress(0))
                && def.objectives().get(1).isSatisfied(player, copy.progress(1));
        boolean complete = QuestManager.isComplete(player, def, copy);
        List<QuestManager.ItemDeficit> deficits = QuestManager.aggregateDeficits(player, def, copy);
        TaskGuide task = plan(player, data, copy).task();
        QuestManager.ItemDeficit bread = deficits.isEmpty() ? null : deficits.get(0);
        boolean pass = rowsDone && !complete && deficits.size() == 1 && bread.item() == Items.BREAD
                && bread.needed() == 16 && bread.deliverable() == 8 && bread.missing() == 8
                && task.verb() == GuideVerb.GATHER && task.execution() == ExecutionStatus.BLOCKED
                && !task.ready() && task.detail().isPresent();
        sink.accept("wayfinder shared stock: each row done " + rowsDone + ", quest complete " + complete
                + ", deficits " + deficits.stream().map(deficit -> deficit.needed() + " needed / "
                + deficit.deliverable() + " deliverable").toList() + "; task " + describe(task));
        sink.accept("WAYFINDER-SHARED-STOCK " + verdict(pass) + " expected: two rows that each read done on the same"
                + " 8 bread are not a finished quest; the task asks for 8 more and says 16 are needed together (W21)");
        data.remove(copy);
    }

    // ------------------------------------------------------------------ G42: a withheld place

    private void withheld() {
        RtPlayer player = player(7, "RTWayReveal");
        PlayerQuestData data = data(player);
        player.getInventory().add(new ItemStack(Items.APPLE, 2));
        ActiveQuest standard = hold(data, STANDARD, giver.getUUID());
        ActiveQuest withheld = hold(data, WITHHELD, giver.getUUID());
        GuidancePlanner.Plan open = plan(player, data, standard);
        GuidancePlanner.Plan hidden = plan(player, data, withheld);
        data.setSelection(GuidanceSelection.quest(withheld, ""));
        GuidanceSnapshot snapshot = GuidanceService.snapshot(player, level, data);
        Optional<LivingEntity> outline = GuidanceService.update(player, level, data);
        TaskGuide sent = taskOf(snapshot, withheld);
        boolean pass = open.task().target().isPresent() && open.villager().isPresent()
                && hidden.task().target().isEmpty() && hidden.task().location() == LocationState.WITHHELD
                && hidden.villager().isEmpty()
                && sent != null && sent.target().isEmpty() && snapshot.primaryGuidance().isEmpty()
                && outline.isEmpty();
        sink.accept("wayfinder withheld: standard " + describe(open.task()) + ", outline "
                + name(open.villager().orElse(null)) + "; withheld " + describe(hidden.task()) + ", outline "
                + name(hidden.villager().orElse(null)) + "; sent while followed " + describe(sent)
                + ", outline " + name(outline.orElse(null)));
        sink.accept("WAYFINDER-WITHHELD " + verdict(pass) + " expected: a place the pack withholds is not sent and its"
                + " person is not outlined, while the same errand without the block is pointed at and outlined (G42)");
        data.remove(standard);
        data.remove(withheld);
    }

    // ------------------------------------------------------------------ helpers

    private RtPlayer player(int n, String name) {
        RtPlayer player = new RtPlayer(level, new GameProfile(
                UUID.fromString(String.format("7a7a7a7a-0000-4000-8000-%012x", 0xF900L + n)), name));
        player.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 0);
        return player;
    }

    private static PlayerQuestData data(RtPlayer player) {
        return QuestCapabilities.get(player).orElseThrow(() -> new IllegalStateException("no quest data"));
    }

    private static QuestDefinition definition(ResourceLocation id) {
        return QuestRegistry.get(id).orElseThrow(() -> new IllegalStateException("quest " + id + " is not loaded"));
    }

    private ActiveQuest hold(PlayerQuestData data, ResourceLocation id, UUID giverId) {
        QuestDefinition def = definition(id);
        ActiveQuest copy = ActiveQuest.create(id, giverId, Component.literal("RT Giver"), CARTOGRAPHER,
                level.dimension().location(), level.getGameTime(), def.objectives().size(), null);
        QuestDrift.capture(copy, def);
        data.add(copy);
        return copy;
    }

    private GuidancePlanner.Plan plan(RtPlayer player, PlayerQuestData data, ActiveQuest copy) {
        return GuidancePlanner.plan(player, level, data, copy, "", false, GuidancePlanner.playerName(player));
    }

    private static TaskGuide taskOf(GuidanceSnapshot snapshot, ActiveQuest copy) {
        return snapshot.task(QuestManager.logInstanceKey(copy)).orElse(null);
    }

    private Entity entityOf(Optional<GuidanceTarget> target) {
        return target.flatMap(place -> place.entityId().stream().boxed().findFirst()).map(level::getEntity).orElse(null);
    }

    private Villager spawn(BlockPos pos, VillagerProfession profession) {
        Entity entity = EntityType.byString("mca:male_villager").map(type -> type.create(level)).orElse(null);
        if (!(entity instanceof Villager villager)) {
            sink.accept("wayfinder: could not create mca:male_villager: " + entity);
            return null;
        }
        villager.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.COMMAND, null);
        villager.setVillagerData(villager.getVillagerData().setProfession(profession));
        level.addFreshEntity(villager);
        spawned.add(villager);
        return villager;
    }

    private BlockPos surface(BlockPos pos) {
        level.getChunk(pos.getX() >> 4, pos.getZ() >> 4); // never stand in an unloaded chunk
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos);
    }

    private String name(Entity entity) {
        if (entity == null) {
            return "nobody";
        }
        String who = entity == giver ? "the giver" : entity == colleague ? "the other cartographer"
                : entity == farmer ? "the farmer" : "an unexpected villager";
        return who + " (" + McaCompat.getProfessionId(entity).map(ResourceLocation::getPath).orElse("?") + ")";
    }

    private static String describe(TaskGuide task) {
        if (task == null) {
            return "absent";
        }
        return task.verb() + "/" + task.execution() + "/" + task.location()
                + task.target().map(place -> " at " + place.pos().toShortString()).orElse(" no place")
                + " \"" + task.action().getString() + "\""
                + task.detail().map(line -> " (" + line.getString() + ")").orElse("");
    }

    private static String verdict(boolean pass) {
        return pass ? "PASS" : "FAIL";
    }
}
