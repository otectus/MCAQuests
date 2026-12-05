package dev.otectus.mcaquests.rt;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.template.RegistryKind;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import dev.otectus.mcaquests.quest.template.ResolvedValue;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The reported defect, reproduced on whichever MCA: Quests jar is installed (1.8.0; phase {@code repro171}).
 *
 * <p>Written against members that exist unchanged in 1.7.1, so the same fixture jar runs beside the
 * published 1.7.1 artifact: there it shows Egg Hunt and Ink and Quill completing and keeping the goods,
 * with an always-correct delivery charged normally as the control, and it writes a player's quest data
 * — saved by 1.7.1's own code — for the {@code upgrade171} phase to load under 1.8.0.
 */
final class Repro171Rows {

    static final Path SAVE = Path.of("mcaqrt-171-player.dat");
    static final UUID SAVED_PLAYER = UUID.fromString("7a7a7a7a-0000-4000-8000-000000000171");

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Consumer<String> sink;
    private int spot;

    Repro171Rows(MinecraftServer server, Consumer<String> sink) {
        this.server = server;
        this.level = server.overworld();
        this.sink = sink;
    }

    void reproduce() {
        String version = net.neoforged.fml.ModList.get().getModContainerById("mcaquests")
                .map(c -> c.getModInfo().getVersion().toString()).orElse("?");
        sink.accept("repro on mcaquests " + version);
        repro("RPEgg", "unemployed_egg_hunt", Items.EGG, 10);
        repro("RPInk", "librarian_ink_and_quill", Items.INK_SAC, 9);
        repro("RPControl", "cartographer_spare_parchment", Items.PAPER, 15);
    }

    private void repro(String name, String quest, Item goods, int carried) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mcaquests", quest);
        FakePlayer player = player(name);
        Villager giver = villager();
        player.moveTo(giver.getX() - 1.5, giver.getY(), giver.getZ(), 0, 0);
        PlayerQuestData data = QuestCapabilities.get(player).orElseThrow();
        ActiveQuest active = copy(data, id, giver, null);
        player.getInventory().setItem(0, new ItemStack(goods, carried));
        boolean turned = QuestManager.turnIn(player, giver, id);
        sink.accept("REPRO " + quest + " turnIn=" + turned + " questGone=" + !data.active().contains(active)
                + " completions=" + data.history().completionCount(id) + " " + goods + " " + carried + "->"
                + player.getInventory().countItem(goods));
    }

    /** Quest data saved by the installed jar's own code, with copies of the affected quests in flight. */
    void save() throws Exception {
        FakePlayer player = FakePlayerFactory.get(level, new GameProfile(SAVED_PLAYER, "RPSaved"));
        Villager giver = villager();
        PlayerQuestData data = QuestCapabilities.get(player).orElseThrow();
        copy(data, id("unemployed_egg_hunt"), giver, null);
        ActiveQuest bow = copy(data, id("fletcher_a_fine_bow"), giver, null);
        bow.progress(0).setCount(1); // crafted, as ItemCraftedEvent credits it
        copy(data, id("unemployed_a_splash_of_color"), giver, null);
        Map<String, ResolvedValue> values = new LinkedHashMap<>();
        values.put("catch", new ResolvedValue.IdValue(RegistryKind.ITEM, ResourceLocation.withDefaultNamespace("salmon")));
        values.put("count", new ResolvedValue.IntValue(3));
        ActiveQuest fish = copy(data, id("template_fisherman_catch"), giver, new ResolvedTemplate(values));
        fish.progress(0).setCount(3);
        ActiveQuest honey = copy(data, id("honey_for_the_healer"), giver, null);
        QuestDefinition honeyDef = honey.resolve(QuestRegistry.get(id("honey_for_the_healer")).orElseThrow());
        DeliveryLedger.credit(honey.progress(2), DeliveryLedger.fingerprintOf(honeyDef.objectives().get(2)), 3, 8);
        honey.progress(1).setCount(4);
        CompoundTag tag = data.save();
        tag.putString("mcaqrt_giver", giver.getUUID().toString());
        NbtIo.writeCompressed(tag, SAVE);
        java.util.List<String> written = new ArrayList<>();
        data.active().forEach(active -> written.add(active.questId().getPath() + "x" + active.objectiveFingerprints().size()));
        sink.accept("SAVE171 wrote " + data.active().size() + " copies " + written + " to " + SAVE.toAbsolutePath());
    }

    private ActiveQuest copy(PlayerQuestData data, ResourceLocation id, Villager giver, ResolvedTemplate template) {
        QuestDefinition base = QuestRegistry.get(id).orElseThrow(() -> new IllegalStateException(id + " not loaded"));
        ActiveQuest probe = ActiveQuest.create(id, giver.getUUID(), Component.literal("giver"),
                ResourceLocation.withDefaultNamespace("none"), level.dimension().location(), level.getGameTime(),
                OptionalLong.of(level.getDayTime()), OptionalInt.empty(), 0, template, null);
        int objectives = probe.resolve(base).objectives().size();
        ActiveQuest active = ActiveQuest.create(id, giver.getUUID(), Component.literal("giver"),
                ResourceLocation.withDefaultNamespace("none"), level.dimension().location(), level.getGameTime(),
                OptionalLong.of(level.getDayTime()), OptionalInt.empty(), objectives, template, null);
        QuestDrift.capture(active, active.resolve(base));
        data.add(active);
        return active;
    }

    private FakePlayer player(String name) {
        FakePlayer player = FakePlayerFactory.get(level, new GameProfile(
                UUID.nameUUIDFromBytes(("mcaqrt-repro-" + name).getBytes(StandardCharsets.UTF_8)), name));
        player.getInventory().clearContent();
        return player;
    }

    private Villager villager() {
        BlockPos pos = level.getSharedSpawnPos().offset(6 + 4 * (spot++), 0, -6); // inside the spawn chunks
        Entity entity = EntityType.byString("mca:female_villager").map(t -> t.create(level)).orElse(null);
        if (!(entity instanceof Villager villager)) {
            throw new IllegalStateException("MCA villager could not be created: " + entity);
        }
        villager.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.COMMAND, null);
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.NONE));
        level.addFreshEntity(villager);
        return villager;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mcaquests", path);
    }
}
