package dev.otectus.mcaquests.narrative.circumstance;

import dev.otectus.mcaquests.api.event.SituationResolvedEvent;
import dev.otectus.mcaquests.quest.situation.SituationDefinition;
import dev.otectus.mcaquests.quest.situation.SituationRegistry;
import dev.otectus.mcaquests.quest.situation.SituationScope;
import dev.otectus.mcaquests.quest.situation.SituationSignalType;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Mirrors legacy {@link SituationInstance} lifecycle transitions into the persistent
 * {@link Circumstance} ledger so existing situations participate seamlessly in 2.0.0 storytelling
 * without modifying any legacy situation behavior or tests.
 */
public final class SituationCircumstanceBridge {

    private SituationCircumstanceBridge() {
    }

    public static void onSituationOpened(@Nullable MinecraftServer server, SituationInstance instance) {
        if (server == null || instance == null) {
            return;
        }
        Optional<SituationDefinition> defOpt = SituationRegistry.get(instance.defId());
        CircumstanceCategory category = defOpt
                .map(def -> mapCategory(def.trigger().signalType()))
                .orElse(CircumstanceCategory.SAFETY);
        CircumstanceScope scope = defOpt.map(def -> switch (def.scope()) {
            case VILLAGE -> CircumstanceScope.SETTLEMENT;
            case VILLAGER -> CircumstanceScope.NPC;
            case FAMILY -> CircumstanceScope.FAMILY;
        }).orElse(CircumstanceScope.SETTLEMENT);

        long duration = Math.max(200L, instance.deadlineGameTime() - instance.openGameTime());
        CircumstanceManager.OpenSpec spec = new CircumstanceManager.OpenSpec(
                mappedTypeId(instance.defId()),
                category,
                CircumstanceProvenance.OBSERVED_WORLD,
                scope,
                instance.dimension(),
                OptionalInt.of(instance.villageId()),
                null,
                null,
                null,
                65,
                80,
                duration,
                0L,
                "mcaquests",
                externalKey(instance.instanceId()),
                instance.villagerUuid().orElse(null));
        CircumstanceManager.openOrUpdate(server, spec).ifPresent(c -> {
            c.putMetadata("situation_def", instance.defId().toString());
            c.putMetadata("situation_instance", instance.instanceId().toString());
            CircumstanceSavedData.get(server).markUpdated(c);
        });
    }

    public static void onSituationResolved(@Nullable MinecraftServer server,
                                           UUID situationInstanceId,
                                           SituationResolvedEvent.Resolution resolution,
                                           @Nullable UUID resolvingPlayer) {
        if (server == null || situationInstanceId == null) {
            return;
        }
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        data.findByExternalKey(externalKey(situationInstanceId)).ifPresent(c -> {
            switch (resolution) {
                case SUCCESS -> CircumstanceManager.resolve(server, c.id(), "situation_success", resolvingPlayer);
                case CLEARED -> CircumstanceManager.resolve(server, c.id(), "situation_cleared", null);
                case FAILURE -> CircumstanceManager.expire(server, c.id());
            }
        });
    }

    public static String externalKey(UUID situationInstanceId) {
        return "situation:" + situationInstanceId;
    }

    private static ResourceLocation mappedTypeId(ResourceLocation situationDefId) {
        return ResourceLocation.fromNamespaceAndPath(situationDefId.getNamespace(), "situation_" + situationDefId.getPath().replace('/', '_'));
    }

    private static CircumstanceCategory mapCategory(SituationSignalType signal) {
        return switch (signal) {
            case RAID, HOSTILES_NEAR_HOME, NIGHT, CAPITAL_WAR -> CircumstanceCategory.CONFLICT;
            case VILLAGER_DEATH, MISSING_KIN, TOWNSTEAD_LIFE_TRANSITION -> CircumstanceCategory.FAMILY;
            case INFECTION, TOWNSTEAD_COLLAPSE -> CircumstanceCategory.HEALTH;
            case LOW_FOOD, TOWNSTEAD_NEED -> CircumstanceCategory.FOOD_SUPPLY;
            case VILLAGER_STRANDED -> CircumstanceCategory.SAFETY;
            case TOWNSTEAD_PROFESSION_TIER, TOWNSTEAD_SCHEDULE_DISRUPTION -> CircumstanceCategory.PROFESSION;
            case TOWNSTEAD_SPIRIT, TOWNSTEAD_BUILDING -> CircumstanceCategory.INFRASTRUCTURE;
            case TOWNSTEAD_CALENDAR_TRANSITION -> CircumstanceCategory.CELEBRATION;
            case CAPITAL_INTERREGNUM -> CircumstanceCategory.POLITICS;
        };
    }
}
