package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.McaQuests;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * When the compat registry re-asks its questions.
 *
 * <p>Two hooks, both on the FORGE bus. {@link AddReloadListenerEvent} fires on world load and on
 * {@code /reload}, <b>before</b> quest JSON is parsed and after registries have frozen, which is the
 * only moment at which "does this entity exist?" is both answerable and still useful — the quarantine
 * and every tolerant target are decided during that parse. It also carries the reload's
 * {@code RegistryAccess}, which is the only way to reach dynamic registries such as structures.
 * {@link ServerAboutToStartEvent} covers a dedicated server, where the first world load is the only
 * load and a provider that bound during mod construction may want a second look.
 *
 * <p>Highest priority on the reload hook so the re-probe finishes before {@code QuestDataLoader} adds
 * its listener and starts asking.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class CompatLifecycleEvents {

    private CompatLifecycleEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        dev.otectus.mcaquests.quest.reward.CurrencyProvider.resetCache();
        CompatRegistry.get().reprobeAll("reload", event.getRegistryAccess());
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        dev.otectus.mcaquests.quest.reward.CurrencyProvider.resetCache();
        CompatRegistry.get().reprobeAll("server_start", null);
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        // Reload listeners can consult an old definition during preparation. Clear once more after
        // every loader has applied; a login's sync is harmless and does not rebind third-party classes.
        TownsteadBridge.Holder.get().invalidateDataCaches();
        if (event.getPlayer() == null) {
            // A /reload can load or drop definitions; the outage ledger records which (1.7.0).
            net.minecraft.server.MinecraftServer server = event.getPlayerList().getServer();
            dev.otectus.mcaquests.state.ContentOutageData.sampleNow(server);
            // And every open view built from the old catalogue is refreshed, not left to go stale until
            // it is closed: project menus, the log and tracker, and any open Quests menu (1.7.0).
            refreshOpenViews(server);
        }
    }

    /**
     * Refreshes every open view built from an answer that just changed: project menus, each player's log and
     * tracker, and any open Quests menu. Used after a reload (1.7.0) and, since 1.8.2, when a world's Townstead
     * settings switch a system on or off, so a paused quest says why at once instead of on its next push.
     */
    public static void refreshOpenViews(net.minecraft.server.MinecraftServer server) {
        if (server == null) {
            return;
        }
        dev.otectus.mcaquests.project.ProjectMenuSessions.refreshAll(server);
        for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
            dev.otectus.mcaquests.quest.QuestManager.syncLog(player);
            dev.otectus.mcaquests.quest.JournalService.markDirty(player.getUUID());
            dev.otectus.mcaquests.project.ProjectManager.syncProjects(player);
            dev.otectus.mcaquests.network.QuestNetwork.CHANNEL.send(
                    net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                    new dev.otectus.mcaquests.network.QuestMenusStaleS2CPacket());
        }
    }

    /**
     * Townstead does not report the settings a world loads with (1.8.2), so they are read here: once the
     * server has started, and again when the Overworld loads, which on an integrated server is also where a
     * different world's settings arrive.
     */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        TownsteadFeatureAvailability.refresh(event.getServer());
    }

    @SubscribeEvent
    public static void onLevelLoad(net.minecraftforge.event.level.LevelEvent.Load event) {
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            TownsteadFeatureAvailability.refresh(level.getServer());
        }
    }

    /** The slow reconciliation pass for a settings change Townstead's event did not deliver (1.8.2). */
    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END
                && event.getServer().getTickCount() % TownsteadFeatureAvailability.RECONCILE_TICKS == 0) {
            TownsteadFeatureAvailability.reconcile(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TownsteadBridge.Holder.get().invalidateDataCaches();
        TownsteadFeatureAvailability.clear();
        dev.otectus.mcaquests.quest.reward.CurrencyProvider.resetCache();
    }
}
