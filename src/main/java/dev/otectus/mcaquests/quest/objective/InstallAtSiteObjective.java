package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.BlockTarget;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Optional;

/**
 * Physical site-installation objective ({@code mcaquests:install_at_site}, Runecraft §09).
 *
 * <p>Distinct from delivering spare parts into a pocket or chest: completion requires installing
 * the matching block(s) within {@code radius} of the site anchor and can attribute causal
 * {@code mitigates_cause_category} mitigation directly on settlement orders.
 */
public record InstallAtSiteObjective(
        BlockTarget block,
        LocationAnchor location,
        int radius,
        int count,
        String mitigatesCauseCategory,
        String settlementId,
        String installerRole,
        String payeeRole) implements QuestObjective, AreaObjective {

    public static final MapCodec<InstallAtSiteObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BlockTarget.MAP_CODEC.forGetter(InstallAtSiteObjective::block),
            LocationAnchor.MAP_CODEC.fieldOf("location").forGetter(InstallAtSiteObjective::location),
            StrictCodecs.strictOptional(Codec.intRange(1, 64), "radius", 6).forGetter(InstallAtSiteObjective::radius),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(InstallAtSiteObjective::count),
            StrictCodecs.strictOptional(Codec.STRING, "mitigates_cause_category", "")
                    .forGetter(InstallAtSiteObjective::mitigatesCauseCategory),
            StrictCodecs.strictOptional(Codec.STRING, "settlement_id", "")
                    .forGetter(InstallAtSiteObjective::settlementId),
            StrictCodecs.strictOptional(Codec.STRING, "installer_role", "")
                    .forGetter(InstallAtSiteObjective::installerRole),
            StrictCodecs.strictOptional(Codec.STRING, "payee_role", "")
                    .forGetter(InstallAtSiteObjective::payeeRole)
    ).apply(instance, InstallAtSiteObjective::new));

    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return location.unofferableReason(context)
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                        dev.otectus.mcaquests.quest.template.RegistryKind.BLOCK, block.tag()));
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                dev.otectus.mcaquests.quest.template.RegistryKind.BLOCK, block.tag());
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.INSTALL_AT_SITE;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.install_at_site",
                count, block.describe(), location.describe());
    }

    @Override
    public Component workLine() {
        return Component.translatable("mcaquests.rule.work.install", count, block.describe());
    }

    @Override
    public boolean placesBlocks() {
        return true;
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    @Override
    public Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        return ObjectiveSupport.anchorGuidance(location, player, active, level, radius);
    }

    public WorkOutcome credit(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                              BlockState placed, BlockPos pos, ResourceLocation dimension) {
        if (progress.count() >= count) {
            BuildNearLocationObjective.forgetPending(progress, dimension, pos);
            return WorkOutcome.SATISFIED;
        }
        if (!block.matches(placed)) {
            return WorkOutcome.WRONG_MATERIAL;
        }
        LocationAnchor.Binding binding = location.binding(player, active);
        if (!binding.isBound()) {
            if (location.type() == LocationAnchor.Type.TOWNSTEAD_BUILDING) {
                if (!dimension.equals(active.dimension())) {
                    return WorkOutcome.refused(WorkOutcome.Reason.WRONG_DIMENSION);
                }
                BuildNearLocationObjective.rememberPending(progress, dimension, pos);
                return WorkOutcome.refused(WorkOutcome.Reason.DESTINATION_PENDING);
            }
            return WorkOutcome.refused(binding.status() == LocationAnchor.Binding.Status.PENDING
                    ? WorkOutcome.Reason.DESTINATION_PENDING : WorkOutcome.Reason.DESTINATION_UNAVAILABLE);
        }
        ObjectiveArea.Evaluation where = ObjectiveArea.of(location.type(), binding.location().get(), radius)
                .evaluateBlock(dimension, pos);
        switch (where.verdict()) {
            case WRONG_DIMENSION -> {
                return WorkOutcome.refused(WorkOutcome.Reason.WRONG_DIMENSION);
            }
            case OUTSIDE -> {
                return WorkOutcome.outside(where.blocksOutside());
            }
            default -> {
            }
        }
        if (!progress.addVisited(dimension, pos)) {
            return WorkOutcome.refused(WorkOutcome.Reason.ALREADY_COUNTED);
        }
        progress.add(1);
        if (BuildNearLocationObjective.hasPending(progress) && progress.count() < count) {
            reconcilePending(player, active, progress);
        }
        if (progress.count() >= count && player != null && player.getServer() != null) {
            recordSiteMitigation(player.getServer(),
                    settlementId.isBlank() && active.villageId().isPresent()
                            ? dimension + "|" + active.villageId().getAsInt() : settlementId,
                    mitigatesCauseCategory,
                    player.getServer().overworld().getGameTime());
        }
        return WorkOutcome.CREDITED;
    }

    public boolean reconcilePending(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress) {
        boolean changed = BuildNearLocationObjective.reconcilePendingPlacements(
                player, active, progress, location, radius, block, count);
        if (changed && progress.count() >= count && player != null && player.getServer() != null) {
            recordSiteMitigation(player.getServer(),
                    settlementId.isBlank() && active.villageId().isPresent()
                            ? active.dimension() + "|" + active.villageId().getAsInt() : settlementId,
                    mitigatesCauseCategory,
                    player.getServer().overworld().getGameTime());
        }
        return changed;
    }

    @Override
    public void consumeOnTurnIn(ServerPlayer player, ObjectiveProgress progress) {
        applySiteEffect(player, null, progress);
    }

    /** Applies owed site mitigation cleanly on final turn-in for the resolved settlement key. */
    public void applySiteEffect(ServerPlayer player, @javax.annotation.Nullable ActiveQuest active,
                                ObjectiveProgress progress) {
        if (player == null || player.getServer() == null || !isSatisfied(player, progress)) {
            return;
        }
        String key = settlementId;
        if ((key == null || key.isBlank()) && active != null && active.villageId().isPresent()) {
            key = active.dimension() + "|" + active.villageId().getAsInt();
        }
        recordSiteMitigation(player.getServer(), key, mitigatesCauseCategory,
                player.getServer().overworld().getGameTime());
    }

    public static void recordSiteMitigation(MinecraftServer server, String settlementKey,
                                            String causeCategory, long nowTick) {
        if (server == null || settlementKey == null || settlementKey.isBlank()
                || causeCategory == null || causeCategory.isBlank()) {
            return;
        }
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        ledger.recordMitigation(settlementKey, causeCategory);
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        location.validate("Quest '" + questId + "': objective[" + index + "] location", errors);
    }
}
