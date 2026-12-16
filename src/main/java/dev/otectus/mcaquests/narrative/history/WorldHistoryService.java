package dev.otectus.mcaquests.narrative.history;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.event.CircumstanceEvent;
import dev.otectus.mcaquests.api.event.QuestCompletedEvent;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.WorldChronicleProvider;
import dev.otectus.mcaquests.api.narrative.HistoricalRecordView;
import dev.otectus.mcaquests.api.narrative.NarrativeApi;
import dev.otectus.mcaquests.compat.McaCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Records bounded, significance-filtered world history from resolved circumstances and major quest
 * developments, exposing read views via {@link NarrativeApi} and forwarding milestones to external
 * chronicle providers (Townstead Chronicles today; future Runic Chronicles SPI).
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class WorldHistoryService {

    private static boolean bootstrapped;

    private WorldHistoryService() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        NarrativeApi.wireInternalHooks(null, WorldHistoryService::queryRecent, null, null);
    }

    public static List<HistoricalRecordView> queryRecent(MinecraftServer server, int limit) {
        if (server == null || limit <= 0) {
            return List.of();
        }
        return WorldHistorySavedData.get(server).recent(limit).stream()
                .map(HistoricalRecord::toView)
                .toList();
    }

    public static void record(MinecraftServer server,
                              ResourceLocation dimension,
                              OptionalInt settlementId,
                              HistorySignificance significance,
                              KnowledgeReliability reliability,
                              String category,
                              String summaryKey,
                              Set<UUID> playerIds,
                              Set<UUID> npcIds,
                              @Nullable UUID circumstanceId,
                              Set<String> tags,
                              String sourceModId) {
        if (server == null) {
            return;
        }
        int threshold = McaQuestsConfig.COMMON.historySignificanceThreshold.get();
        if (significance.level() < threshold) {
            return;
        }
        int maxRecords = McaQuestsConfig.COMMON.maxWorldHistoryRecords.get();
        long now = server.overworld().getGameTime();
        HistoricalRecord rec = new HistoricalRecord(
                UUID.randomUUID(),
                now,
                dimension,
                settlementId,
                significance,
                reliability,
                category,
                summaryKey,
                playerIds,
                npcIds,
                circumstanceId,
                null,
                tags,
                sourceModId);
        if (!ChronicleCausalGuard.isGroundedCausalRecord(server, rec)) {
            McaQuests.LOGGER.debug("[MCA: Quests] Rejected ungrounded chronicle record '{}' citing cause '{}'.",
                    summaryKey, rec.citedCauseId());
            return;
        }
        WorldHistorySavedData.get(server).append(rec, maxRecords);

        HistoricalRecordView view = rec.toView();
        for (WorldChronicleProvider chronicle : IntegrationContracts.chronicleProviders()) {
            try {
                chronicle.publishRecord(server, view);
            } catch (Throwable t) {
                McaQuests.LOGGER.debug("[MCA: Quests] Chronicle provider '{}' failed: {}",
                        chronicle.providerId(), t.getMessage());
            }
        }
    }

    @SubscribeEvent
    public static void onCircumstanceResolved(CircumstanceEvent.Resolved event) {
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        record(server,
                event.getDimension(),
                event.getSettlementId(),
                HistorySignificance.NOTABLE,
                KnowledgeReliability.VERIFIED_FACT,
                event.getCategory(),
                "mcaquests.history.circumstance." + event.getTypeId().getPath(),
                Set.of(),
                Set.of(),
                event.getCircumstanceId(),
                Set.of("circumstance:" + event.getTypeId(), "outcome:" + event.getOutcomeTag()),
                McaQuests.MOD_ID);
    }

    @SubscribeEvent
    public static void onQuestCompleted(QuestCompletedEvent event) {
        if (event.getPlayer() == null) {
            return;
        }
        MinecraftServer server = event.getPlayer().getServer();
        if (server == null) {
            return;
        }
        var def = event.getDefinition();
        boolean isMajor = def.chain().isPresent()
                || def.institutionalCommission()
                || def.narrativeMeta().flatMap(m -> m.archetypeId()).isPresent();
        HistorySignificance sig = isMajor ? HistorySignificance.NOTABLE : HistorySignificance.MINOR;
        OptionalInt village = event.getVillager() != null
                ? McaCompat.getHomeVillageId(event.getVillager())
                : OptionalInt.empty();
        Set<UUID> npcs = event.getVillager() != null ? Set.of(event.getVillager().getUUID()) : Set.of();
        String category = def.narrativeMetaOrNone().circumstanceCategory();
        if (category.isBlank()) {
            category = def.category().orElse("general");
        }
        record(server,
                event.getPlayer().level().dimension().location(),
                village,
                sig,
                KnowledgeReliability.VERIFIED_FACT,
                category,
                def.titleKey(),
                Set.of(event.getPlayer().getUUID()),
                npcs,
                null,
                Set.of("quest:" + def.id()),
                McaQuests.MOD_ID);
    }
}
