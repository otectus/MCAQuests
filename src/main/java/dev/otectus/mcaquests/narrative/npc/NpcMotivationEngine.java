package dev.otectus.mcaquests.narrative.npc;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.event.QuestAbandonedEvent;
import dev.otectus.mcaquests.api.event.QuestCompletedEvent;
import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.api.narrative.NarrativeApi;
import dev.otectus.mcaquests.api.narrative.NpcProfileView;
import dev.otectus.mcaquests.compat.McaCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Derives NPC personal/professional motivations lazily from authoritative MCA state
 * (profession, family, personality, age, home settlement) and records lasting episodic memories
 * from quest outcomes without duplicating MCA entity storage.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class NpcMotivationEngine {

    private static final long REDERIVE_INTERVAL_TICKS = 6000L;
    private static boolean bootstrapped;

    private NpcMotivationEngine() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        NarrativeApi.wireInternalHooks(null, null, NpcMotivationEngine::getProfileView, null);
    }

    public static Optional<NpcProfileView> getProfileView(MinecraftServer server, UUID npcUuid) {
        if (server == null || npcUuid == null) {
            return Optional.empty();
        }
        NpcProfileSavedData data = NpcProfileSavedData.get(server);
        Entity loaded = findLoadedEntity(server, npcUuid);
        if (loaded != null) {
            observeVillager(server, loaded);
        }
        String endeavorSummary = NpcAutonomySavedData.get(server).active().stream()
                .filter(e -> e.npcUuid().equals(npcUuid))
                .map(e -> e.approachId() + " (" + e.simulationMode().serializedName() + ")")
                .findFirst()
                .orElse(null);
        return data.get(npcUuid).map(p -> p.toView(endeavorSummary));
    }

    /**
     * Lazily refreshes an NPC's derived motivations from live MCA traits.
     */
    public static NpcNarrativeProfile observeVillager(MinecraftServer server, Entity villager) {
        NpcProfileSavedData data = NpcProfileSavedData.get(server);
        NpcNarrativeProfile profile = data.getOrCreate(villager.getUUID());
        long now = server.overworld().getGameTime();
        if (profile.lastDerivedTick() >= 0L && (now - profile.lastDerivedTick()) < REDERIVE_INTERVAL_TICKS) {
            return profile;
        }

        String name = McaCompat.getVillagerDisplayName(villager).getString();
        Optional<ResourceLocation> profession = McaCompat.getProfessionId(villager);
        OptionalInt settlementId = McaCompat.getHomeVillageId(villager);
        profile.updateIdentity(name, profession.orElse(null), settlementId, now);
        profile.pruneExpiredMotivations(now);

        deriveFromTraitsPure(
                profile,
                profession.map(ResourceLocation::toString).orElse("minecraft:none"),
                McaCompat.getPersonalityName(villager).orElse("neutral"),
                McaCompat.getAgeStateName(villager).orElse("adult"),
                McaCompat.getMoodValue(villager).orElse(0),
                McaCompat.isAdult(villager),
                now);
        data.markDirty();
        return profile;
    }

    /**
     * Pure deterministic motivation derivation usable in unit tests and offline inspections.
     */
    public static void deriveFromTraitsPure(NpcNarrativeProfile profile,
                                            String professionId,
                                            String personality,
                                            String ageState,
                                            int moodValue,
                                            boolean isAdult,
                                            long now) {
        if (!isAdult || "teen".equals(ageState) || "adolescent".equals(ageState)) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.PROFESSIONAL_AMBITION,
                    "seek_apprenticeship",
                    68, null, now, now + 48000L));
        } else if (professionId.endsWith("none") || professionId.endsWith("nitwit")) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.FINANCIAL_CONCERN,
                    "find_steady_trade",
                    72, null, now, now + 48000L));
        } else if (professionId.contains("smith") || professionId.contains("mason")
                || professionId.contains("tanner") || professionId.contains("jeweler")) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.PROFESSIONAL_AMBITION,
                    "craft_masterwork_and_train",
                    65, null, now, now + 72000L));
        } else if (professionId.contains("farmer") || professionId.contains("shepherd")) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.IMMEDIATE_NEED,
                    "secure_harvest_surplus",
                    62, null, now, now + 48000L));
        } else if (professionId.contains("cleric") || professionId.contains("priest")) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.RELIGIOUS_INTEREST,
                    "tend_community_faith",
                    64, null, now, now + 72000L));
        } else if (professionId.contains("guard") || professionId.contains("knight")
                || professionId.contains("archer")) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.PERSONAL_OBLIGATION,
                    "protect_settlement_roads",
                    70, null, now, now + 48000L));
        }

        String normalizedPersonality = dev.otectus.mcaquests.quest.condition.McaConditionCodecs
                .normalizePersonality(personality);
        if ("greedy".equals(normalizedPersonality) || "confident".equals(normalizedPersonality)
                || "ambitious".equals(normalizedPersonality)) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.FINANCIAL_CONCERN, "expand_venture", 60, null, now, now + 48000L));
        } else if ("kind".equals(normalizedPersonality) || "friendly".equals(normalizedPersonality)
                || "peppy".equals(normalizedPersonality) || "upbeat".equals(normalizedPersonality)
                || "extroverted".equals(normalizedPersonality) || "playful".equals(normalizedPersonality)
                || "peaceful".equals(normalizedPersonality)) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.SOCIAL_RELATIONSHIP, "host_community_gathering", 58, null, now, now + 48000L));
        } else if ("gloomy".equals(normalizedPersonality) || "anxious".equals(normalizedPersonality)
                || "sensitive".equals(normalizedPersonality) || "introverted".equals(normalizedPersonality)
                || moodValue < -5) {
            profile.upsertMotivation(new NpcMotivation(
                    MotivationCategory.SAFETY_FEAR, "seek_reassurance", 66, null, now, now + 36000L));
        }
    }

    @SubscribeEvent
    public static void onQuestCompleted(QuestCompletedEvent event) {
        if (event.getPlayer() == null || event.getVillager() == null) return;
        MinecraftServer server = event.getPlayer().getServer();
        if (server == null) return;
        NpcNarrativeProfile p = observeVillager(server, event.getVillager());
        long now = server.overworld().getGameTime();
        p.recordMemory(new NpcMemoryEntry(
                now, event.getPlayer().getUUID(),
                "helped:" + event.getDefinition().id(),
                15,
                "mcaquests.memory.helped_with_quest"));
        NpcProfileSavedData.get(server).markDirty();
    }

    @SubscribeEvent
    public static void onQuestAbandoned(QuestAbandonedEvent event) {
        if (event.getPlayer() == null || event.getVillager() == null) return;
        MinecraftServer server = event.getPlayer().getServer();
        if (server == null) return;
        NpcNarrativeProfile p = observeVillager(server, event.getVillager());
        long now = server.overworld().getGameTime();
        p.recordMemory(new NpcMemoryEntry(
                now, event.getPlayer().getUUID(),
                "abandoned:" + event.getDefinition().id(),
                -5,
                "mcaquests.memory.abandoned_quest"));
        NpcProfileSavedData.get(server).markDirty();
    }

    @SubscribeEvent
    public static void onQuestFailed(QuestFailedEvent event) {
        if (event.getPlayer() == null || event.getVillager() == null) return;
        MinecraftServer server = event.getPlayer().getServer();
        if (server == null) return;
        NpcNarrativeProfile p = observeVillager(server, event.getVillager());
        long now = server.overworld().getGameTime();
        p.recordMemory(new NpcMemoryEntry(
                now, event.getPlayer().getUUID(),
                "failed:" + event.getDefinition().id(),
                -8,
                "mcaquests.memory.failed_quest"));
        NpcProfileSavedData.get(server).markDirty();
    }

    @Nullable
    private static Entity findLoadedEntity(MinecraftServer server, UUID uuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(uuid);
            if (e != null) {
                return e;
            }
        }
        return null;
    }
}
