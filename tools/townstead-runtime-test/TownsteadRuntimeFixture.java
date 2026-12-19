package dev.otectus.mcaquests.townsteadfixture;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.NeedMutation;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadMutationResult;
import dev.otectus.mcaquests.compat.TownsteadNeedLevelView;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import dev.otectus.mcaquests.compat.TownsteadSettingsView;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.IntegrationRequirements;
import dev.otectus.mcaquests.quest.OfferFilters;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import dev.otectus.mcaquests.quest.TownsteadContextLines;
import dev.otectus.mcaquests.quest.TownsteadFeatureGates;
import dev.otectus.mcaquests.quest.objective.TownsteadBuildingRegisteredObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.townstead.TownsteadChroniclePolicy;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.OfferSession;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec2;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.minecraft.core.registries.BuiltInRegistries;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Disposable runtime test mod for the Townstead binding. Never included in the MCA: Quests release
 * JAR. Runs on a dedicated server with no player: spawns one MCA villager at spawn, waits for
 * Townstead to attach, then reads and writes through whichever bridge bound and writes every
 * outcome to {@code townstead-fixture-results.txt} in the server directory. The same fixture runs
 * against a Townstead 0.7.x (reflective bridge) and 0.8 (typed bridge), so the two can be compared.
 */
@Mod("mcaquests_townstead_fixture")
public final class TownsteadRuntimeFixture {

    private MinecraftServer server;
    private int tick;
    private Entity villager;
    private volatile boolean collapseEventSeen;
    private boolean done;

    public TownsteadRuntimeFixture() {
        if (!Boolean.getBoolean("mcaquests.townstead.fixture")) {
            throw new IllegalStateException("Fixture requires explicit opt-in (-Dmcaquests.townstead.fixture=true)");
        }
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void started(ServerStartedEvent event) {
        server = event.getServer();
        report("server started; fixture armed");
    }

    @SubscribeEvent
    public void tick(ServerTickEvent.Post event) {
        if (server == null || done) {
            return;
        }
        tick++;
        try {
            TownsteadBridge bridge = TownsteadBridge.Holder.get();
            ServerLevel level = server.overworld();
            if (tick == 40) {
                report("bridge status=" + bridge.status() + " binding=" + bridge.bindingPath() + " variant="
                        + bridge.variant().orElse("?") + " version=" + bridge.detectedVersion() + " capabilities="
                        + bridge.capabilities().size() + "/" + TownsteadCapability.values().length
                        + " unresolved=" + bridge.unresolvedMembers());
                subscribeToCollapseEvent();
            }
            if (tick == 60) {
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                        .getOptional(ResourceLocation.fromNamespaceAndPath("mca", "male_villager")).orElse(null);
                if (type == null) {
                    report("FAIL no mca:male_villager entity type");
                    finish();
                    return;
                }
                BlockPos spawn = level.getSharedSpawnPos();
                villager = type.create(level);
                villager.setPos(spawn.getX() + 0.5D, spawn.getY() + 1.0D, spawn.getZ() + 0.5D);
                level.addFreshEntity(villager);
                report("spawned " + villager.getType() + " at " + spawn);
            }
            if (tick == 260) {
                report("203 resident assignment " + dev.otectus.mcaquests.quest.target.ResidentSite.read(villager, true));
                Optional<TownsteadVillagerView> view = bridge.villager(villager);
                report("read villager present=" + view.isPresent()
                        + view.map(v -> " hunger=" + v.needs().hunger() + " fatigue=" + v.needs().fatigue()
                                + " energy=" + v.needs().energy() + " collapsed=" + v.needs().collapsed()
                                + " gated=" + v.needs().gated() + " profession='" + v.professionId() + "'"
                                + " stage='" + v.lifeStage() + "'").orElse(""));
                report("calendar present=" + bridge.calendar(server).isPresent()
                        + " track(minecraft:farmer)=" + bridge.professionTrack("minecraft:farmer")
                        + " knownSkills=" + bridge.knownSkillIds().size());
            }
            if (tick == 280) {
                report("hunger -10 -> " + describe(bridge.changeNeeds(villager,
                        NeedMutation.delta(NeedMutation.Need.HUNGER, -10))));
                report("fatigue target 3 -> " + describe(bridge.changeNeeds(villager,
                        NeedMutation.target(NeedMutation.Need.FATIGUE, 3))));
                report("thirst +1 -> " + describe(bridge.changeNeeds(villager,
                        NeedMutation.delta(NeedMutation.Need.THIRST, 1))));
                report("xp farmer +25 -> " + describe(bridge.awardProfessionXp(villager, "minecraft:farmer", 25, true)));
                // Scenario 5, the daily-cap half: a request past the cap lands capped. On 0.7.x and the 0.8
                // prerelease the next one is refused outright; Townstead 0.8.0's cap is soft, landing the
                // track's over_cap_percent (25 by default) of whatever goes past it. The day-boundary half
                // still needs a real clock and a client.
                report("xp farmer +100000 (past any cap) -> " + describe(bridge.awardProfessionXp(villager,
                        "minecraft:farmer", 100000, true)));
                report("xp farmer +25 again -> " + describe(bridge.awardProfessionXp(villager, "minecraft:farmer", 25, true)));
                report("learn unknown skill -> " + describe(bridge.learnSkill(villager,
                        ResourceLocation.fromNamespaceAndPath("mcaquests", "no_such_skill"), false)));
                // Scenario 6: a skill reward applied twice is an idempotent success, then forgettable.
                Optional<ResourceLocation> known = bridge.knownSkillIds().stream().sorted().findFirst();
                report("known skill=" + known.map(ResourceLocation::toString).orElse("none"));
                if (known.isPresent()) {
                    report("learn known (force) -> " + describe(bridge.learnSkill(villager, known.get(), true)));
                    report("learn known again -> " + describe(bridge.learnSkill(villager, known.get(), true)));
                    report("has known=" + bridge.hasSkill(villager, known.get()) + " learned=" + bridge.learnedSkills(villager));
                    report("forget known -> " + describe(bridge.forgetSkill(villager, known.get())));
                    report("forget known again -> " + describe(bridge.forgetSkill(villager, known.get())));
                }
            }
            if (tick == 300) {
                Optional<TownsteadVillagerView> view = bridge.villager(villager);
                report("re-read hunger=" + view.map(v -> String.valueOf(v.needs().hunger())).orElse("?")
                        + " fatigue=" + view.map(v -> String.valueOf(v.needs().fatigue())).orElse("?"));
                report("energy target 0 (collapse) -> " + describe(bridge.changeNeeds(villager,
                        NeedMutation.target(NeedMutation.Need.ENERGY, 0))));
            }
            if (tick >= 320 && tick <= 680) {
                release182(bridge, level);
            }
            if (tick == 700) {
                Optional<TownsteadVillagerView> view = bridge.villager(villager);
                report("after collapse push: collapsed=" + view.map(v -> String.valueOf(v.needs().collapsed())).orElse("?")
                        + " townstead collapse event seen by fixture=" + collapseEventSeen);
                // The probe reads the villager nearest the player running it, so the fixture's player runs all
                // three, beside the villager, through a source that copies every line into the results.
                runCaptured(capturingSource(level, villager), "mcaquests compat townstead status");
                runCaptured(capturingSource(level, villager), "mcaquests compat townstead probe");
                if (resident != null) {
                    report("(probe again, beside the resident of village " + home + ")");
                    runCaptured(capturingSource(level, resident), "mcaquests compat townstead probe");
                }
                runCaptured(capturingSource(level, villager), "mcaquests validate");
                report("DONE");
                finish();
            }
        } catch (Throwable error) {
            report("FAIL tick " + tick + " " + error);
            finish();
        }
    }

    // ------------------------------------------------------------------ 1.8.2 (Townstead 0.8.0 release)

    private Entity resident;
    private OptionalInt home = OptionalInt.empty();
    private FakePlayer player;
    private BlockPos villageFloor;
    private BlockPos penFencePos;
    private BlockPos penInteriorPos;

    /**
     * The 1.8.2 surface against whichever Townstead is installed: capability health against what the binding
     * offers, world settings and a live switch, careers, need bands, a real MCA village (buildings, worksites,
     * stock, politics), hangout venues, a Chronicle story, player career XP, and the new content's gates. On
     * 0.7.x each read answers empty and says so, which is itself the expected degradation.
     */
    private void release182(TownsteadBridge bridge, ServerLevel level) throws Exception {
        ResourceLocation dimension = level.dimension().location();
        if (tick == 320) {
            Set<TownsteadCapability> offered = bridge.offeredCapabilities();
            Set<TownsteadCapability> bound = bridge.capabilities();
            Set<TownsteadCapability> missing = EnumSet.noneOf(TownsteadCapability.class);
            offered.stream().filter(c -> !bound.contains(c)).forEach(missing::add);
            report("182 capabilities bound=" + bound.size() + " offered=" + offered.size() + " all="
                    + TownsteadCapability.values().length + " missingOfOffered=" + missing + " status=" + bridge.status()
                    + " unresolved=" + bridge.unresolvedMembers());
            Optional<TownsteadSettingsView> settings = bridge.settings(server);
            report("182 settings present=" + settings.isPresent() + settings.map(s -> " known=" + s.known()
                    + " systems=" + s.systems() + " disabled=" + s.disabled() + " needSwitch=" + s.needSwitch()).orElse(""));
            report("182 availability known=" + TownsteadFeatureAvailability.settingsKnown() + " careers="
                    + TownsteadFeatureAvailability.systemEnabled("careers") + " work="
                    + TownsteadFeatureAvailability.systemEnabled("work") + " chronicles="
                    + TownsteadFeatureAvailability.systemEnabled("chronicles") + " politics="
                    + TownsteadFeatureAvailability.systemEnabled("politics") + " thirst="
                    + TownsteadFeatureAvailability.needEnabled(TownsteadNeedLevelView.THIRST) + " temperature="
                    + TownsteadFeatureAvailability.needEnabled(TownsteadNeedLevelView.TEMPERATURE));
            List<String> careers = bridge.professionIds();
            report("182 careers count=" + careers.size() + " ids=" + careers);
            report("182 career def farmer=" + bridge.professionDefinition("minecraft:farmer")
                    .map(d -> d.id() + " ranks=" + d.levelNames() + " aliases=" + d.aliases() + " track="
                            + d.track().map(t -> "maxTier " + t.maxTier()).orElse("none")).orElse("none")
                    + " canonical('farmer')=" + TownsteadCareers.canonical("farmer")
                    + " canonical('fisherman')=" + TownsteadCareers.canonical("fisherman")
                    + " rank(farmer,2)=" + TownsteadCareers.rank("minecraft:farmer", 2).getString());
            report("182 villager career=" + bridge.career(villager).map(c -> "primary=" + c.primaryVocation().orElse("-")
                    + " acquired=" + c.acquiredCareers() + " progress=" + c.progress()).orElse("none"));
            report("182 villager current career=" + TownsteadCareers.current(villager, new TownsteadEvaluation())
                    + " (profession '" + bridge.villager(villager).map(TownsteadVillagerView::professionId).orElse("?")
                    + "'; the jobless practise none)");
            report("182 villager careerProgress(farmer)=" + bridge.careerProgress(villager, "minecraft:farmer")
                    .map(Object::toString).orElse("none") + " TownsteadCareers.read=" + TownsteadCareers.read(villager,
                    "minecraft:farmer", new TownsteadEvaluation()).map(Object::toString).orElse("none"));
            Optional<TownsteadNeedsView> needs = bridge.needs(villager);
            report("182 need levels=" + needs.map(n -> n.levels().values().stream().map(l -> l.needId() + ":" + l.band()
                    + "(" + l.value() + " in " + l.min() + ".." + l.max() + ", neutral " + l.neutral()
                    + (l.crisis() ? ", crisis" : "") + (l.enabled() ? "" : ", not simulated") + ")").toList().toString())
                    .orElse("none") + " gated=" + needs.map(n -> String.valueOf(n.gated())).orElse("?")
                    + " temperatureC=" + needs.map(n -> String.valueOf(n.temperature())).orElse("?"));
            report("182 hangout venues=" + bridge.hangoutVenueIds() + " visit(villager)="
                    + bridge.hangoutVisit(villager).map(Object::toString).orElse("none"));
            report("182 chronicle policies loaded=" + TownsteadChroniclePolicy.count());
            for (String quest : new String[]{"townstead_the_first_order_sheet", "townstead_an_apprentices_rank",
                    "townstead_warmth_for_a_cold_worker", "townstead_a_place_to_gather",
                    "townstead_a_charge_from_the_council", "townstead_heat_over_the_fields"}) {
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mcaquests", quest);
                Optional<QuestDefinition> def = QuestDefinitions.resolve(id);
                report("182 quest " + quest + " loaded=" + def.isPresent()
                        + def.map(d -> " systemGate=" + TownsteadFeatureGates.forQuest(d).map(b -> b.id()).orElse("none")
                        + " integrationGate=" + IntegrationRequirements.unavailable(d).map(Object::toString).orElse("none"))
                        .orElse(""));
            }
        }
        if (tick == 340) {
            buildVillage(level);
        }
        if (tick == 400) {
            report("182 village home=" + home + " resident=" + (resident == null ? "none" : resident.getUUID()));
            if (home.isPresent()) {
                int id = home.getAsInt();
                report("182 village buildings=" + bridge.villageBuildings(server, dimension, id)
                        .map(list -> list.stream().map(b -> b.type() + "#" + b.id() + " size " + b.size() + " complete="
                                + b.complete().map(String::valueOf).orElse("?")).toList().toString()).orElse("unreadable")
                        + " evaluation=" + new TownsteadEvaluation().villageBuildings(server, dimension, id)
                        .map(list -> list.size() + " building(s)").orElse("unreadable"));
                report("182 village worksites=" + bridge.worksites(server, dimension, id));
                report("182 village stock bread=" + bridge.stockCount(level, id, ResourceLocation.fromNamespaceAndPath("minecraft", "bread"), false)
                        + " #minecraft:logs=" + bridge.stockCount(level, id, ResourceLocation.fromNamespaceAndPath("minecraft", "logs"), true));
                report("182 village faction=" + bridge.settlementFaction(server, dimension, id).map(Object::toString)
                        .orElse("none"));
            }
        }
        if (tick == 420) {
            player = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-000000182182"),
                    "TS182"));
            player.moveTo(villager.getX() + 1.0D, villager.getY(), villager.getZ(), 0.0F, 0.0F);
            Map<String, String> params = new HashMap<>();
            params.put("quest", "The Fixture's Errand");
            report("182 chronicle quest_completed(player, villager) -> " + bridge.recordChronicle(level, player,
                    villager instanceof LivingEntity living ? living : null, "mcaquests:quest_completed", 1.0F, params));
            Map<String, String> project = new HashMap<>();
            project.put("project", "The Fixture Larder");
            report("182 chronicle project_completed(player, villager) -> " + bridge.recordChronicle(level, player,
                    villager instanceof LivingEntity living ? living : null, "mcaquests:project_completed", 1.0F, project));
            Map<String, String> situation = new HashMap<>();
            situation.put("situation", "fixture trouble");
            report("182 chronicle situation_resolved(player) -> " + bridge.recordChronicle(level, player, null,
                    "mcaquests:situation_resolved", 1.0F, situation));
            report("182 player career xp farmer +10 -> " + describe(bridge.awardPlayerCareerXp(player,
                    "minecraft:farmer", 10, true)) + " progress=" + bridge.careerProgress(player, "minecraft:farmer")
                    .map(Object::toString).orElse("none"));
        }
        if (tick == 440) {
            long before = TownsteadFeatureAvailability.revision();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    "townstead switchboard set systems.careers false");
            report("182 switchboard careers off -> command=run revision " + before + "->"
                    + TownsteadFeatureAvailability.revision() + " careersEnabled="
                    + TownsteadFeatureAvailability.systemEnabled("careers"));
            QuestDefinitions.resolve(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_an_apprentices_rank"))
                    .ifPresent(def -> report("182 apprentice's rank gate while off=" + TownsteadFeatureGates.forQuest(def)
                            .map(b -> b.kind() + ":" + b.id()).orElse("none")));
        }
        if (tick == 480) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                    "townstead switchboard reset systems.careers");
            report("182 switchboard careers reset -> command=run careersEnabled="
                    + TownsteadFeatureAvailability.systemEnabled("careers"));
            QuestDefinitions.resolve(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_an_apprentices_rank"))
                    .ifPresent(def -> report("182 apprentice's rank gate after reset=" + TownsteadFeatureGates.forQuest(def)
                            .map(b -> b.kind() + ":" + b.id()).orElse("none")));
        }
        if (tick == 500) {
            runBuildingLifecycleAcceptAndRegisterPen(level);
        }
        if (tick == 540) {
            runBuildingLifecyclePollTurnInAndCompat(level);
        }
        if (tick == 580) {
            breakPenFence(level);
        }
        if (tick == 630) {
            verifyBrokenPenRejected(level);
        }
    }

    private void runCaptured(CommandSourceStack source, String command) {
        report("command '" + command + "':");
        server.getCommands().performPrefixedCommand(source, command);
        report("  -> run");
    }

    /** The fixture's player, standing beside {@code beside}, with every command reply written to the results. */
    private CommandSourceStack capturingSource(ServerLevel level, Entity beside) {
        if (player == null) {
            player = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-000000182182"),
                    "TS182"));
        }
        player.moveTo(beside.getX() + 1.0D, beside.getY(), beside.getZ(), 0.0F, 0.0F);
        CommandSource capture = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                report("  | " + message.getString());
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
        return new CommandSourceStack(capture, player.position(), Vec2.ZERO, level, 4, "TS182",
                Component.literal("TS182"), server, player);
    }

    /**
     * A real MCA village, made the way MCA makes one: a planked room with a door and a bed reported to its
     * {@code VillageManager}, and a resident who finds a home there through MCA's own {@code Residency#seekHome}.
     * A chest of bread goes in the room for the stock read.
     */
    private void buildVillage(ServerLevel level) {
        try {
            BlockPos spawn = level.getSharedSpawnPos();
            BlockPos floor = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, spawn.offset(24, 0, 24)).below();
            villageFloor = floor;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = 0; dy <= 4; dy++) {
                        boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3 || dy == 0 || dy == 4;
                        level.setBlockAndUpdate(floor.offset(dx, dy, dz),
                                wall ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                    }
                }
            }
            BlockPos door = floor.offset(0, 1, 3);
            level.setBlockAndUpdate(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH));
            level.setBlockAndUpdate(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH)
                    .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            BlockPos bedFoot = floor.offset(-1, 1, 0);
            BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
            level.setBlockAndUpdate(bedFoot, bed);
            level.setBlockAndUpdate(bedFoot.north(), bed.setValue(BedBlock.PART, BedPart.HEAD));
            BlockPos chest = floor.offset(2, 1, -2);
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            if (level.getBlockEntity(chest) instanceof ChestBlockEntity box) {
                box.setItem(0, new ItemStack(Items.BREAD, 24));
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                    .getOptional(ResourceLocation.fromNamespaceAndPath("mca", "female_villager")).orElse(null);
            resident = type == null ? null : type.create(level);
            if (resident == null) {
                report("182 village: no mca:female_villager");
                return;
            }
            resident.setPos(floor.getX() + 1.5D, floor.getY() + 1.0D, floor.getZ() + 0.5D);
            level.addFreshEntity(resident);
            String root = resident.getClass().getName().substring(0, resident.getClass().getName().indexOf(".entity."));
            Class<?> managerType = Class.forName(root + ".server.world.data.VillageManager", true,
                    resident.getClass().getClassLoader());
            Object manager = managerType.getMethod("get", ServerLevel.class).invoke(null, level);
            Object built = managerType.getMethod("processBuilding", BlockPos.class).invoke(manager, door);
            Object residency = resident.getClass().getMethod("getResidency").invoke(resident);
            try {
                residency.getClass().getMethod("seekHome").invoke(residency);
            } catch (NoSuchMethodException modernMca) {
                Method trySetHome = residency.getClass().getDeclaredMethod("trySetHome", ServerLevel.class, BlockPos.class);
                trySetHome.setAccessible(true);
                trySetHome.invoke(residency, level, bedFoot);
                residency.getClass().getMethod("reconcileVillageMembership").invoke(residency);
            }
            ensureShepherd(resident);
            home = McaCompat.getHomeVillageId(resident);
            report("182 village built building=" + built + " home=" + home + " name="
                    + McaCompat.getHomeVillageName(resident));
        } catch (Throwable error) {
            report("182 village: FAIL " + error);
        }
    }

    private void runBuildingLifecycleAcceptAndRegisterPen(ServerLevel level) {
        TownsteadVillageBuilding butcher = new TownsteadVillageBuilding(1, "butcher", 6, BlockPos.ZERO, Optional.of(true));
        TownsteadVillageBuilding dock1 = new TownsteadVillageBuilding(2, "dock_l1", 12, BlockPos.ZERO, Optional.of(true));
        report("202 alias butcher.matches(butcher_shop)=" + butcher.matches("butcher_shop")
                + " butcher.matches(butcher)=" + butcher.matches("butcher")
                + " dock_l1.matches(dock_l2)=" + dock1.matches("dock_l2"));
        if (player == null) {
            player = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-000000182182"),
                    "TS182"));
        }
        ResourceLocation firstFenceId = ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence");
        if (resident != null) {
            ensureShepherd(resident);
            player.moveTo(resident.getX() + 1.0D, resident.getY(), resident.getZ(), 0.0F, 0.0F);
            QuestCapabilities.get(player).ifPresent(d -> {
                QuestDefinitions.resolve(firstFenceId).ifPresent(def -> {
                    OfferFilters.Result res = OfferFilters.explain(OfferFilters.Pass.of(player, resident, d), def);
                    report("202 first_fence offerExplain(beforeAccept)="
                            + (res.passes() ? "PASS" : String.valueOf(res.reason())));
                });
                d.offers().get(resident.getUUID()).redraw(
                        List.of(new OfferSession.Slot(firstFenceId, null, null)),
                        level.getGameTime(), QuestRegistry.generation(), 1L);
            });
            boolean accepted = QuestManager.accept(player, resident, firstFenceId);
            String baselineInfo = QuestCapabilities.get(player)
                    .flatMap(d -> d.find(firstFenceId, resident.getUUID()))
                    .map(aq -> "rule=" + aq.progress(0).extra().getInt(TownsteadBuildingRegisteredObjective.K_RULE)
                            + " schema=" + aq.progress(0).extra().getInt(TownsteadBuildingRegisteredObjective.K_BASELINE_SCHEMA)
                            + " baselineEntries=" + aq.progress(0).extra().getList(
                                    TownsteadBuildingRegisteredObjective.K_BASELINE_ENTRIES, 10).size()
                            + " boundVillage=" + aq.progress(0).extra().getInt(TownsteadBuildingRegisteredObjective.K_VILLAGE))
                    .orElse("not_active");
            report("202 first_fence accepted=" + accepted + " home=" + home + " profession="
                    + McaCompat.getProfessionId(resident).map(Object::toString).orElse("none") + " " + baselineInfo);
        }
        if (villageFloor != null) {
            BlockPos penFloor = villageFloor.offset(10, 0, 0);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlockAndUpdate(penFloor.offset(dx, 0, dz), Blocks.OAK_PLANKS.defaultBlockState());
                    for (int dy = 1; dy <= 3; dy++) {
                        level.setBlockAndUpdate(penFloor.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                    if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
                        BlockState border = (dx == 0 && dz == 2)
                                ? Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.SOUTH)
                                : Blocks.OAK_FENCE.defaultBlockState();
                        level.setBlockAndUpdate(penFloor.offset(dx, 1, dz), border);
                    }
                }
            }
            BlockPos hayPos = penFloor.offset(0, 1, 0);
            level.setBlockAndUpdate(hayPos, Blocks.HAY_BLOCK.defaultBlockState());
            penFencePos = penFloor.offset(2, 1, 0);
            penInteriorPos = penFloor.offset(1, 1, 1);
            registerPenReflective(level, hayPos, penInteriorPos);
        }
    }

    private void runBuildingLifecyclePollTurnInAndCompat(ServerLevel level) {
        if (home.isEmpty()) {
            report("202 lifecycle skipped: no home village");
            return;
        }
        int villageId = home.getAsInt();
        report("202 rawMcaBuildings=" + describeRawMcaBuildings(level, penInteriorPos != null ? penInteriorPos : BlockPos.ZERO));
        TownsteadEvaluation.VillageBuildingReport evalReport = new TownsteadEvaluation().evaluateVillageBuildings(level, villageId);
        report("202 eval readable=" + evalReport.readable() + " reason=" + evalReport.unreadableReason()
                + " buildings=" + evalReport.buildings().stream().map(b -> b.type() + "->" + b.family()
                + "#" + b.id() + " L" + b.level() + " size=" + b.size()
                + " rawComplete=" + b.complete().map(String::valueOf).orElse("?")
                + " status=" + b.completeness() + " src=" + b.evidenceSource()
                + " why=" + b.evidenceReason()).toList());

        ResourceLocation firstFenceId = ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence");
        ResourceLocation lambingId = ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_lambing_day");
        if (player != null && resident != null) {
            ensureShepherd(resident);
            Optional<QuestDefinition> firstDefOpt = QuestDefinitions.resolve(firstFenceId);
            Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
            if (firstDefOpt.isPresent() && dataOpt.isPresent()) {
                PlayerQuestData data = dataOpt.get();
                Optional<ActiveQuest> aqOpt = data.find(firstFenceId, resident.getUUID());
                if (aqOpt.isPresent() && firstDefOpt.get().objectives().get(0) instanceof TownsteadBuildingRegisteredObjective obj) {
                    ActiveQuest aq = aqOpt.get();
                    boolean changed = obj.poll(player, aq, aq.progress(0));
                    List<Component> lines = TownsteadContextLines.forQuest(player, firstDefOpt.get(), aq);
                    report("202 poll changed=" + changed + " count=" + aq.progress(0).count()
                            + " satisfied=" + obj.isSatisfied(player, aq.progress(0))
                            + " lastStatus=" + aq.progress(0).extra().getString(TownsteadBuildingRegisteredObjective.K_LAST_STATUS)
                            + " lines=" + lines.stream().map(Component::getString).toList());
                } else {
                    report("202 poll skipped: activeQuestPresent=" + aqOpt.isPresent());
                }
                boolean turnIn1 = QuestManager.turnIn(player, resident, firstFenceId);
                boolean turnIn2 = QuestManager.turnIn(player, resident, firstFenceId);
                int completions = data.history().completionCount(firstFenceId);
                String lambingOffer = QuestDefinitions.resolve(lambingId)
                        .map(def -> {
                            OfferFilters.Result res = OfferFilters.explain(OfferFilters.Pass.of(player, resident, data), def);
                            return res.passes() ? "PASS" : String.valueOf(res.reason());
                        })
                        .orElse("missing_def");
                report("202 turnIn1=" + turnIn1 + " turnIn2=" + turnIn2
                        + " completions=" + completions + " lambingOfferAfterTurnIn=" + lambingOffer);
            }
        }
        Entity beside = resident != null ? resident : villager;
        runCaptured(capturingSource(level, beside), "mcaquests compat townstead buildings " + villageId);
    }

    private void breakPenFence(ServerLevel level) {
        if (penFencePos == null) {
            return;
        }
        level.setBlockAndUpdate(penFencePos, Blocks.AIR.defaultBlockState());
        try {
            Class<?> rec = Class.forName("com.aetherianartificer.townstead.recognition.OptionalBuildingRecognition");
            Optional<?> village = findMcaVillage(level, penInteriorPos != null ? penInteriorPos : penFencePos);
            if (village.isPresent()) {
                Object res = rec.getMethod("recheckVillage", ServerLevel.class, village.get().getClass())
                        .invoke(null, level, village.get());
                report("202 broke fence at " + penFencePos + "; 0.8.x recheckVillage=" + res);
                return;
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            report("202 broke fence at " + penFencePos + "; recheckVillage failed=" + t);
            return;
        }
        report("202 broke fence at " + penFencePos + " (waiting >20 ticks for legacy cache expiry)");
    }

    private void verifyBrokenPenRejected(ServerLevel level) {
        if (home.isEmpty()) {
            return;
        }
        TownsteadEvaluation.VillageBuildingReport evalReport =
                new TownsteadEvaluation().evaluateVillageBuildings(level, home.getAsInt());
        report("202 after fence break readable=" + evalReport.readable() + " buildings=" + evalReport.buildings().stream()
                .map(b -> b.type() + "#" + b.id() + " status=" + b.completeness()
                        + " src=" + b.evidenceSource() + " why=" + b.evidenceReason()).toList());
    }

    private void registerPenReflective(ServerLevel level, BlockPos hayPos, BlockPos interiorPos) {
        try {
            Class<?> scanner = Class.forName("com.aetherianartificer.townstead.enclosure.EnclosureScanner");
            Object enclosure = scanner.getMethod("scan", ServerLevel.class, BlockPos.class).invoke(null, level, interiorPos);
            if (enclosure == null) {
                report("202 0.7.x EnclosureScanner returned null at " + interiorPos);
                return;
            }
            Class<?> classifier = Class.forName("com.aetherianartificer.townstead.enclosure.EnclosureClassifier");
            Object spec = classifier.getMethod("classify", enclosure.getClass()).invoke(null, enclosure);
            Class<?> sync = Class.forName("com.aetherianartificer.townstead.enclosure.EnclosureBuildingSync");
            Object synced = sync.getMethod("sync", ServerLevel.class, enclosure.getClass(), String.class)
                    .invoke(null, level, enclosure, "pen");
            report("202 0.7.x EnclosureBuildingSync.sync(pen) spec=" + spec + " synced=" + synced);
            return;
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            report("202 0.7.x pen registration failed: " + unwrap(t));
            return;
        }
        try {
            Class<?> rec = Class.forName("com.aetherianartificer.townstead.recognition.OptionalBuildingRecognition");
            Optional<?> candidate = (Optional<?>) rec.getMethod("findType", ServerLevel.class, BlockPos.class, String.class)
                    .invoke(null, level, hayPos, "pen");
            if (candidate.isEmpty()) {
                candidate = (Optional<?>) rec.getMethod("findType", ServerLevel.class, BlockPos.class, String.class)
                        .invoke(null, level, interiorPos, "pen");
            }
            if (candidate.isEmpty()) {
                candidate = (Optional<?>) rec.getMethod("find", ServerLevel.class, BlockPos.class)
                        .invoke(null, level, hayPos);
            }
            if (candidate.isEmpty()) {
                report("202 0.8.x OptionalBuildingRecognition found no pen candidate at " + hayPos);
                return;
            }
            Object reg = rec.getMethod("register", ServerLevel.class, candidate.get().getClass())
                    .invoke(null, level, candidate.get());
            report("202 0.8.x OptionalBuildingRecognition.register(pen)=" + reg);
        } catch (ClassNotFoundException absent) {
            report("202 townstead absent (neither EnclosureBuildingSync nor OptionalBuildingRecognition)");
        } catch (Throwable t) {
            report("202 0.8.x pen registration failed: " + unwrap(t));
        }
    }

    private Optional<?> findMcaVillage(ServerLevel level, BlockPos near) {
        if (resident == null) {
            return Optional.empty();
        }
        try {
            String root = resident.getClass().getName().substring(0, resident.getClass().getName().indexOf(".entity."));
            Class<?> managerType = Class.forName(root + ".server.world.data.VillageManager", true,
                    resident.getClass().getClassLoader());
            Object manager = managerType.getMethod("get", ServerLevel.class).invoke(null, level);
            return (Optional<?>) managerType.getMethod("findNearestVillage", BlockPos.class, int.class)
                    .invoke(manager, near, 128);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    private String describeRawMcaBuildings(ServerLevel level, BlockPos near) {
        try {
            Optional<?> villageOpt = findMcaVillage(level, near);
            if (villageOpt.isEmpty()) {
                return "no_village";
            }
            Map<?, ?> raw = (Map<?, ?>) villageOpt.get().getClass().getMethod("getBuildings").invoke(villageOpt.get());
            List<String> out = new java.util.ArrayList<>();
            for (Object b : raw.values()) {
                String type = String.valueOf(b.getClass().getMethod("getType").invoke(b));
                int id = (Integer) b.getClass().getMethod("getId").invoke(b);
                boolean complete = (Boolean) b.getClass().getMethod("isComplete").invoke(b);
                Map<?, ?> blocks = (Map<?, ?>) b.getClass().getMethod("getBlocks").invoke(b);
                int decodedBlocks = blocks.values().stream()
                        .filter(List.class::isInstance)
                        .mapToInt(v -> ((List<?>) v).size())
                        .sum();
                out.add(type + "#" + id + "(complete=" + complete + ",decodedBlocks=" + decodedBlocks + ")");
            }
            return out.toString();
        } catch (Throwable t) {
            return "error:" + unwrap(t);
        }
    }

    private static void ensureShepherd(Entity entity) {
        if (entity == null) {
            return;
        }
        try {
            String clsName = entity.getClass().getName();
            int entityIdx = clsName.indexOf(".entity.");
            if (entityIdx > 0) {
                String root = clsName.substring(0, entityIdx);
                @SuppressWarnings({"rawtypes", "unchecked"})
                Class<? extends Enum> ageEnum = (Class<? extends Enum>) Class.forName(
                        root + ".entity.ai.relationship.AgeState", true, entity.getClass().getClassLoader());
                @SuppressWarnings("unchecked")
                Object adult = Enum.valueOf(ageEnum, "ADULT");
                entity.getClass().getMethod("setAgeState", ageEnum).invoke(entity, adult);
            }
        } catch (Throwable ignored) {
        }
        if (entity instanceof Villager v) {
            v.setAge(0);
        }
        try {
            entity.getClass().getMethod("setProfession", VillagerProfession.class)
                    .invoke(entity, VillagerProfession.SHEPHERD);
        } catch (Throwable ignored) {
        }
        if (entity instanceof Villager v && v.getVillagerData().getProfession() != VillagerProfession.SHEPHERD) {
            v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.SHEPHERD));
        }
    }

    private static String unwrap(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur instanceof java.lang.reflect.InvocationTargetException) {
            cur = cur.getCause();
        }
        return cur.getClass().getSimpleName() + ":" + cur.getMessage();
    }

    /**
     * Listens to Townstead's own API feed for the collapse, purely to show the feed posts on this
     * build. Reflective and optional: on 0.7.x there is no API and this reports "unavailable".
     */
    private void subscribeToCollapseEvent() {
        try {
            Class<?> apiClass = Class.forName("com.aetherianartificer.townstead.api.v1.TownsteadApiV1");
            Object api = apiClass.getMethod("get").invoke(null);
            Object events = apiClass.getMethod("events").invoke(api);
            Class<?> eventType = Class.forName("com.aetherianartificer.townstead.api.v1.event.VillagerCollapsedEvent");
            Method subscribe = events.getClass().getMethod("subscribe", Class.class, Consumer.class);
            subscribe.setAccessible(true);
            Consumer<Object> listener = e -> collapseEventSeen = true;
            subscribe.invoke(events, eventType, listener);
            report("api events feed: subscribed to VillagerCollapsedEvent");
        } catch (ClassNotFoundException absent) {
            report("api events feed: unavailable (no api.v1)");
        } catch (Throwable t) {
            report("api events feed: FAIL " + t);
        }
    }

    private static String describe(TownsteadMutationResult result) {
        return result.reason() + " requested=" + result.requested() + " applied=" + result.applied() + " before="
                + result.before() + " after=" + result.after() + " tiers=" + result.oldTier() + "->" + result.newTier();
    }

    private void finish() {
        done = true;
    }

    private void report(String message) {
        try {
            Path path = server == null ? Path.of("townstead-fixture-results.txt")
                    : server.getServerDirectory().resolve("townstead-fixture-results.txt");
            Files.writeString(path, message + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

}
