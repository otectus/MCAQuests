package dev.otectus.mcaquests.narrative.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.event.ProjectEvent;
import dev.otectus.mcaquests.api.event.QuestCompletedEvent;
import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.api.event.SituationResolvedEvent;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.event.VillagerProfessionEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.OptionalInt;

/**
 * Translates internal Forge, MCA, quest, project, and situation events into normalized
 * {@link NarrativeEvent}s without scanning all entities or creating recursive loops.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class InternalEventPublishers {

    private InternalEventPublishers() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        NarrativeEventBus.restorePending(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        NarrativeEventBus.resetForTest();
    }

    @SubscribeEvent
    public static void onQuestCompleted(QuestCompletedEvent event) {
        MinecraftServer server = event.getPlayer().getServer();
        if (server == null) return;
        ServerLevel level = (ServerLevel) event.getPlayer().level();
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.QUEST_COMPLETED.id())
                .sourceModId(McaQuests.MOD_ID)
                .gameTime(level.getGameTime())
                .dimension(level.dimension().location())
                .addPlayer(event.getPlayer().getUUID())
                .put("quest_id", event.getQuestId().toString())
                .dedupeKey("qc:" + event.getQuestId() + ":" + event.getPlayer().getUUID() + ":" + level.getGameTime());
        if (event.getVillager() != null) {
            b.addNpc(event.getVillager().getUUID()).pos(event.getVillager().blockPosition());
            McaCompat.getHomeVillageId(event.getVillager()).ifPresent(b::settlementId);
        }
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public static void onQuestFailed(QuestFailedEvent event) {
        MinecraftServer server = event.getPlayer().getServer();
        if (server == null) return;
        ServerLevel level = (ServerLevel) event.getPlayer().level();
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.QUEST_FAILED.id())
                .sourceModId(McaQuests.MOD_ID)
                .gameTime(level.getGameTime())
                .dimension(level.dimension().location())
                .addPlayer(event.getPlayer().getUUID())
                .put("quest_id", event.getQuestId().toString())
                .put("reason", event.getReason().name())
                .dedupeKey("qf:" + event.getQuestId() + ":" + event.getPlayer().getUUID() + ":" + level.getGameTime());
        if (event.getVillager() != null) {
            b.addNpc(event.getVillager().getUUID()).pos(event.getVillager().blockPosition());
            McaCompat.getHomeVillageId(event.getVillager()).ifPresent(b::settlementId);
        }
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public static void onProjectCompleted(ProjectEvent.Completed event) {
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        net.minecraft.resources.ResourceLocation dim = event.state().anchorDimension() != null
                ? event.state().anchorDimension()
                : net.minecraft.world.level.Level.OVERWORLD.location();
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.CONSTRUCTION_COMPLETED.id())
                .sourceModId(McaQuests.MOD_ID)
                .gameTime(now)
                .dimension(dim)
                .put("project_id", event.definition().id().toString())
                .dedupeKey("pc:" + event.definition().id() + ":" + event.state().identity());
        event.state().villageId().ifPresent(b::settlementId);
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onVillagerDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || !McaCompat.isMcaVillager(entity)) return;
        MinecraftServer server = entity.getServer();
        if (server == null) return;
        ServerLevel level = (ServerLevel) entity.level();
        var property = dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData.get(server);
        var assets = property.propertyOf(entity.getUUID());
        if (!assets.isEmpty()) {
            // No inferred priority between siblings. Keep contested estates on record.
            var children = McaCompat.relativeCandidates(level, entity, "child").stream()
                    .filter(child -> !child.deceased()).toList();
            if (children.size() == 1 && children.get(0).isAlive()) {
                var heir = children.get(0);
                for (var artifact : assets) {
                    dev.otectus.mcaquests.narrative.succession.HeirPropertyTransfer.transferHeirloomProperty(
                            property, artifact, entity.getUUID(), heir.uuid(), heir.name() == null ? "" : heir.name(),
                            McaCompat.getHomeVillageId(entity), level.getGameTime());
                }
            }
        }
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.NPC_DIED.id())
                .sourceModId(McaQuests.MOD_ID)
                .gameTime(level.getGameTime())
                .dimension(level.dimension().location())
                .pos(entity.blockPosition())
                .addNpc(entity.getUUID())
                .put("npc_name", McaCompat.getVillagerDisplayName(entity).getString())
                .dedupeKey("death:" + entity.getUUID());
        McaCompat.getHomeVillageId(entity).ifPresent(b::settlementId);
        NarrativeEventBus.publish(server, b.build());
    }

    public static void publishProfessionChanged(ServerLevel level, Entity villager,
                                                ResourceLocation previous, ResourceLocation current) {
        MinecraftServer server = level.getServer();
        if (server == null || villager == null) return;
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.NPC_PROFESSION_CHANGED.id())
                .sourceModId(McaQuests.MOD_ID)
                .gameTime(level.getGameTime())
                .dimension(level.dimension().location())
                .pos(villager.blockPosition())
                .addNpc(villager.getUUID())
                .put("from", previous == null ? "" : previous.toString())
                .put("to", current == null ? "" : current.toString())
                .dedupeKey("prof:" + villager.getUUID() + ":" + current + ":" + (level.getGameTime() / 20L));
        McaCompat.getHomeVillageId(villager).ifPresent(b::settlementId);
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public static void onSituationResolved(SituationResolvedEvent event) {
        // Guarded cleanly; SituationCircumstanceBridge handles direct circumstance updates.
    }
}
