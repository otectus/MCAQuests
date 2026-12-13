package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.network.QuestMenusStaleS2CPacket;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.project.ProjectMenuSessions;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import dev.otectus.mcaquests.state.VillagerProfessionsData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;

/**
 * Reevaluates quests and offer sessions when a villager changes profession or loads into a server
 * level, keeping both online and offline players' state synchronized with the villager's actual job.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class VillagerProfessionEvents {

    private VillagerProfessionEvents() {
    }

    /** Called server-side when an MCA villager's {@link VillagerProfession} changes live in a loaded level. */
    public static void onVillagerProfessionChanged(ServerLevel level, Entity villager,
                                                   VillagerProfession previous, VillagerProfession current) {
        if (level.isClientSide() || !McaCompat.isMcaVillager(villager)) {
            return;
        }
        ResourceLocation actual = McaCompat.getProfessionId(villager)
                .orElseGet(() -> BuiltInRegistries.VILLAGER_PROFESSION.getKey(current));
        if (actual == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        UUID villagerUuid = villager.getUUID();
        long now = level.getGameTime();
        VillagerProfessionsData ledger = VillagerProfessionsData.get(server);
        ledger.record(villagerUuid, actual, now);
        ResourceLocation prevId = previous == null ? null : BuiltInRegistries.VILLAGER_PROFESSION.getKey(previous);
        dev.otectus.mcaquests.narrative.event.InternalEventPublishers.publishProfessionChanged(
                level, villager, prevId, actual);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            QuestManager.reconcileVillagerProfession(
                    player, villagerUuid, actual, villager, now, true);
        }
        ProjectMenuSessions.refreshAll(server);
        for (ServerPlayer player : level.players()) {
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new QuestMenusStaleS2CPacket());
        }
    }

    /**
     * Observes loaded villagers joining a server level so pre-1.9.3 saves with stale quest or offer
     * state reconcile automatically as soon as the villager's chunk loads.
     */
    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        if (!McaCompat.isMcaVillager(entity)) {
            return;
        }
        ResourceLocation actual = McaCompat.getProfessionId(entity).orElse(null);
        if (actual == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        UUID villagerUuid = entity.getUUID();
        long now = level.getGameTime();
        VillagerProfessionsData ledger = VillagerProfessionsData.get(server);
        boolean ledgerChanged = ledger.entryOf(villagerUuid).isPresent()
                && ledger.record(villagerUuid, actual, now);

        boolean anyPlayerChanged = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
            if (data == null) {
                continue;
            }
            boolean hasActive = false;
            for (ActiveQuest active : data.active()) {
                if (villagerUuid.equals(active.villagerUuid())) {
                    hasActive = true;
                    break;
                }
            }
            if (!hasActive && data.offers().find(villagerUuid).isEmpty()) {
                continue;
            }
            QuestManager.ProfessionReconcileResult result = QuestManager.reconcileVillagerProfession(
                    player, villagerUuid, actual, entity, now, true);
            if (result.changed()) {
                anyPlayerChanged = true;
            }
        }
        if (anyPlayerChanged && !ledgerChanged) {
            ledger.record(villagerUuid, actual, now);
        }
        if (anyPlayerChanged || ledgerChanged) {
            ProjectMenuSessions.refreshAll(server);
            for (ServerPlayer player : level.players()) {
                QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new QuestMenusStaleS2CPacket());
            }
        }
    }
}
