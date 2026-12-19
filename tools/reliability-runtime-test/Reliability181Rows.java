package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.event.PlacementEvidence;
import dev.otectus.mcaquests.quest.BundledCompatibleMigrations;
import dev.otectus.mcaquests.quest.BundledObjectiveMigrations;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestRepair;
import dev.otectus.mcaquests.quest.target.FrozenLocation;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The 1.8.1 quest-completion reliability rows, on a production server with the real loader, the real
 * placement hook and the real bundled quests (phase {@code reliability181}, also part of the single run).
 * Never shipped.
 *
 * <p>The reported case is reproduced from the save state a 1.7.1 copy of Mend the Village Well carries: its
 * vanilla-village fallback frozen under the old key, at Y 0 equivalent — 146 blocks below where the bricks
 * go. Placement goes through {@code ItemStack#useOn}, which NeoForge routes through its placement hook, so the
 * events, the deferred commit and its verification are the production ones; {@link
 * PlacementEvidence#commitPending} only moves the end-of-tick commit forward so a row can read its result.
 */
final class Reliability181Rows {

    static final ResourceLocation WELL = ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "relations_repair_the_well");
    static final ResourceLocation TORCH = ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "guard_torch_the_dark");
    static final ResourceLocation BEDS = ResourceLocation.fromNamespaceAndPath("mcaqrt", "rt_place_bed");

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Consumer<String> sink;

    Reliability181Rows(MinecraftServer server, Consumer<String> sink) {
        this.server = server;
        this.level = server.overworld();
        this.sink = sink;
    }

    void run() {
        well();
        torch();
        torchUpgrade();
        beds();
    }

    // ------------------------------------------------------------------ the reported well

    private void well() {
        BlockPos origin = level.getSharedSpawnPos().offset(-200, 0, 120);
        RtPlayer player = new RtPlayer(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-0000000e0181"),
                "RTWell"));
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        QuestDefinition def = QuestRegistry.get(WELL).orElse(null);
        if (data == null || def == null) {
            sink.accept("WELL SKIPPED: quest data " + (data != null) + ", definition " + (def != null));
            return;
        }
        // Outside the spawn chunks: load the site first, as a player standing there would have.
        level.getChunk(origin.getX() >> 4, origin.getZ() >> 4);
        level.getChunk((origin.getX() + 20) >> 4, origin.getZ() >> 4);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, origin.getX(), origin.getZ());
        // The 1.7.1 save shape: only the vanilla fallback, frozen under its own key, far below the village.
        BlockPos centre = new BlockPos(origin.getX(), ground - 146, origin.getZ());
        ActiveQuest copy = ActiveQuest.create(WELL, UUID.randomUUID(), Component.literal("Harry"), null,
                level.dimension().location(), level.getGameTime(), def.objectives().size(), null);
        copy.freezeLocation("nearest_village/vanilla", FrozenLocation.of(centre, level.dimension().location()));
        QuestDrift.capture(copy, def);
        data.add(copy);

        int placed = 0;
        for (int i = 0; i < 8; i++) {
            if (placeOn(player, origin.offset(i - 4, 0, 3), Items.STONE_BRICKS, Direction.UP) != null) {
                placed++;
            }
        }
        PlacementEvidence.commitPending(server);
        int afterEight = copy.progress(0).count();
        var build = (dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective) def.objectives().get(0);
        FrozenLocation bound = copy.frozenLocation(build.location().fingerprint());
        sink.accept("well: centre " + centre.toShortString() + " (ground " + ground + "), placed " + placed
                + " bricks at the surface, count " + afterEight + ", adopted binding " + (bound == null ? "none"
                : bound.pos().toShortString() + " provenance=" + bound.provenance().map(Enum::name).orElse("-")
                + " approximate=" + bound.approximate()));
        sink.accept("WELL " + (placed == 8 && afterEight == 8 && bound != null && bound.approximate()
                && bound.pos().equals(centre) ? "PASS" : "FAIL")
                + " expected 8 bricks 146 blocks above a vanilla-located centre to take the 1.7.1 copy to 8/8, "
                + "bound to the recorded fallback");

        // Reset the count to look at the refusals on a copy that still needs work.
        copy.progress(0).setCount(7);
        player.actionBar.clear();
        BlockPos outside = placeOn(player, origin.offset(20, 0, 0), Items.STONE_BRICKS, Direction.UP);
        PlacementEvidence.commitPending(server);
        int afterOutside = copy.progress(0).count();
        String outsideLine = player.actionBar.isEmpty() ? "(none)" : player.actionBar.get(player.actionBar.size() - 1);
        sink.accept("well outside: placed at " + outside + ", count " + afterOutside + ", action bar '" + outsideLine + "'");
        sink.accept("WELL_OUTSIDE " + (outside != null && afterOutside == 7 && outsideLine.contains("outside")
                ? "PASS" : "FAIL") + " expected a brick 20 blocks out to count nothing and be explained");

        // A counted position, broken and placed again.
        BlockPos counted = origin.offset(-4, 0, 3);
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, counted).below();
        level.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState());
        BlockPos again = placeOn(player, counted, Items.STONE_BRICKS, Direction.UP);
        PlacementEvidence.commitPending(server);
        int afterAgain = copy.progress(0).count();
        sink.accept("well re-place at " + again + ": count " + afterAgain);
        sink.accept("WELL_ONCE " + (again != null && afterAgain == 7 ? "PASS" : "FAIL")
                + " expected a counted position not to count again");

        // A placement rolled back before the tick ends: a later veto at the same priority would do this.
        BlockPos vetoed = placeOn(player, origin.offset(2, 0, -5), Items.STONE_BRICKS, Direction.UP);
        if (vetoed != null) {
            level.setBlockAndUpdate(vetoed, Blocks.AIR.defaultBlockState());
        }
        int visitedBefore = copy.progress(0).visitedCount();
        PlacementEvidence.commitPending(server);
        sink.accept("well rollback at " + vetoed + ": count " + copy.progress(0).count() + ", positions "
                + visitedBefore + " -> " + copy.progress(0).visitedCount());
        sink.accept("WELL_ROLLBACK " + (vetoed != null && copy.progress(0).count() == 7
                && copy.progress(0).visitedCount() == visitedBefore ? "PASS" : "FAIL")
                + " expected a rolled-back placement to count nothing and leave no memory");

        // The same X/Z in another world.
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether != null) {
            RtPlayer there = new RtPlayer(nether, new GameProfile(player.getUUID(), "RTWell"));
            QuestCapabilities.get(there).ifPresent(d -> d.add(copy));
            BlockPos netherPos = new BlockPos(origin.getX() + 1, 64, origin.getZ() + 1);
            nether.setBlockAndUpdate(netherPos.below(), Blocks.NETHERRACK.defaultBlockState());
            nether.setBlockAndUpdate(netherPos, Blocks.AIR.defaultBlockState());
            BlockPos inNether = placeAt(there, nether, netherPos.below(), Items.STONE_BRICKS, Direction.UP);
            PlacementEvidence.commitPending(server);
            String line = there.actionBar.isEmpty() ? "(none)" : there.actionBar.get(there.actionBar.size() - 1);
            sink.accept("well nether: placed at " + inNether + ", count " + copy.progress(0).count()
                    + ", action bar '" + line + "'");
            sink.accept("WELL_DIMENSION " + (inNether != null && copy.progress(0).count() == 7 ? "PASS" : "FAIL")
                    + " expected the same X/Z in the Nether to count nothing");
            QuestCapabilities.get(there).ifPresent(d -> d.remove(copy));
        } else {
            sink.accept("WELL_DIMENSION SKIPPED: no Nether on this server");
        }

        for (Component line : QuestRepair.inspect(player, copy)) {
            sink.accept("well inspect: " + line.getString());
        }
        data.remove(copy);
    }

    // ------------------------------------------------------------------ torches

    private void torch() {
        BlockPos origin = level.getSharedSpawnPos().offset(150, 0, -150);
        RtPlayer player = new RtPlayer(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-0000000e1081"),
                "RTTorch"));
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        QuestDefinition def = QuestRegistry.get(TORCH).orElse(null);
        if (data == null || def == null) {
            sink.accept("TORCH SKIPPED: quest data " + (data != null) + ", definition " + (def != null));
            return;
        }
        ActiveQuest copy = ActiveQuest.create(TORCH, UUID.randomUUID(), Component.literal("Garrick"), null,
                level.dimension().location(), level.getGameTime(), def.objectives().size(), null);
        level.getChunk(origin.getX() >> 4, origin.getZ() >> 4); // load the site before reading its height
        level.getChunk((origin.getX() + 3) >> 4, origin.getZ() >> 4);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, origin.getX(), origin.getZ());
        copy.freezeLocation("home_village", FrozenLocation.village(new BlockPos(origin.getX(), ground, origin.getZ()),
                level.dimension().location(), 181));
        QuestDrift.capture(copy, def);
        data.add(copy);

        // A post to hang torches on: a stone pillar two high.
        BlockPos post = new BlockPos(origin.getX() + 3, ground, origin.getZ());
        level.setBlockAndUpdate(post, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(post.above(), Blocks.STONE.defaultBlockState());
        BlockPos wall = placeAt(player, level, post.above(), Items.TORCH, Direction.NORTH);
        PlacementEvidence.commitPending(server);
        String wallBlock = wall == null ? "none" : level.getBlockState(wall).getBlock().toString();
        int afterWall = copy.progress(0).count();
        BlockPos standing = placeOn(player, origin.offset(-3, 0, 2), Items.TORCH, Direction.UP);
        PlacementEvidence.commitPending(server);
        int afterStanding = copy.progress(0).count();
        BlockPos soul = placeOn(player, origin.offset(-5, 0, -2), Items.SOUL_TORCH, Direction.UP);
        PlacementEvidence.commitPending(server);
        int afterSoul = copy.progress(0).count();
        sink.accept("torch: wall at " + wall + " (" + wallBlock + ") count " + afterWall + "; standing at " + standing
                + " count " + afterStanding + "; soul torch at " + soul + " count " + afterSoul);
        sink.accept("TORCH " + (wall != null && wallBlock.contains("wall_torch") && afterWall == 1 && afterStanding == 2
                && soul != null && afterSoul == 2 ? "PASS" : "FAIL")
                + " expected a wall torch and a standing torch to count, a soul torch not to");
        data.remove(copy);
    }

    private void torchUpgrade() {
        QuestDefinition def = QuestRegistry.get(TORCH).orElse(null);
        if (def == null) {
            sink.accept("TORCH_UPGRADE SKIPPED: no definition");
            return;
        }
        String old = BundledCompatibleMigrations.entries(TORCH).get(0).before();
        String fingerprint = BundledObjectiveMigrations.fingerprint(old).orElse("");
        ActiveQuest held = ActiveQuest.create(TORCH, UUID.randomUUID(), Component.literal("Garrick"), null,
                level.dimension().location(), level.getGameTime(), def.objectives().size(), null);
        held.setObjectiveFingerprints(List.of(fingerprint));
        held.progress(0).setCount(5);
        QuestDefinition resolved = held.resolve(def);
        boolean drifted = QuestDrift.drifted(held, resolved);
        sink.accept("torch upgrade: source " + QuestRegistry.sourceOf(TORCH).orElse("?") + ", marked "
                + held.hasContentMigration(BundledCompatibleMigrations.ORDINARY_TORCHES_1_8_1) + ", drifted " + drifted
                + ", count " + held.progress(0).count());
        sink.accept("TORCH_UPGRADE " + (!fingerprint.isEmpty()
                && held.hasContentMigration(BundledCompatibleMigrations.ORDINARY_TORCHES_1_8_1) && !drifted
                && held.progress(0).count() == 5 ? "PASS" : "FAIL")
                + " expected a 1.8.0 copy to continue under the corrected objective with its five torches");
    }

    // ------------------------------------------------------------------ multi-placement

    private void beds() {
        BlockPos origin = level.getSharedSpawnPos().offset(-150, 0, -150);
        RtPlayer player = new RtPlayer(level, new GameProfile(UUID.fromString("7a7a7a7a-0000-4000-8000-0000000eb0d5"),
                "RTBeds"));
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        QuestDefinition def = QuestRegistry.get(BEDS).orElse(null);
        if (data == null || def == null) {
            sink.accept("BEDS SKIPPED: quest data " + (data != null) + ", definition " + (def != null));
            return;
        }
        ActiveQuest copy = ActiveQuest.create(BEDS, UUID.randomUUID(), Component.literal("giver"), null,
                level.dimension().location(), level.getGameTime(), def.objectives().size(), null);
        QuestDrift.capture(copy, def);
        data.add(copy);
        BlockPos first = placeOn(player, origin, Items.WHITE_BED, Direction.UP);
        BlockPos second = placeOn(player, origin.offset(0, 0, 4), Items.WHITE_BED, Direction.UP);
        PlacementEvidence.commitPending(server);
        int count = copy.progress(0).count();
        sink.accept("beds: placed at " + first + " and " + second + ", count " + count);
        sink.accept("BEDS " + (first != null && second != null && count == 2 ? "PASS" : "FAIL")
                + " expected two beds to count as two, not four halves");
        data.remove(copy);
    }

    // ------------------------------------------------------------------ helpers

    /** Places {@code item} on top of the surface at {@code pos}'s X/Z; the placed position, or null. */
    private BlockPos placeOn(RtPlayer player, BlockPos pos, Item item, Direction face) {
        level.getChunk(pos.getX() >> 4, pos.getZ() >> 4); // never place into an unloaded chunk
        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).below();
        return placeAt(player, level, ground, item, face);
    }

    /** Uses {@code item} on {@code face} of the block at {@code against}, through the item's own use path. */
    private static BlockPos placeAt(RtPlayer player, ServerLevel level, BlockPos against, Item item, Direction face) {
        player.moveTo(against.getX() + 0.5, against.getY() + 1, against.getZ() + 2.5, 0, 0);
        ItemStack stack = new ItemStack(item, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 hitAt = Vec3.atCenterOf(against).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        BlockHitResult hit = new BlockHitResult(hitAt, face, against, false);
        InteractionResult result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        return result.consumesAction() ? against.relative(face) : null;
    }
}
