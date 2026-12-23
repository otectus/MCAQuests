package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.situation.SituationDetectors;
import dev.otectus.mcaquests.quest.situation.SituationManager;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import dev.otectus.mcaquests.quest.situation.state.SituationSavedData;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * "Empty Granaries" on a production server with real MCA (2.0.5; phases {@code food}, {@code food204}
 * and {@code foodUpgrade}).
 *
 * <p>Builds a real MCA storage building (a closed room with a lectern and four chests, processed by
 * MCA's own {@code VillageManager.processBuilding}), puts three counting players in the world (two
 * within the 96-block toast radius, one 150 blocks away) and drives the real detector and situation
 * tick ({@code SituationDetectors.scan} + {@code SituationManager.tick}, what the player tick does)
 * while moving the overworld clock in 200-tick steps. Every situation toast payload a player is sent is
 * decoded and counted per player.
 *
 * <p>Uses only members MCA: Quests 2.0.4 already had, so the same fixture jar runs beside the
 * published 2.0.4 artifact ({@code food204}: the reproduction, which also leaves an upgraded save) and
 * beside 2.0.5 ({@code food}: fresh world; {@code foodUpgrade}: the 2.0.4 save). 2.0.5-only diagnostics
 * are reached reflectively.
 */
final class FoodRows {

    private static final Path STATE = Path.of("mcaqrt-food.properties");
    private static final String FAMINE_KEY = "famine_relief";

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Consumer<String> sink;
    private final List<Counter> players = new ArrayList<>();
    private BlockPos floor;
    private BlockPos door;
    private final List<BlockPos> chests = new ArrayList<>();
    private int villageId = -1;
    private long clock;

    FoodRows(MinecraftServer server, Consumer<String> sink) {
        this.server = server;
        this.level = server.overworld();
        this.sink = sink;
    }

    // ------------------------------------------------------------------------------------- phases

    /** 2.0.5, fresh world: every false-positive fixture, then one real episode, recurrence and a night. */
    void fresh() throws Exception {
        if (!build()) {
            return;
        }
        join();
        try {
            emerald(1);
            queue(32);
            scans("A first join, empty chests, 32 bread queued", 3);
            queue(0);
            scans("A queue drains to nothing (physical stock unchanged)", 3);
            expect("A no opening from first join or the tax queue", 0, 0, 0, 0);

            bread(0, 32);
            scans("B queue->chest restock to 32", 3);
            expect("B no opening on a restock", 0, 0, 0, 0);

            breakChest(0);
            scans("C stocked chest unreadable (broken, still in MCA's map)", 2);
            restoreChest(0, 32);
            scans("C chest restored with 32", 4);
            expect("C no opening from a partial read", 0, 0, 0, 0);

            bread(0, 0);
            scans("D reshuffle: bread taken out", 1);
            bread(0, 32);
            scans("D reshuffle: bread put back", 3);
            expect("D no opening from a reshuffle", 0, 0, 0, 0);

            bread(0, 16);
            scans("E sustained real drop 32 -> 16", 3);
            expect("E one opening, one toast per nearby player, none far away", 1, 1, 1, 0);

            bread(0, 0);
            scans("F stays low past duration + cooldown (96,000 ticks)", 480);
            expect("F silence while low beyond cooldown", 1, 1, 1, 0);

            bread(0, 48);
            scans("G verified restock to 48", 3);
            bread(0, 8);
            scans("G second real drop 48 -> 8", 3);
            expect("G a later valid recurrence", 2, 2, 2, 0);
            bread(0, 48);
            scans("G restock clears the open famine", 2);
            record("G open famine after restock=" + openFamines());

            night();
            legacyRepair();
            reading("end");
        } finally {
            leave();
        }
    }

    /** Runs on the published 2.0.4 jar: the reproduction, leaving the world for {@link #upgrade}. */
    void reproduce204() throws Exception {
        if (!build()) {
            return;
        }
        join();
        try {
            bread(0, 32);
            scans("R 2.0.4 seeds a stocked store (32)", 2);
            breakChest(0);
            scans("R stocked chest unreadable; the other three read as 0", 3);
            record("R 2.0.4 openings=" + openings() + " toasts near=" + players.get(0).famine + "/"
                    + players.get(1).famine + " far=" + players.get(2).famine
                    + " (2.0.5 requires 0 and 0/0/0)");
            restoreChest(0, 32);
            scans("R chest restored", 1);
            save();
        } finally {
            leave();
        }
    }

    /** 2.0.5 on the world {@link #reproduce204} left: legacy baseline and record, then the same partial read. */
    void upgrade() throws Exception {
        if (!load()) {
            record("FOOD-UPGRADE SKIPPED: no 2.0.4 world state");
            return;
        }
        join();
        try {
            for (SituationInstance instance : SituationManager.openInstances(server)) {
                record("U loaded instance " + instance.defId() + " " + instance.instanceId()
                        + " village=" + instance.villageId() + " evidence='" + evidence(instance) + "'");
            }
            reading("U after upgrade");
            int before = openings();
            scans("U first 2.0.5 scans on the upgraded save", 3);
            breakChest(0);
            scans("U the same partial read 2.0.4 fired on", 3);
            restoreChest(0, 32);
            scans("U restored", 3);
            record((openings() == before && players.stream().allMatch(p -> p.famine == 0) ? "PASS" : "FAIL")
                    + " U no new opening or toast on the upgraded save: openings " + before + "->" + openings()
                    + " toasts near=" + players.get(0).famine + "/" + players.get(1).famine
                    + " far=" + players.get(2).famine);
        } finally {
            leave();
        }
    }

    // ------------------------------------------------------------------------------------- world

    private boolean build() throws Exception {
        BlockPos spawn = level.getSharedSpawnPos();
        BlockPos column = spawn.offset(200, 0, 200);
        for (int cx = -2; cx <= 2; cx++) {
            for (int cz = -2; cz <= 2; cz++) {
                level.setChunkForced((column.getX() >> 4) + cx, (column.getZ() >> 4) + cz, true);
            }
        }
        floor = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    boolean wall = Math.abs(dx) == 4 || Math.abs(dz) == 4 || dy == 0 || dy == 4;
                    level.setBlockAndUpdate(floor.offset(dx, dy, dz),
                            wall ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        door = floor.offset(0, 1, 4);
        level.setBlockAndUpdate(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(door.above(), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        level.setBlockAndUpdate(floor.offset(0, 1, -2), Blocks.LECTERN.defaultBlockState());
        for (int x : new int[]{-3, -1, 1, 3}) {
            BlockPos chest = floor.offset(x, 1, -3);
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
            chests.add(chest);
        }
        Object result = processStorage();
        OptionalInt id = McaCompat.findNearestVillageId(level, floor, 64);
        record("storage building processBuilding=" + result + " village=" + id + " center="
                + id.stream().mapToObj(v -> McaCompat.villageCenter(level, v).map(BlockPos::toShortString).orElse("?"))
                .findFirst().orElse("?"));
        if (id.isEmpty()) {
            record("FOOD SKIPPED: MCA did not register a village for the storage building");
            return false;
        }
        villageId = id.getAsInt();
        clock = level.getGameTime();
        reading("built");
        return true;
    }

    /** {@code VillageManager.processBuilding(door, false, true, "storage")} where it exists, else the 1-arg form. */
    private Object processStorage() throws Exception {
        Class<?> managerType = null;
        for (String root : new String[]{"net.conczin.mca", "forge.net.conczin.mca", "net.mca", "forge.net.mca"}) {
            try {
                managerType = Class.forName(root + ".server.world.data.VillageManager", true,
                        FoodRows.class.getClassLoader());
                break;
            } catch (ClassNotFoundException ignored) {
            }
        }
        if (managerType == null) {
            throw new IllegalStateException("MCA VillageManager not found");
        }
        Object manager = managerType.getMethod("get", ServerLevel.class).invoke(null, level);
        try {
            return managerType.getMethod("processBuilding", BlockPos.class, boolean.class, boolean.class, String.class)
                    .invoke(manager, door, false, true, "storage");
        } catch (NoSuchMethodException old) {
            return managerType.getMethod("processBuilding", BlockPos.class).invoke(manager, door);
        }
    }

    private void bread(int chest, int count) {
        Container container = (Container) level.getBlockEntity(chests.get(chest));
        if (container == null) {
            throw new IllegalStateException("no chest at " + chests.get(chest));
        }
        container.setItem(0, count == 0 ? ItemStack.EMPTY : new ItemStack(Items.BREAD, count));
        container.setChanged();
    }

    private void emerald(int chest) {
        ((Container) level.getBlockEntity(chests.get(chest))).setItem(5, new ItemStack(Items.EMERALD, 20));
    }

    private void breakChest(int chest) {
        level.removeBlockEntity(chests.get(chest));
        level.setBlock(chests.get(chest), Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private void restoreChest(int chest, int count) {
        level.setBlock(chests.get(chest), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), 2 | 16);
        bread(chest, count);
    }

    /** MCA's tax queue, via the {@code storageBuffer} field every supported MCA build has. */
    private void queue(int bread) throws Exception {
        Object village = villageObject();
        @SuppressWarnings("unchecked")
        List<ItemStack> buffer = (List<ItemStack>) village.getClass().getField("storageBuffer").get(village);
        buffer.clear();
        if (bread > 0) {
            buffer.add(new ItemStack(Items.BREAD, bread));
        }
    }

    private Object villageObject() throws Exception {
        Object manager = Class.forName(villageManagerName(), true, FoodRows.class.getClassLoader())
                .getMethod("get", ServerLevel.class).invoke(null, level);
        Object found = manager.getClass().getMethod("getOrEmpty", int.class).invoke(manager, villageId);
        return found instanceof java.util.Optional<?> o ? o.orElseThrow() : found;
    }

    private String villageManagerName() {
        for (String root : new String[]{"net.conczin.mca", "forge.net.conczin.mca", "net.mca", "forge.net.mca"}) {
            try {
                Class.forName(root + ".server.world.data.VillageManager", false, FoodRows.class.getClassLoader());
                return root + ".server.world.data.VillageManager";
            } catch (ClassNotFoundException ignored) {
            }
        }
        throw new IllegalStateException("MCA VillageManager not found");
    }

    // ------------------------------------------------------------------------------------- players

    private void join() {
        BlockPos center = McaCompat.villageCenter(level, villageId).orElse(floor);
        players.add(Counter.spawn(level, "RTNearA", center.offset(2, 1, 6)));
        players.add(Counter.spawn(level, "RTNearB", center.offset(-30, 1, 40)));
        players.add(Counter.spawn(level, "RTFar", center.offset(150, 1, 0)));
        if (Boolean.getBoolean("mcaquests.rt.foodReal")) {
            // An integrated client's own player stands beside the granary, so the real client receives,
            // decodes and shows each famine toast these rows produce (its debug.log carries the instance ids).
            for (ServerPlayer real : List.copyOf(server.getPlayerList().getPlayers())) {
                BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, center.offset(-6, 0, 6));
                real.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                record("real player " + real.getGameProfile().getName() + " moved to " + at.toShortString());
            }
        }
        for (Counter player : players) {
            playerList().add(player);
            level.addNewPlayer(player);
            record("player " + player.getGameProfile().getName() + " at " + player.blockPosition().toShortString()
                    + " distance=" + (int) Math.sqrt(player.blockPosition().distSqr(center)));
        }
    }

    /** The player list's own backing list: {@code getPlayers()} is a read-only view on this loader. */
    @SuppressWarnings("unchecked")
    private List<ServerPlayer> playerList() {
        return net.minecraftforge.fml.util.ObfuscationReflectionHelper.getPrivateValue(net.minecraft.server.players.PlayerList.class, server.getPlayerList(), "f_11196_");
    }

    private void leave() {
        for (Counter player : players) {
            playerList().remove(player);
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
    }

    // ------------------------------------------------------------------------------------- driving

    private void scans(String label, int count) {
        for (int i = 0; i < count; i++) {
            clock += 200L;
            server.getWorldData().overworldData().setGameTime(clock);
            SituationDetectors.scan(server);
            SituationManager.tick(server);
        }
        record(label + ": openings=" + openings() + " open=" + openFamines() + " toasts=" + toasts() + " " + readingText());
    }

    private void expect(String label, int openings, int nearA, int nearB, int far) {
        boolean pass = openings() == openings && players.get(0).famine == nearA && players.get(1).famine == nearB
                && players.get(2).famine == far;
        record((pass ? "PASS " : "FAIL ") + label + ": openings=" + openings() + " (want " + openings + ") toasts "
                + toasts() + " (want " + nearA + "/" + nearB + "/" + far + ")");
    }

    private final List<UUID> seen = new ArrayList<>();

    /** Famine openings this row has seen, counted by distinct instance id (open or since resolved). */
    private int openings() {
        for (SituationInstance instance : SituationManager.openInstances(server)) {
            if (instance.defId().getPath().equals(FAMINE_KEY) && instance.villageId() == villageId
                    && !seen.contains(instance.instanceId())) {
                seen.add(instance.instanceId());
                record("  opened " + instance.instanceId() + " at " + instance.openGameTime() + " evidence='"
                        + evidence(instance) + "'");
            }
        }
        return seen.size();
    }

    private long openFamines() {
        return SituationManager.openInstances(server).stream()
                .filter(i -> i.defId().getPath().equals(FAMINE_KEY) && i.villageId() == villageId).count();
    }

    private String toasts() {
        StringBuilder out = new StringBuilder();
        for (Counter player : players) {
            out.append(player.getGameProfile().getName()).append('=').append(player.famine)
                    .append(player.other > 0 ? "+" + player.other + "other" : "").append(' ');
        }
        return out.toString().trim();
    }

    /** An ordinary situation still opens and toasts: nightfall, once the global cooldown has passed. */
    private void night() {
        clock += 24_000L;
        server.getWorldData().overworldData().setGameTime(clock);
        level.setDayTime(18_000L);
        int otherBefore = players.get(0).other;
        long openBefore = SituationManager.openInstances(server).size();
        for (int i = 0; i < 3; i++) {
            clock += 200L;
            server.getWorldData().overworldData().setGameTime(clock);
            SituationDetectors.scan(server);
        }
        List<String> open = SituationManager.openInstances(server).stream()
                .filter(i -> i.villageId() == villageId).map(i -> i.defId().toString()).toList();
        record((players.get(0).other > otherBefore ? "PASS" : "INFO") + " H ordinary situation at night: open="
                + open + " (" + openBefore + " before) other toasts near=" + players.get(0).other
                + " far=" + players.get(2).other);
        level.setDayTime(6_000L);
    }

    /** A pre-2.0.5 famine record (no evidence) in a village with no granary is retired without an outcome. */
    private void legacyRepair() throws Exception {
        java.lang.reflect.Method setEvidence;
        try {
            setEvidence = SituationInstance.class.getMethod("setEvidence", String.class);
        } catch (NoSuchMethodException old) {
            return; // 2.0.4: nothing to check
        }
        Object manager = Class.forName(villageManagerName(), true, FoodRows.class.getClassLoader())
                .getMethod("get", ServerLevel.class).invoke(null, level);
        // A separate village far from the granary: a house 1,000 blocks away.
        BlockPos far = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, floor.offset(1000, 0, 0)).below();
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                level.setChunkForced((far.getX() >> 4) + cx, (far.getZ() >> 4) + cz, true);
            }
        }
        far = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, far).below(); // now that it is generated
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3 || dy == 0 || dy == 4;
                    level.setBlockAndUpdate(far.offset(dx, dy, dz),
                            wall ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        BlockPos farDoor = far.offset(0, 1, 3);
        level.setBlockAndUpdate(farDoor, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(farDoor.above(), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        Object built = manager.getClass().getMethod("processBuilding", BlockPos.class).invoke(manager, farDoor);
        OptionalInt other = McaCompat.findNearestVillageId(level, far, 64);
        if (other.isEmpty() || other.getAsInt() == villageId) {
            record("INFO I legacy repair skipped: no separate village (" + built + ", " + other + ")");
            return;
        }
        SituationSavedData data = SituationSavedData.get(server);
        UUID legacyId = UUID.randomUUID();
        SituationInstance legacy = new SituationInstance(legacyId,
                new ResourceLocation("mcaquests", FAMINE_KEY), level.dimension().location(), other.getAsInt(),
                null, null, clock, clock + 24_000L, 1L,
                dev.otectus.mcaquests.quest.situation.state.SituationStatus.OPEN);
        data.putInstance(legacy);
        SituationManager.tick(server);
        SituationManager.tick(server);
        boolean gone = data.getInstance(legacyId).isEmpty();
        record((gone ? "PASS" : "FAIL") + " I pre-2.0.5 famine in a village without a granary (village "
                + other.getAsInt() + ") retired: " + gone + "; " + readingText(other.getAsInt()));
    }

    // ------------------------------------------------------------------------------------- state

    private void save() throws Exception {
        Properties p = new Properties();
        p.setProperty("village", Integer.toString(villageId));
        p.setProperty("floor", Long.toString(floor.asLong()));
        p.setProperty("clock", Long.toString(clock));
        for (int i = 0; i < chests.size(); i++) {
            p.setProperty("chest" + i, Long.toString(chests.get(i).asLong()));
        }
        try (var out = Files.newBufferedWriter(STATE, StandardCharsets.UTF_8)) {
            p.store(out, "FoodRows 2.0.4 world");
        }
    }

    private boolean load() throws Exception {
        if (!Files.exists(STATE)) {
            return false;
        }
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(STATE, StandardCharsets.UTF_8)) {
            p.load(in);
        }
        villageId = Integer.parseInt(p.getProperty("village"));
        floor = BlockPos.of(Long.parseLong(p.getProperty("floor")));
        clock = Math.max(level.getGameTime(), Long.parseLong(p.getProperty("clock")));
        for (int i = 0; i < 4; i++) {
            chests.add(BlockPos.of(Long.parseLong(p.getProperty("chest" + i))));
        }
        for (int cx = -2; cx <= 2; cx++) {
            for (int cz = -2; cz <= 2; cz++) {
                level.setChunkForced((floor.getX() >> 4) + cx, (floor.getZ() >> 4) + cz, true);
            }
        }
        return true;
    }

    private void reading(String label) {
        record("reading " + label + ": " + readingText());
    }

    private String readingText() {
        return readingText(villageId);
    }

    /** {@code McaCompat.readVillageFood(...).describe()} on 2.0.5; {@code getVillageFoodCount} on 2.0.4. */
    private String readingText(int village) {
        try {
            Object reading = McaCompat.class.getMethod("readVillageFood", ServerLevel.class, int.class)
                    .invoke(null, level, village);
            return (String) reading.getClass().getMethod("describe").invoke(reading);
        } catch (NoSuchMethodException old) {
            return "count=" + McaCompat.getVillageFoodCount(level, village);
        } catch (Exception e) {
            return "reading failed: " + e;
        }
    }

    private static String evidence(SituationInstance instance) {
        try {
            return (String) SituationInstance.class.getMethod("evidence").invoke(instance);
        } catch (Exception old) {
            return "(2.0.4 has none)";
        }
    }

    private void record(String line) {
        sink.accept("FOOD " + line);
    }

    // ------------------------------------------------------------------------------------- counting player

    /**
     * A {@link ServerPlayer} in the player list and the level whose connection sends nothing and counts
     * every MCA: Quests situation toast it would have sent, decoded from the channel's own bytes.
     */
    static final class Counter extends ServerPlayer {
        int famine;
        int other;

        private Counter(ServerLevel level, GameProfile profile) {
            super(level.getServer(), level, profile);
            this.connection = new Handler(level.getServer(), this);
        }

        static Counter spawn(ServerLevel level, String name, BlockPos at) {
            UUID id = UUID.nameUUIDFromBytes(("mcaqrt-food-" + name).getBytes(StandardCharsets.UTF_8));
            Counter player = new Counter(level, new GameProfile(id, name));
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at);
            player.moveTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, 0, 0);
            return player;
        }

        void inspect(Packet<?> packet) {
            if (!(packet instanceof ClientboundCustomPayloadPacket payload)
                    || !payload.getIdentifier().equals(new ResourceLocation("mcaquests", "main"))) {
                return;
            }
            FriendlyByteBuf data = new FriendlyByteBuf(((ByteBuf) payload.getData()).copy());
            try {
                data.readUnsignedByte(); // SimpleChannel discriminator
                Component title = data.readComponent();
                if (title.getContents() instanceof TranslatableContents t && t.getKey().startsWith("mcaquests.situation.")) {
                    String extra = "";
                    if (data.readableBytes() >= 16) {
                        UUID instance = data.readUUID();
                        extra = " instance=" + instance + " def=" + data.readResourceLocation();
                    }
                    if (t.getKey().contains(FAMINE_KEY)) {
                        famine++;
                    } else {
                        other++;
                    }
                    dev.otectus.mcaquests.McaQuests.LOGGER.info("MCAQ-RT FOOD toast to {}: {}{}",
                            getGameProfile().getName(), t.getKey(), extra);
                }
            } catch (RuntimeException notAToast) {
                // some other mcaquests packet
            } finally {
                data.release();
            }
        }

        private static final class Handler extends ServerGamePacketListenerImpl {
            private final Counter owner;

            Handler(MinecraftServer server, Counter player) {
                super(server, new Wire(player), player);
                this.owner = player;
            }

            @Override
            public void tick() {
            }

            @Override
            public void send(Packet<?> packet) {
                owner.inspect(packet);
            }

            @Override
            public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                owner.inspect(packet);
            }

            @Override
            public void disconnect(Component reason) {
            }
        }

        /** Forge's PacketDistributor.PLAYER writes to {@code connection.connection} directly, past the listener. */
        private static final class Wire extends Connection {
            private final Counter owner;

            Wire(Counter owner) {
                super(PacketFlow.CLIENTBOUND);
                this.owner = owner;
            }

            @Override
            public void send(Packet<?> packet) {
                owner.inspect(packet);
            }

            @Override
            public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                owner.inspect(packet);
            }
        }
    }
}
