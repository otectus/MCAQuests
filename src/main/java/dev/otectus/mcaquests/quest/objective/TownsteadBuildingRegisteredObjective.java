package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when the giver's village has the buildings asked for (Townstead spec §5.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_building_registered",
 *   "building_type": "dock",
 *   "minimum_level": 2,
 *   "count": 1,
 *   "require_new_or_upgraded": true
 * }
 * }</pre>
 *
 * <p><b>Registered buildings, never blocks.</b> A pile of planks in the shape of a dock is not a dock
 * until MCA has registered it, so a lookalike cannot satisfy this.
 *
 * <p>{@code require_new_or_upgraded} is what makes "build us a dock" mean building one. On acceptance
 * it records the buildings that already qualify, and only something that appears afterwards — or an
 * existing building raised to a higher tier — counts. Without it the objective asks merely that the
 * village <em>have</em> the building, which is the right shape for "make sure we still have a dock"
 * but would otherwise complete instantly in a village that already did.
 *
 * <p><b>The village is the one the quest was accepted for (1.8.2).</b> Before 1.8.2 the village was the
 * giver's <em>current</em> home, read through a giver who had to be loaded in the player's current world: an
 * unloaded giver, or a player in another dimension, stopped all progress, and a giver who moved towns took
 * the quest with them. The village is now the giver's village frozen at acceptance, as a world and an id
 * together, read whether or not the giver is loaded or the player is elsewhere. A copy accepted before
 * MCA: Quests recorded that village (1.5.1) is bound once, from the giver's home the first time the giver is
 * loaded in the acceptance world, and says so in the log; until then it pauses with that reason.
 *
 * <p><b>Complete buildings (1.8.2).</b> A copy accepted on 1.8.2 or later counts only buildings MCA considers
 * complete -- the rule Townstead's spirit and the building project already use -- and an incomplete registered
 * building is reported as such. A copy accepted earlier keeps counting every registered building, as it was
 * accepted under, so no quest already under way changes meaning.
 */
public record TownsteadBuildingRegisteredObjective(String buildingType, int minimumLevel, int count,
                                                   OptionalInt minimumSize,
                                                   boolean requireNewOrUpgraded)
        implements PollingObjective, TownsteadObjective {

    /** {@code progress.extra()} sub-tag: building id -> the tier it was at when the quest was accepted. */
    public static final String K_PRE_EXISTING = "townstead_buildings_at_accept";
    /** {@code progress.extra()}: the counting rule; 2 counts complete buildings only (1.8.2). Absent: every registered one. */
    public static final String K_RULE = "townstead_building_rule";
    /** {@code progress.extra()}: schema version for acceptance baseline snapshots (2 excludes incomplete/undersized). */
    public static final String K_BASELINE_SCHEMA = "townstead_baseline_schema";
    /** {@code progress.extra()}: diagnostic baseline snapshot entries recorded at acceptance. */
    public static final String K_BASELINE_ENTRIES = "townstead_baseline_entries";
    /** {@code progress.extra()}: explicitly operator-accepted building ids via audited QuestRepair. */
    public static final String K_REPAIR_ACCEPTED = "townstead_repair_accepted_buildings";
    /** {@code progress.extra()}: cached status signature from the last poll for dirty-sync at 0/1. */
    public static final String K_LAST_STATUS = "townstead_last_status";
    /** {@code progress.extra()}: the village bound for a copy accepted before its village was recorded (1.8.2). */
    public static final String K_VILLAGE = "townstead_building_village";
    public static final String K_VILLAGE_DIMENSION = "townstead_building_village_dimension";
    public static final int RULE_REGISTRATION_ONLY = 1;
    public static final int RULE_COMPLETE_ONLY = 2;
    public static final int BASELINE_SCHEMA_CURRENT = 2;

    public static final MapCodec<TownsteadBuildingRegisteredObjective> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    Codec.STRING.fieldOf("building_type")
                            .forGetter(TownsteadBuildingRegisteredObjective::buildingType),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "minimum_level", 1)
                            .forGetter(TownsteadBuildingRegisteredObjective::minimumLevel),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1)
                            .forGetter(TownsteadBuildingRegisteredObjective::count),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "minimum_size")
                            .forGetter((TownsteadBuildingRegisteredObjective o) -> o.minimumSize().isPresent()
                                    ? java.util.Optional.of(o.minimumSize().getAsInt())
                                    : java.util.Optional.<Integer>empty()),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_new_or_upgraded", true)
                            .forGetter(TownsteadBuildingRegisteredObjective::requireNewOrUpgraded)
            ).apply(instance, (type, level, count, size, requireNew) ->
                    new TownsteadBuildingRegisteredObjective(type, level, count,
                            size.map(OptionalInt::of).orElseGet(OptionalInt::empty), requireNew)));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_BUILDING_REGISTERED;
    }

    /**
     * Building enumeration is an MCA read, so this needs no Townstead capability of its own — but it is
     * still a {@link TownsteadObjective}, because the type ids it matches come from Townstead and an
     * uninstalled Townstead means those buildings can never exist. Claiming {@code READ_BUILDING}
     * states that honestly and suspends the quest rather than leaving it unwinnable.
     */
    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_BUILDING);
    }


    /**
     * The building the work is about, or the village that needs one.
     *
     * <p>Eleven bundled objectives ask for a dock, a shed or a smokehouse and, until now, pointed at
     * nothing: the type id is a Townstead concept and the mod had no way to turn it into a place. It
     * does — MCA registers every building with a centre, which is what
     * {@link #qualifyingIgnoringLevel} already reads to take its acceptance snapshot.
     *
     * <p>Both readings of this objective get a true answer. "Make sure we still have a dock" points at
     * the dock. "Build us a dock", in a village that has a tier-one one to raise, points at the
     * building to raise; in a village with none at all there is no dock to point at and the answer
     * falls through to the settlement, which is where the player has to build it anyway.
     *
     * <p>Nearest to the player rather than to the giver, because unlike the frozen
     * {@code townstead_building} anchor this is not a commitment — nothing is recorded, the objective
     * counts buildings rather than one chosen building, and the nearest one is the one worth walking
     * to.
     */
    @Override
    public Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress) || !townsteadReady()) {
            return Optional.empty();
        }
        TownsteadBuildingAssessment assessment = TownsteadBuildingAssessment.assess(this, player, active, progress);
        if (assessment.village().isEmpty() || player.getServer() == null) {
            return Optional.empty();
        }
        TownsteadVillageRef village = assessment.village().get();
        ServerLevel villageLevel = village.level(player.getServer());
        if (villageLevel == null) {
            return Optional.empty();
        }
        if (assessment.primaryTarget().isPresent()) {
            TownsteadVillageBuilding target = assessment.primaryTarget().get();
            Component label = switch (assessment.targetReason()) {
                case REPAIR -> Component.translatable("mcaquests.guidance.townstead.repair_site",
                        TownsteadNames.building(buildingType));
                case UNLOADED -> Component.translatable("mcaquests.guidance.townstead.unloaded_site",
                        TownsteadNames.building(buildingType));
                case UPGRADE, EXISTING_UPGRADEABLE -> Component.translatable("mcaquests.guidance.townstead.upgrade_site",
                        TownsteadNames.building(buildingType));
                case NONE -> TownsteadNames.building(buildingType);
            };
            return Optional.of(dev.otectus.mcaquests.quest.guidance.GuidanceTarget.ofPos(
                    target.center(), villageLevel,
                    dev.otectus.mcaquests.quest.guidance.GuidanceKind.STRUCTURE,
                    label, 12, false));
        }
        Optional<net.minecraft.core.BlockPos> villageCenter =
                McaCompat.villageCenter(villageLevel, village.villageId());
        if (villageCenter.isEmpty()) {
            return Optional.empty();
        }
        Component villageLabel = assessment.villageName().isBlank()
                ? Component.translatable("mcaquests.anchor.village")
                : Component.literal(assessment.villageName());
        return Optional.of(dev.otectus.mcaquests.quest.guidance.GuidanceTarget.ofPos(
                villageCenter.get(), villageLevel,
                dev.otectus.mcaquests.quest.guidance.GuidanceKind.VILLAGE,
                villageLabel, 24, false));
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(count, progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        dev.otectus.mcaquests.compat.TownsteadBridge bridge = dev.otectus.mcaquests.compat.TownsteadBridge.Holder.get();
        if (!bridge.isAvailable()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.unavailable"));
        }
        if (!bridge.has(TownsteadCapability.READ_BUILDING)) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.capability_missing"));
        }
        Optional<dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.Blocker> blocker = featureBlocker();
        if (blocker.isPresent()) {
            return Optional.of(blocker.get().reason());
        }
        OptionalInt village = McaCompat.getHomeVillageId(context.villager());
        if (village.isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.unofferable.no_home_village"));
        }
        if (!context.mca().townstead().evaluateVillageBuildings(context.level(), village.getAsInt()).readable()) {
            return Optional.of(Component.translatable("mcaquests.unofferable.townstead_census_unreadable"));
        }
        return Optional.empty();
    }

    /**
     * Re-validates at acceptance before any side effects occur, enforcing a strict giver home village
     * (never falling back to a nearby village for vagrant/homeless givers) and a readable census.
     */
    public Optional<Component> canAccept(ServerPlayer player, @javax.annotation.Nullable Entity villager,
                                         ServerLevel targetLevel, OptionalInt frozenVillageId) {
        dev.otectus.mcaquests.compat.TownsteadBridge bridge = dev.otectus.mcaquests.compat.TownsteadBridge.Holder.get();
        if (!bridge.isAvailable()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.unavailable"));
        }
        if (!bridge.has(TownsteadCapability.READ_BUILDING)) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.capability_missing"));
        }
        Optional<dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.Blocker> blocker = featureBlocker();
        if (blocker.isPresent()) {
            return Optional.of(blocker.get().reason());
        }
        OptionalInt resolved = villager != null ? McaCompat.getHomeVillageId(villager) : frozenVillageId;
        if (resolved.isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.unofferable.no_home_village"));
        }
        if (targetLevel == null || !new TownsteadEvaluation().evaluateVillageBuildings(
                targetLevel, resolved.getAsInt()).readable()) {
            return Optional.of(Component.translatable("mcaquests.unofferable.townstead_census_unreadable"));
        }
        return Optional.empty();
    }

    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                               ServerLevel level) {
        // A fresh acceptance -- nothing snapshotted, nothing counted -- is held to the 1.8.2 rule.
        if (!progress.extra().contains(K_RULE) && !progress.extra().contains(K_PRE_EXISTING) && progress.count() == 0) {
            progress.extra().putInt(K_RULE, RULE_COMPLETE_ONLY);
        }
        if (!requireNewOrUpgraded || progress.extra().contains(K_PRE_EXISTING)) {
            return;
        }
        Optional<TownsteadVillageRef> villageOpt =
                TownsteadBuildingAssessment.resolveVillage(player.getServer(), active, progress, true);
        if (villageOpt.isEmpty()) {
            return;
        }
        TownsteadVillageRef village = villageOpt.get();
        progress.extra().putInt(K_VILLAGE, village.villageId());
        progress.extra().putString(K_VILLAGE_DIMENSION, village.dimension().toString());
        ServerLevel villageLevel = level != null && village.dimension().equals(level.dimension().location())
                ? level : (player.getServer() == null ? null : village.level(player.getServer()));
        TownsteadEvaluation evaluation = new TownsteadEvaluation();
        TownsteadEvaluation.VillageBuildingReport report = villageLevel != null
                ? evaluation.evaluateVillageBuildings(villageLevel, village.villageId())
                : evaluation.evaluateVillageBuildings(player.getServer(), village.dimension(), village.villageId());
        if (!report.readable()) {
            return; // unreadable census: do not capture an empty or guessed baseline
        }
        boolean completeOnly = !progress.extra().contains(K_RULE)
                ? progress.count() == 0
                : progress.extra().getInt(K_RULE) >= RULE_COMPLETE_ONLY;

        CompoundTag existing = new CompoundTag();
        CompoundTag entries = new CompoundTag();
        for (TownsteadVillageBuilding building : report.buildings()) {
            if (!building.matches(buildingType)) {
                continue;
            }
            boolean meetsTier = building.level() >= minimumLevel;
            boolean meetsSize = minimumSize.isEmpty() || building.size() >= minimumSize.getAsInt();
            boolean completeEnough = !completeOnly || building.completeOrUnknown();
            boolean qualified = meetsTier && meetsSize && completeEnough;
            String idKey = String.valueOf(building.id());
            if (qualified) {
                existing.putInt(idKey, building.level());
            }
            CompoundTag detail = new CompoundTag();
            detail.putString("type", building.type());
            detail.putInt("level", building.level());
            detail.putInt("size", building.size());
            detail.putBoolean("complete", completeEnough);
            detail.putBoolean("qualified", qualified);
            detail.putString("source", building.evidenceSource().name());
            entries.put(idKey, detail);
        }
        // Written even when empty: its presence records that a readable baseline was captured.
        progress.extra().putInt(K_BASELINE_SCHEMA, BASELINE_SCHEMA_CURRENT);
        progress.extra().put(K_PRE_EXISTING, existing);
        progress.extra().put(K_BASELINE_ENTRIES, entries);
        progress.extra().putString(K_LAST_STATUS,
                TownsteadBuildingAssessment.assess(this, player, active, progress).statusSignature());
    }

    /** Pauses, with the reason, while the village this copy is about cannot be named (1.8.2). */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        if (TownsteadBuildingAssessment.resolveVillage(player.getServer(), active, progress, false).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.building_village_unknown"));
        }
        return Optional.empty();
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        if (!townsteadReady()) {
            return false;
        }
        TownsteadBuildingAssessment assessment = TownsteadBuildingAssessment.assessAndBindLegacy(
                this, player, quest, progress, new TownsteadEvaluation());
        boolean changed = false;

        int nextCount = Math.min(count, Math.max(progress.count(), assessment.qualifyingCount()));
        if (assessment.status() != TownsteadBuildingAssessment.Status.CENSUS_UNAVAILABLE
                && assessment.status() != TownsteadBuildingAssessment.Status.VILLAGE_UNKNOWN
                && assessment.status() != TownsteadBuildingAssessment.Status.CAPABILITY_MISSING
                && nextCount > progress.count()) {
            progress.setCount(nextCount);
            changed = true;
        }

        String nextStatus = assessment.statusSignature();
        String prevStatus = progress.extra().getString(K_LAST_STATUS);
        if (!nextStatus.equals(prevStatus)) {
            progress.extra().putString(K_LAST_STATUS, nextStatus);
            if (!prevStatus.isEmpty()) {
                changed = true;
            }
        }
        return changed;
    }

    /**
     * The village this copy is about: the giver's village frozen at acceptance; for a copy accepted before that
     * was recorded, the one bound to it by this objective; failing both, the giver's home the first time the
     * giver is loaded in the acceptance world -- bound once, logged, never followed again.
     */
    Optional<TownsteadVillageRef> boundVillage(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress) {
        return TownsteadBuildingAssessment.resolveVillage(player.getServer(), active, progress, true);
    }

    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        if (requireNewOrUpgraded) {
            return false; // nothing is "new" until the snapshot exists
        }
        OptionalInt village = McaCompat.getHomeVillageId(context.villager());
        if (village.isEmpty()) {
            return false;
        }
        TownsteadEvaluation.VillageBuildingReport report =
                context.mca().townstead().evaluateVillageBuildings(context.level(), village.getAsInt());
        if (!report.readable()) {
            return false;
        }
        long matching = report.buildings().stream()
                .filter(b -> b.matches(buildingType) && b.level() >= minimumLevel
                        && (minimumSize.isEmpty() || b.size() >= minimumSize.getAsInt())
                        && b.completeOrUnknown())
                .count();
        return matching >= count;
    }

    @Override
    public Component describe() {
        return Component.translatable(requireNewOrUpgraded
                        ? "mcaquests.objective.townstead_building_new"
                        : "mcaquests.objective.townstead_building_have",
                count, TownsteadNames.building(buildingType), minimumLevel);
    }
}
