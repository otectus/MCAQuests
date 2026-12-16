package dev.otectus.mcaquests.narrative.circumstance;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.event.CircumstanceEvent;
import dev.otectus.mcaquests.compat.McaCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Server-authoritative lifecycle manager for persistent world {@link Circumstance}s.
 * Enforces capacity caps, cooldowns, deduplication, and authoritative world-state contradiction checks.
 */
public final class CircumstanceManager {

    /** Hook for external or world modules to veto contradicting fictional circumstances. */
    @FunctionalInterface
    public interface ContradictionEvaluator {
        /** Returns a human-readable contradiction reason if opening {@code spec} would contradict reality. */
        Optional<String> contradictionReason(@Nullable MinecraftServer server, OpenSpec spec);
    }

    public record OpenSpec(
            ResourceLocation typeId,
            CircumstanceCategory category,
            CircumstanceProvenance provenance,
            CircumstanceScope scope,
            ResourceLocation dimension,
            OptionalInt settlementId,
            @Nullable UUID externalSettlementUuid,
            @Nullable ResourceLocation factionId,
            @Nullable BlockPos anchorPos,
            int severity,
            int urgency,
            long durationTicks,
            long cooldownTicks,
            String sourceModId,
            String externalKey,
            @Nullable UUID initialNpcUuid) {
    }

    private static final List<ContradictionEvaluator> CONTRADICTION_EVALUATORS = new CopyOnWriteArrayList<>();

    static {
        // Built-in MCA world contradiction check for fictional shortages/raids.
        registerContradictionEvaluator((server, spec) -> {
            if (server == null || spec.provenance() != CircumstanceProvenance.GENERATED_NARRATIVE) {
                return Optional.empty();
            }
            if (spec.settlementId().isEmpty()) {
                return Optional.empty();
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, spec.dimension()));
            if (level == null) {
                return Optional.empty();
            }
            int villageId = spec.settlementId().getAsInt();
            Optional<CircumstanceTypeDefinition> def = CircumstanceTypeRegistry.get(spec.typeId());
            List<String> checks = def.map(CircumstanceTypeDefinition::contradictionChecks).orElse(List.of());
            String path = spec.typeId().getPath();
            if (checks.contains("surplus_food") || path.contains("food_shortage") || path.contains("failed_harvest")) {
                OptionalInt food = McaCompat.getVillageFoodCount(level, villageId);
                if (food.isPresent() && food.getAsInt() >= 64) {
                    return Optional.of("authoritative_village_food_surplus:" + food.getAsInt());
                }
            }
            if (checks.contains("no_active_raid") && McaCompat.villageCenter(level, villageId)
                    .map(pos -> !McaCompat.isRaidActive(level, pos)).orElse(false)) {
                return Optional.of("no_active_raid_in_settlement");
            }
            for (var contributor : dev.otectus.mcaquests.api.integration.IntegrationContracts.circumstanceContributors()) {
                Optional<String> externalReason = contributor.contradictionReason(
                        server, spec.typeId(), spec.dimension(), spec.settlementId());
                if (externalReason.isPresent()) {
                    return externalReason;
                }
            }
            // Quiet-day & preventative mitigation guard: never reopen shortages mitigated by permanent repairs,
            // and never manufacture crises when settlement stores & safety are healthy.
            String settlementKey = spec.dimension() + "|" + villageId;
            var ledger = dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.get(server);
            if (ledger.isMitigated(settlementKey, spec.typeId().getPath())
                    || ledger.isMitigated(settlementKey, spec.category().serializedName())) {
                return Optional.of("preventative_mitigation_active:" + settlementKey);
            }
            if (spec.category() == CircumstanceCategory.FOOD_SUPPLY) {
                OptionalInt food = McaCompat.getVillageFoodCount(level, villageId);
                if (food.isPresent() && food.getAsInt() >= 24) {
                    return Optional.of("quiet_day_healthy_reserves:" + food.getAsInt());
                }
            }
            return Optional.empty();
        });
    }

    private CircumstanceManager() {
    }

    public static void registerContradictionEvaluator(ContradictionEvaluator evaluator) {
        if (evaluator != null) {
            CONTRADICTION_EVALUATORS.add(evaluator);
        }
    }

    /** Opens or updates a circumstance on a live server, posting lifecycle events. */
    public static Optional<Circumstance> openOrUpdate(MinecraftServer server, OpenSpec spec) {
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        long now = server.overworld().getGameTime();
        int globalCap = McaQuestsConfig.COMMON.maxActiveCircumstancesGlobal.get();
        int settlementCap = McaQuestsConfig.COMMON.maxActiveCircumstancesPerSettlement.get();
        Optional<Circumstance> opened = openOrUpdatePure(data, server, spec, now, globalCap, settlementCap);
        opened.ifPresent(c -> {
            if (c.revision() == 1) {
                MinecraftForge.EVENT_BUS.post(new CircumstanceEvent.Opened(
                        c.id(), c.typeId(), c.category().serializedName(),
                        c.provenance().serializedName(), c.dimension(), c.settlementId(), c.severity()));
            }
        });
        return opened;
    }

    /**
     * Pure core usable directly in unit tests without a running MinecraftServer.
     */
    public static Optional<Circumstance> openOrUpdatePure(CircumstanceSavedData data,
                                                          @Nullable MinecraftServer server,
                                                          OpenSpec spec,
                                                          long now,
                                                          int globalCap,
                                                          int settlementCap) {
        if (spec == null || spec.typeId() == null) {
            return Optional.empty();
        }
        // Check contradiction evaluators before generating non-authoritative narrative state.
        for (ContradictionEvaluator evaluator : CONTRADICTION_EVALUATORS) {
            Optional<String> reason = evaluator.contradictionReason(server, spec);
            if (reason.isPresent()) {
                McaQuests.LOGGER.debug("[MCA: Quests] Suppressed contradicting circumstance '{}': {}",
                        spec.typeId(), reason.get());
                return Optional.empty();
            }
        }

        // Deduplicate by external key first (external simulation / situation bridge).
        if (!spec.externalKey().isEmpty()) {
            Optional<Circumstance> existingByKey = data.findByExternalKey(spec.externalKey());
            if (existingByKey.isPresent() && existingByKey.get().isLive()) {
                Circumstance existing = existingByKey.get();
                if (spec.provenance().isAuthoritative() && !existing.provenance().isAuthoritative()) {
                    existing.setProvenance(spec.provenance());
                }
                existing.applyDelta(0, Math.max(0, spec.severity() - existing.severity()),
                        Math.max(0, spec.urgency() - existing.urgency()), now);
                if (spec.initialNpcUuid() != null) {
                    existing.addAffectedNpc(spec.initialNpcUuid());
                }
                data.markUpdated(existing);
                return Optional.of(existing);
            }
        }

        // Deduplicate active (settlement, typeId) so the same issue updates rather than stacking.
        if (spec.settlementId().isPresent()) {
            for (Circumstance c : data.liveForSettlement(spec.dimension(), spec.settlementId().getAsInt())) {
                if (c.typeId().equals(spec.typeId())) {
                    c.applyDelta(0, Math.max(0, spec.severity() - c.severity()),
                            Math.max(0, spec.urgency() - c.urgency()), now);
                    if (spec.initialNpcUuid() != null) {
                        c.addAffectedNpc(spec.initialNpcUuid());
                    }
                    data.markUpdated(c);
                    return Optional.of(c);
                }
            }
        }

        // Enforce cooldown and caps (authoritative external/observed events bypass fictional cooldowns only if key-bound,
        // otherwise respect settlement caps to protect scalability).
        String scopeKey = spec.settlementId().isPresent()
                ? "settlement:" + spec.dimension() + "|" + spec.settlementId().getAsInt()
                : "dim:" + spec.dimension();
        if (!spec.provenance().isAuthoritative() && data.isOnCooldown(scopeKey, spec.typeId(), now)) {
            return Optional.empty();
        }
        if (globalCap > 0 && data.liveCount() >= globalCap) {
            return Optional.empty();
        }
        if (spec.settlementId().isPresent() && settlementCap > 0
                && data.liveForSettlement(spec.dimension(), spec.settlementId().getAsInt()).size() >= settlementCap) {
            return Optional.empty();
        }

        long expires = spec.durationTicks() > 0L ? now + spec.durationTicks() : 0L;
        Circumstance created = new Circumstance(
                UUID.randomUUID(),
                spec.typeId(),
                spec.category(),
                spec.provenance(),
                spec.scope(),
                spec.dimension(),
                spec.settlementId(),
                spec.severity(),
                spec.urgency(),
                now,
                expires,
                spec.sourceModId(),
                spec.externalKey());
        if (spec.externalSettlementUuid() != null) {
            created.setExternalSettlementUuid(spec.externalSettlementUuid());
        }
        if (spec.factionId() != null) {
            created.setFactionId(spec.factionId());
        }
        if (spec.anchorPos() != null) {
            created.setAnchorPos(spec.anchorPos());
        }
        if (spec.initialNpcUuid() != null) {
            created.addAffectedNpc(spec.initialNpcUuid());
        }
        CircumstanceTypeRegistry.get(spec.typeId()).ifPresent(def ->
                def.potentialConsequences().forEach(created::addPotentialConsequence));
        data.put(created);
        if (spec.cooldownTicks() > 0L) {
            data.setCooldown(created.scopeKey(), spec.typeId(), now + spec.cooldownTicks());
        }
        return Optional.of(created);
    }

    public static boolean applyProgress(MinecraftServer server, UUID circumstanceId,
                                        int progressDelta, int severityDelta, int urgencyDelta,
                                        @Nullable UUID actorNpcOrPlayer) {
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        Optional<Circumstance> opt = data.get(circumstanceId);
        if (opt.isEmpty() || !opt.get().isLive()) {
            return false;
        }
        Circumstance c = opt.get();
        long now = server.overworld().getGameTime();
        c.applyDelta(progressDelta, severityDelta, urgencyDelta, now);
        if (actorNpcOrPlayer != null) {
            c.putMetadata("last_actor", actorNpcOrPlayer.toString());
        }
        data.markUpdated(c);
        if (c.progress() >= 100) {
            resolve(server, circumstanceId, "completed_progress", actorNpcOrPlayer);
        }
        return true;
    }

    public static boolean escalate(MinecraftServer server, UUID circumstanceId,
                                   int nextStage, int severityDelta, int urgencyDelta) {
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        Optional<Circumstance> opt = data.get(circumstanceId);
        if (opt.isEmpty() || !opt.get().isLive()) {
            return false;
        }
        Circumstance c = opt.get();
        long now = server.overworld().getGameTime();
        int oldStage = c.stage();
        c.setStage(Math.max(oldStage + 1, nextStage), now);
        c.applyDelta(0, severityDelta, urgencyDelta, now);
        c.setStatus(CircumstanceStatus.ESCALATING, now);
        data.markUpdated(c);
        MinecraftForge.EVENT_BUS.post(new CircumstanceEvent.Escalated(
                c.id(), c.typeId(), c.category().serializedName(), c.provenance().serializedName(),
                c.dimension(), c.settlementId(), oldStage, c.stage(), c.severity()));
        return true;
    }

    public static boolean deescalate(MinecraftServer server, UUID circumstanceId, int severityReduction) {
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        Optional<Circumstance> opt = data.get(circumstanceId);
        if (opt.isEmpty() || !opt.get().isLive()) {
            return false;
        }
        Circumstance c = opt.get();
        long now = server.overworld().getGameTime();
        c.applyDelta(10, -Math.abs(severityReduction), -Math.abs(severityReduction / 2), now);
        if (c.severity() <= 10) {
            return resolve(server, circumstanceId, "deescalated", null);
        }
        data.markUpdated(c);
        return true;
    }

    public static void associateOpportunity(MinecraftServer server, UUID circumstanceId, UUID opportunityId) {
        if (server == null || circumstanceId == null || opportunityId == null) {
            return;
        }
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        data.get(circumstanceId).ifPresent(c -> {
            c.addOpportunityId(opportunityId);
            data.markUpdated(c);
        });
    }

    public static void advanceOrResolveByOpportunity(MinecraftServer server, UUID circumstanceId,
                                                     String outcomeTag, @Nullable UUID resolverId,
                                                     double contributionFraction) {
        if (server == null || circumstanceId == null) {
            return;
        }
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        Optional<Circumstance> opt = data.get(circumstanceId);
        if (opt.isEmpty() || !opt.get().isLive()) {
            return;
        }
        Circumstance c = opt.get();
        long now = server.overworld().getGameTime();
        int progressDelta = Math.max(25, (int) Math.round(contributionFraction * 100.0));
        int sevDelta = -Math.max(15, progressDelta / 2);
        c.applyDelta(progressDelta, sevDelta, -progressDelta / 4, now);
        if (c.progress() >= 100 || c.severity() <= 10) {
            resolve(server, circumstanceId, outcomeTag, resolverId);
        } else {
            data.markUpdated(c);
        }
    }

    public static boolean resolve(MinecraftServer server, UUID circumstanceId,
                                  String outcomeTag, @Nullable UUID resolverId) {
        return finish(server, circumstanceId, CircumstanceStatus.RESOLVED, outcomeTag, resolverId);
    }

    public static boolean expire(MinecraftServer server, UUID circumstanceId) {
        return finish(server, circumstanceId, CircumstanceStatus.EXPIRED, "expired", null);
    }

    public static boolean retire(MinecraftServer server, UUID circumstanceId, String reason) {
        return finish(server, circumstanceId, CircumstanceStatus.RETIRED, reason, null);
    }

    private static boolean finish(MinecraftServer server, UUID circumstanceId,
                                  CircumstanceStatus terminalStatus, String outcomeTag,
                                  @Nullable UUID resolverId) {
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        Optional<Circumstance> opt = data.get(circumstanceId);
        if (opt.isEmpty() || !opt.get().isLive()) {
            return false;
        }
        Circumstance c = opt.get();
        long now = server.overworld().getGameTime();
        if (resolverId != null) {
            c.putMetadata("resolver", resolverId.toString());
        }
        c.markTerminal(terminalStatus, outcomeTag, now);
        data.markUpdated(c);
        MinecraftForge.EVENT_BUS.post(new CircumstanceEvent.Resolved(
                c.id(), c.typeId(), c.category().serializedName(), c.provenance().serializedName(),
                c.dimension(), c.settlementId(), terminalStatus.serializedName(), outcomeTag));
        return true;
    }

    /** Evaluates escalation and expiration rules for one circumstance on a periodic tick. */
    public static void evaluateTick(MinecraftServer server, Circumstance c, long now) {
        if (!c.isLive()) {
            return;
        }
        if (c.isExpiredAt(now)) {
            expire(server, c.id());
            return;
        }
        if (!McaQuestsConfig.COMMON.enableCircumstanceEscalation.get()) {
            return;
        }
        Optional<CircumstanceTypeDefinition> defOpt = CircumstanceTypeRegistry.get(c.typeId());
        if (defOpt.isEmpty()) {
            return;
        }
        CircumstanceTypeDefinition def = defOpt.get();
        if (c.stage() >= def.maxStage()) {
            return;
        }
        long elapsed = Math.max(0L, now - c.createdTick());
        for (CircumstanceEscalationRule rule : def.escalationRules()) {
            if (rule.matches(c.stage(), elapsed, c.severity())) {
                escalate(server, c.id(), rule.toStage(), rule.severityDelta(), rule.urgencyDelta());
                rule.consequenceTags().forEach(c::addPotentialConsequence);
                break;
            }
        }
    }
}
