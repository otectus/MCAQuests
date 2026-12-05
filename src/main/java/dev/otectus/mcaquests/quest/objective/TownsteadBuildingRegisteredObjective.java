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
    private static final String K_PRE_EXISTING = "townstead_buildings_at_accept";
    /** {@code progress.extra()}: the counting rule; 2 counts complete buildings only (1.8.2). Absent: every registered one. */
    static final String K_RULE = "townstead_building_rule";
    /** {@code progress.extra()}: the village bound for a copy accepted before its village was recorded (1.8.2). */
    static final String K_VILLAGE = "townstead_building_village";
    static final String K_VILLAGE_DIMENSION = "townstead_building_village_dimension";
    static final int RULE_COMPLETE_ONLY = 2;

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
        /* A building is a place you arrive at, not a block you stand on. */
        final int arriveRadius = 12;
        Optional<TownsteadVillageRef> village = boundVillage(player, active, progress);
        ServerLevel villageLevel = village.map(v -> v.level(player.getServer())).orElse(null);
        if (villageLevel == null) {
            return TownsteadObjective.super.guidance(player, active, progress, level);
        }
        return qualifyingIgnoringLevel(player, village.get()).orElse(List.of()).stream()
                .min(Comparator.comparingDouble(b -> b.center().distSqr(player.blockPosition())))
                .map(building -> dev.otectus.mcaquests.quest.guidance.GuidanceTarget.ofPos(
                        building.center(), villageLevel,
                        dev.otectus.mcaquests.quest.guidance.GuidanceKind.STRUCTURE,
                        TownsteadNames.building(buildingType), arriveRadius, false))
                .or(() -> TownsteadObjective.super.guidance(player, active, progress, level));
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
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                               ServerLevel level) {
        // A fresh acceptance -- nothing snapshotted, nothing counted -- is held to the 1.8.2 rule.
        if (!progress.extra().contains(K_RULE) && !progress.extra().contains(K_PRE_EXISTING) && progress.count() == 0) {
            progress.extra().putInt(K_RULE, RULE_COMPLETE_ONLY);
        }
        if (!requireNewOrUpgraded || progress.extra().contains(K_PRE_EXISTING)) {
            return;
        }
        Optional<TownsteadVillageRef> village = boundVillage(player, active, progress);
        Optional<List<TownsteadVillageBuilding>> buildings = village.flatMap(v -> qualifyingIgnoringLevel(player, v));
        if (buildings.isEmpty()) {
            return; // the village could not be read: snapshot on the first poll that can, never "none existed"
        }
        CompoundTag existing = new CompoundTag();
        for (TownsteadVillageBuilding building : buildings.get()) {
            existing.putInt(String.valueOf(building.id()), building.level());
        }
        // Written even when empty: its presence is what records that the snapshot was taken, so a
        // village that had no docks at accept time is not re-snapshotted after one is built.
        progress.extra().put(K_PRE_EXISTING, existing);
    }

    /** Pauses, with the reason, while the village this copy is about cannot be named or read (1.8.2). */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        if (boundVillage(player, active, progress).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.building_village_unknown"));
        }
        return Optional.empty();
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        ServerLevel level = (ServerLevel) player.level();
        Optional<TownsteadVillageRef> village = boundVillage(player, quest, progress);
        if (village.isEmpty()) {
            return false;
        }
        if (requireNewOrUpgraded && !progress.extra().contains(K_PRE_EXISTING)) {
            freezeBaseline(player, quest, progress, level);
            return false;
        }
        Optional<List<TownsteadVillageBuilding>> buildings = qualifyingIgnoringLevel(player, village.get());
        if (buildings.isEmpty()) {
            return false; // unreadable: the count stays where it was rather than dropping to zero
        }
        CompoundTag existing = progress.extra().getCompound(K_PRE_EXISTING);
        boolean completeOnly = progress.extra().getInt(K_RULE) >= RULE_COMPLETE_ONLY;

        int qualifying = 0;
        for (TownsteadVillageBuilding building : buildings.get()) {
            if (building.level() < minimumLevel) {
                continue;
            }
            if (minimumSize.isPresent() && building.size() < minimumSize.getAsInt()) {
                continue;
            }
            if (completeOnly && !building.completeOrUnknown()) {
                continue; // registered but missing blocks its type requires
            }
            if (requireNewOrUpgraded) {
                String key = String.valueOf(building.id());
                // New building, or one that has risen above the tier it was at when we started.
                if (existing.contains(key) && building.level() <= existing.getInt(key)) {
                    continue;
                }
            }
            qualifying++;
        }

        if (qualifying <= progress.count()) {
            return false;
        }
        progress.setCount(Math.min(count, qualifying));
        return true;
    }

    /**
     * The village this copy is about: the giver's village frozen at acceptance; for a copy accepted before that
     * was recorded, the one bound to it by this objective; failing both, the giver's home the first time the
     * giver is loaded in the acceptance world -- bound once, logged, never followed again.
     */
    Optional<TownsteadVillageRef> boundVillage(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress) {
        if (active.villageId().isPresent()) {
            return Optional.of(new TownsteadVillageRef(active.dimension(), active.villageId().getAsInt()));
        }
        CompoundTag extra = progress.extra();
        if (extra.contains(K_VILLAGE)) {
            net.minecraft.resources.ResourceLocation dimension =
                    net.minecraft.resources.ResourceLocation.tryParse(extra.getString(K_VILLAGE_DIMENSION));
            return dimension == null ? Optional.empty() : Optional.of(new TownsteadVillageRef(dimension, extra.getInt(K_VILLAGE)));
        }
        TownsteadVillageRef acceptance = new TownsteadVillageRef(active.dimension(), -1);
        ServerLevel level = acceptance.level(player.getServer());
        Entity giver = level == null ? null : level.getEntity(active.villagerUuid());
        OptionalInt home = giver == null ? OptionalInt.empty() : McaCompat.getHomeVillageId(giver);
        if (home.isEmpty()) {
            return Optional.empty();
        }
        extra.putInt(K_VILLAGE, home.getAsInt());
        extra.putString(K_VILLAGE_DIMENSION, active.dimension().toString());
        dev.otectus.mcaquests.McaQuests.LOGGER.info("[MCA: Quests] A townstead_building_registered objective of '{}' "
                + "accepted before its village was recorded is now bound to village {} in {}, the giver's home today.",
                active.questId(), home.getAsInt(), active.dimension());
        return Optional.of(new TownsteadVillageRef(active.dimension(), home.getAsInt()));
    }

    /** Every building of the wanted family in the bound village, before tier and size filtering. */
    private Optional<List<TownsteadVillageBuilding>> qualifyingIgnoringLevel(ServerPlayer player, TownsteadVillageRef village) {
        return new TownsteadEvaluation().villageBuildings(player.getServer(), village.dimension(), village.villageId())
                .map(all -> all.stream().filter(building -> building.matches(buildingType)).toList());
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
        // Judged by the rule a copy accepted now would be held to: complete buildings only.
        return context.mca().townstead().villageBuildings(context.player().getServer(),
                        context.villager().level().dimension().location(), village.getAsInt())
                .map(all -> all.stream().filter(b -> b.matches(buildingType) && b.level() >= minimumLevel
                        && (minimumSize.isEmpty() || b.size() >= minimumSize.getAsInt()) && b.completeOrUnknown()).count())
                .orElse(0L) >= count;
    }

    @Override
    public Component describe() {
        return Component.translatable(requireNewOrUpgraded
                        ? "mcaquests.objective.townstead_building_new"
                        : "mcaquests.objective.townstead_building_have",
                count, TownsteadNames.building(buildingType), minimumLevel);
    }
}
