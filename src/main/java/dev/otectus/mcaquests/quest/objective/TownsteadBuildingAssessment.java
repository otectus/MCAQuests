package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadBuildingView;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Shared server evaluation for {@link TownsteadBuildingRegisteredObjective} used consistently by
 * polling, guidance, journal profiles, quest-log context lines, repair previews, and debug commands.
 */
public record TownsteadBuildingAssessment(
        Status status,
        Optional<TownsteadVillageRef> village,
        String villageName,
        String unreadableReason,
        boolean hasBaseline,
        boolean completeOnlyRule,
        int baselineSchema,
        int qualifyingCount,
        int completeFamilyCount,
        int incompleteFamilyCount,
        int unloadedFamilyCount,
        int underTierCount,
        int undersizedCount,
        int preExistingUnchangedCount,
        Optional<TownsteadVillageBuilding> primaryTarget,
        TargetReason targetReason,
        OptionalInt wrongVillageId,
        List<Candidate> candidates) {

    public enum Status {
        CAPABILITY_MISSING,
        VILLAGE_UNKNOWN,
        CENSUS_UNAVAILABLE,
        BASELINE_MISSING,
        COMPLETE,
        INCOMPLETE_UNVERIFIED,
        UNLOADED_CHUNKS,
        INSUFFICIENT_TIER,
        INSUFFICIENT_SIZE,
        PRE_EXISTING_UNCHANGED,
        WRONG_VILLAGE,
        MISSING_REGISTRATION
    }

    public enum TargetReason {
        NONE,
        REPAIR,
        UNLOADED,
        UPGRADE,
        EXISTING_UPGRADEABLE
    }

    public enum Verdict {
        QUALIFIES,
        BLOCKED_BASELINE_MISSING,
        PRE_EXISTING_UNCHANGED,
        UNLOADED_CHUNKS,
        INCOMPLETE_OR_UNVERIFIED,
        INSUFFICIENT_TIER,
        INSUFFICIENT_SIZE
    }

    public record Candidate(
            TownsteadVillageBuilding building,
            Verdict verdict,
            boolean preExisting,
            boolean repairedAccepted) {
    }

    private static final int WRONG_VILLAGE_SEARCH_RADIUS = 96;

    public static TownsteadBuildingAssessment assess(TownsteadBuildingRegisteredObjective objective,
                                                     ServerPlayer player, ActiveQuest active,
                                                     ObjectiveProgress progress) {
        return assess(objective, player.getServer(), (ServerLevel) player.level(), player, active, progress,
                new TownsteadEvaluation(), false);
    }

    public static TownsteadBuildingAssessment assessAndBindLegacy(TownsteadBuildingRegisteredObjective objective,
                                                                  ServerPlayer player, ActiveQuest active,
                                                                  ObjectiveProgress progress,
                                                                  TownsteadEvaluation evaluation) {
        return assess(objective, player.getServer(), (ServerLevel) player.level(), player, active, progress,
                evaluation, true);
    }

    public static TownsteadBuildingAssessment assess(TownsteadBuildingRegisteredObjective objective,
                                                     @Nullable MinecraftServer server,
                                                     @Nullable ServerLevel playerLevel,
                                                     @Nullable ServerPlayer player,
                                                     ActiveQuest active,
                                                     ObjectiveProgress progress,
                                                     TownsteadEvaluation evaluation,
                                                     boolean bindLegacyIfMissing) {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (!bridge.isAvailable() || !bridge.has(TownsteadCapability.READ_BUILDING)
                || objective.featureBlocker().isPresent()) {
            return empty(Status.CAPABILITY_MISSING, Optional.empty(), "", "townstead_unavailable");
        }

        MinecraftServer effectiveServer = server != null ? server : (playerLevel != null ? playerLevel.getServer() : null);
        Optional<TownsteadVillageRef> villageOpt = resolveVillage(effectiveServer, active, progress, bindLegacyIfMissing);
        if (villageOpt.isEmpty()) {
            return empty(Status.VILLAGE_UNKNOWN, Optional.empty(), "", "village_unbound");
        }
        TownsteadVillageRef village = villageOpt.get();
        ServerLevel villageLevel = (playerLevel != null && village.dimension().equals(playerLevel.dimension().location()))
                ? playerLevel : (effectiveServer == null ? null : village.level(effectiveServer));
        String villageName = villageLevel == null ? ""
                : McaCompat.villageName(villageLevel, village.villageId()).orElse("");

        TownsteadEvaluation.VillageBuildingReport report = villageLevel != null
                ? evaluation.evaluateVillageBuildings(villageLevel, village.villageId())
                : evaluation.evaluateVillageBuildings(effectiveServer, village.dimension(), village.villageId());
        if (!report.readable()) {
            return empty(Status.CENSUS_UNAVAILABLE, Optional.of(village), villageName, report.unreadableReason());
        }

        CompoundTag extra = progress.extra();
        boolean hasPreExisting = extra.contains(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING);
        boolean hasBaseline = !objective.requireNewOrUpgraded() || hasPreExisting;
        boolean completeOnly = !extra.contains(TownsteadBuildingRegisteredObjective.K_RULE)
                ? !hasPreExisting && progress.count() == 0
                : extra.getInt(TownsteadBuildingRegisteredObjective.K_RULE) >= TownsteadBuildingRegisteredObjective.RULE_COMPLETE_ONLY;
        int baselineSchema = extra.getInt(TownsteadBuildingRegisteredObjective.K_BASELINE_SCHEMA);
        CompoundTag baselineExisting = extra.getCompound(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING);
        CompoundTag repairAccepted = extra.getCompound(TownsteadBuildingRegisteredObjective.K_REPAIR_ACCEPTED);

        List<Candidate> candidates = new ArrayList<>();
        int qualifyingCount = 0;
        int completeFamilyCount = 0;
        int incompleteFamilyCount = 0;
        int unloadedFamilyCount = 0;
        int underTierCount = 0;
        int undersizedCount = 0;
        int preExistingUnchangedCount = 0;

        for (TownsteadVillageBuilding b : report.buildings()) {
            if (!b.matches(objective.buildingType())) {
                continue;
            }
            boolean meetsTier = b.level() >= objective.minimumLevel();
            boolean meetsSize = objective.minimumSize().isEmpty()
                    || b.size() >= objective.minimumSize().getAsInt();
            boolean completeEnough = !completeOnly || b.completeOrUnknown();
            if (completeEnough) {
                completeFamilyCount++;
            }
            String idKey = String.valueOf(b.id());
            boolean repaired = repairAccepted.contains(idKey);
            boolean preExistingAtBaseline = objective.requireNewOrUpgraded() && hasPreExisting
                    && baselineExisting.contains(idKey) && b.level() <= baselineExisting.getInt(idKey);
            boolean blockedByPreExisting = preExistingAtBaseline && !repaired;
            boolean blockedByMissingBaseline = objective.requireNewOrUpgraded() && !hasPreExisting && !repaired;
            boolean unloaded = !completeEnough && "legacy_synthetic_unloaded_chunks".equals(b.evidenceReason());

            Verdict verdict;
            if (!completeEnough) {
                if (unloaded) {
                    verdict = Verdict.UNLOADED_CHUNKS;
                    unloadedFamilyCount++;
                } else {
                    verdict = Verdict.INCOMPLETE_OR_UNVERIFIED;
                    incompleteFamilyCount++;
                }
            } else if (!meetsTier) {
                verdict = Verdict.INSUFFICIENT_TIER;
                underTierCount++;
            } else if (!meetsSize) {
                verdict = Verdict.INSUFFICIENT_SIZE;
                undersizedCount++;
            } else if (blockedByPreExisting) {
                verdict = Verdict.PRE_EXISTING_UNCHANGED;
                preExistingUnchangedCount++;
            } else if (blockedByMissingBaseline) {
                verdict = Verdict.BLOCKED_BASELINE_MISSING;
            } else {
                verdict = Verdict.QUALIFIES;
                qualifyingCount++;
            }
            candidates.add(new Candidate(b, verdict, preExistingAtBaseline, repaired));
        }

        OptionalInt wrongVillageId = OptionalInt.empty();
        Status status;
        if (progress.count() >= objective.count() || qualifyingCount >= objective.count()) {
            status = Status.COMPLETE;
        } else if (objective.requireNewOrUpgraded() && !hasPreExisting) {
            status = Status.BASELINE_MISSING;
        } else if (incompleteFamilyCount > 0) {
            status = Status.INCOMPLETE_UNVERIFIED;
        } else if (unloadedFamilyCount > 0) {
            status = Status.UNLOADED_CHUNKS;
        } else if (underTierCount > 0) {
            status = Status.INSUFFICIENT_TIER;
        } else if (undersizedCount > 0) {
            status = Status.INSUFFICIENT_SIZE;
        } else if (preExistingUnchangedCount > 0) {
            status = Status.PRE_EXISTING_UNCHANGED;
        } else {
            wrongVillageId = detectWrongVillage(objective, playerLevel, player, village, evaluation, completeOnly);
            status = wrongVillageId.isPresent() ? Status.WRONG_VILLAGE : Status.MISSING_REGISTRATION;
        }

        Optional<TownsteadVillageBuilding> primaryTarget = Optional.empty();
        TargetReason targetReason = TargetReason.NONE;
        if (status != Status.COMPLETE) {
            BlockPos referencePos = player != null ? player.blockPosition() : BlockPos.ZERO;
            Optional<Candidate> ranked = selectTargetCandidate(candidates, referencePos,
                    player != null && village.dimension().equals(player.level().dimension().location()));
            if (ranked.isPresent()) {
                Candidate chosen = ranked.get();
                primaryTarget = Optional.of(chosen.building());
                targetReason = targetReasonFor(chosen);
            }
        }

        return new TownsteadBuildingAssessment(
                status,
                Optional.of(village),
                villageName,
                "",
                hasBaseline,
                completeOnly,
                baselineSchema,
                qualifyingCount,
                completeFamilyCount,
                incompleteFamilyCount,
                unloadedFamilyCount,
                underTierCount,
                undersizedCount,
                preExistingUnchangedCount,
                primaryTarget,
                targetReason,
                wrongVillageId,
                List.copyOf(candidates));
    }

    private static TownsteadBuildingAssessment empty(Status status, Optional<TownsteadVillageRef> village,
                                                     String villageName, String unreadableReason) {
        return new TownsteadBuildingAssessment(
                status, village, villageName, unreadableReason,
                false, true, 0,
                0, 0, 0, 0, 0, 0, 0,
                Optional.empty(), TargetReason.NONE, OptionalInt.empty(), List.of());
    }

    static Optional<TownsteadVillageRef> resolveVillage(@Nullable MinecraftServer server, ActiveQuest active,
                                                        ObjectiveProgress progress, boolean bindLegacyIfMissing) {
        if (active.villageId().isPresent()) {
            return Optional.of(new TownsteadVillageRef(active.dimension(), active.villageId().getAsInt()));
        }
        CompoundTag extra = progress.extra();
        if (extra.contains(TownsteadBuildingRegisteredObjective.K_VILLAGE)) {
            ResourceLocation dim = ResourceLocation.tryParse(
                    extra.getString(TownsteadBuildingRegisteredObjective.K_VILLAGE_DIMENSION));
            return dim == null ? Optional.empty()
                    : Optional.of(new TownsteadVillageRef(dim, extra.getInt(TownsteadBuildingRegisteredObjective.K_VILLAGE)));
        }
        if (!bindLegacyIfMissing || server == null) {
            return Optional.empty();
        }
        ServerLevel level = new TownsteadVillageRef(active.dimension(), -1).level(server);
        Entity giver = level == null ? null : level.getEntity(active.villagerUuid());
        OptionalInt home = giver == null ? OptionalInt.empty() : McaCompat.getHomeVillageId(giver);
        if (home.isEmpty()) {
            return Optional.empty();
        }
        extra.putInt(TownsteadBuildingRegisteredObjective.K_VILLAGE, home.getAsInt());
        extra.putString(TownsteadBuildingRegisteredObjective.K_VILLAGE_DIMENSION, active.dimension().toString());
        McaQuests.LOGGER.info("[MCA: Quests] A townstead_building_registered objective of '{}' "
                        + "accepted before its village was recorded is now bound to village {} in {}, the giver's home today.",
                active.questId(), home.getAsInt(), active.dimension());
        return Optional.of(new TownsteadVillageRef(active.dimension(), home.getAsInt()));
    }

    private static OptionalInt detectWrongVillage(TownsteadBuildingRegisteredObjective objective,
                                                    @Nullable ServerLevel playerLevel,
                                                    @Nullable ServerPlayer player,
                                                    TownsteadVillageRef boundVillage,
                                                    TownsteadEvaluation evaluation,
                                                    boolean completeOnly) {
        if (player == null || playerLevel == null) {
            return OptionalInt.empty();
        }
        OptionalInt nearest = McaCompat.findNearestVillageId(playerLevel, player.blockPosition(),
                WRONG_VILLAGE_SEARCH_RADIUS);
        if (nearest.isEmpty()) {
            return OptionalInt.empty();
        }
        ResourceLocation playerDim = playerLevel.dimension().location();
        if (playerDim.equals(boundVillage.dimension()) && nearest.getAsInt() == boundVillage.villageId()) {
            return OptionalInt.empty();
        }
        TownsteadEvaluation.VillageBuildingReport nearby =
                evaluation.evaluateVillageBuildings(playerLevel, nearest.getAsInt());
        if (!nearby.readable()) {
            return OptionalInt.empty();
        }
        for (TownsteadVillageBuilding b : nearby.buildings()) {
            if (!b.matches(objective.buildingType()) || b.level() < objective.minimumLevel()) {
                continue;
            }
            if (objective.minimumSize().isPresent() && b.size() < objective.minimumSize().getAsInt()) {
                continue;
            }
            if (completeOnly && !b.completeOrUnknown()) {
                continue;
            }
            return nearest;
        }
        return OptionalInt.empty();
    }

    private static Optional<Candidate> selectTargetCandidate(List<Candidate> candidates, BlockPos referencePos,
                                                             boolean sameDimension) {
        return candidates.stream()
                .filter(c -> rankFor(c) >= 0 && c.building().hasCenter())
                .min(Comparator
                        .<Candidate>comparingInt(TownsteadBuildingAssessment::rankFor)
                        .thenComparingDouble(c -> sameDimension
                                ? c.building().center().distSqr(referencePos) : 0.0D)
                        .thenComparingInt(c -> c.building().id()));
    }

    private static int rankFor(Candidate c) {
        return switch (c.verdict()) {
            case INCOMPLETE_OR_UNVERIFIED -> c.preExisting() ? -1 : 0;
            case UNLOADED_CHUNKS -> c.preExisting() ? -1 : 1;
            case INSUFFICIENT_TIER, INSUFFICIENT_SIZE -> 2;
            case PRE_EXISTING_UNCHANGED ->
                    (TownsteadBuildingView.explicitLevel(c.building().type()).isPresent() && c.building().level() < 3)
                            ? 3 : -1;
            case QUALIFIES, BLOCKED_BASELINE_MISSING -> -1;
        };
    }

    private static TargetReason targetReasonFor(Candidate c) {
        return switch (c.verdict()) {
            case INCOMPLETE_OR_UNVERIFIED -> TargetReason.REPAIR;
            case UNLOADED_CHUNKS -> TargetReason.UNLOADED;
            case INSUFFICIENT_TIER, INSUFFICIENT_SIZE -> TargetReason.UPGRADE;
            case PRE_EXISTING_UNCHANGED -> TargetReason.EXISTING_UPGRADEABLE;
            case QUALIFIES, BLOCKED_BASELINE_MISSING -> TargetReason.NONE;
        };
    }

    public String statusSignature() {
        String targetKey = primaryTarget
                .map(b -> b.id() + ":" + b.completeness().name() + ":" + b.evidenceReason())
                .orElse(unreadableReason);
        return status.name() + "|" + targetReason.name() + "|" + targetKey
                + "|w=" + (wrongVillageId.isPresent() ? wrongVillageId.getAsInt() : -1);
    }

    public String displayVillageLabel() {
        if (!villageName.isBlank()) {
            return villageName;
        }
        if (village.isPresent()) {
            return "#" + village.get().villageId();
        }
        return "";
    }

    /** Player-facing explanation of the current status/blocker, routing names through TownsteadNames. */
    public Optional<Component> explanation(TownsteadBuildingRegisteredObjective objective) {
        Component buildingName = dev.otectus.mcaquests.quest.TownsteadNames.building(objective.buildingType());
        String label = displayVillageLabel();
        Component villageText = label.isBlank()
                ? Component.translatable("mcaquests.anchor.village")
                : Component.literal(label);
        return switch (status) {
            case MISSING_REGISTRATION -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.missing_registration", villageText, buildingName));
            case INCOMPLETE_UNVERIFIED -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.incomplete", buildingName, villageText));
            case UNLOADED_CHUNKS -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.unloaded", buildingName, villageText));
            case INSUFFICIENT_TIER -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.insufficient_tier",
                    buildingName, objective.minimumLevel(), villageText));
            case INSUFFICIENT_SIZE -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.insufficient_size",
                    buildingName, objective.minimumSize().orElse(1), villageText));
            case PRE_EXISTING_UNCHANGED -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.pre_existing", buildingName, villageText));
            case WRONG_VILLAGE -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.wrong_village", buildingName, villageText));
            case CENSUS_UNAVAILABLE -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.census_unavailable", villageText));
            case BASELINE_MISSING -> Optional.of(Component.translatable(
                    "mcaquests.townstead.building.status.baseline_missing", villageText));
            case VILLAGE_UNKNOWN -> Optional.of(Component.translatable(
                    "mcaquests.objective.townstead.building_village_unknown"));
            case CAPABILITY_MISSING, COMPLETE -> Optional.empty();
        };
    }
}
