package dev.otectus.mcaquests.narrative.justice;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-authoritative justice ledger keeping {@code OrderRecord}, {@code ActiveQuest}, and
 * {@link LegalCaseRecord} separate while supporting Section 08's Proof Scene exoneration and
 * travel-time-gated {@link CaseCorrectionReport} propagation.
 */
public final class ProofExonerationService extends SavedData {

    public static final String DATA_NAME = "mcaquests_justice";
    public static final int SCHEMA_VERSION = 1;
    public static final SavedData.Factory<ProofExonerationService> FACTORY =
            new SavedData.Factory<>(ProofExonerationService::new, ProofExonerationService::load, null);

    public record CaseCorrectionReport(
            UUID reportId,
            UUID caseId,
            String clearedActorName,
            String localJurisdictionId,
            String targetSettlementId,
            String clearingReceiptEventId,
            long issuedTick,
            long arrivalTick) {

        public boolean hasReached(long nowTick) {
            return nowTick >= arrivalTick;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("report_id", reportId);
            tag.putUUID("case_id", caseId);
            tag.putString("actor", clearedActorName);
            tag.putString("local_jurisdiction", localJurisdictionId);
            tag.putString("target_settlement", targetSettlementId);
            tag.putString("receipt_id", clearingReceiptEventId);
            tag.putLong("issued", issuedTick);
            tag.putLong("arrival", arrivalTick);
            return tag;
        }

        @Nullable
        public static CaseCorrectionReport load(CompoundTag tag) {
            if (tag == null || !tag.hasUUID("report_id")) return null;
            return new CaseCorrectionReport(
                    tag.getUUID("report_id"),
                    tag.getUUID("case_id"),
                    tag.getString("actor"),
                    tag.getString("local_jurisdiction"),
                    tag.getString("target_settlement"),
                    tag.getString("receipt_id"),
                    tag.getLong("issued"),
                    tag.getLong("arrival"));
        }
    }

    public record ExonerationOutcome(
            boolean exoneratedLocally,
            boolean payoutFiredOnce,
            long exonerationPayout,
            @Nullable CaseCorrectionReport correctionReport) {
    }

    private final Map<UUID, LegalCaseRecord> cases = new LinkedHashMap<>();
    private final Map<UUID, CaseCorrectionReport> corrections = new LinkedHashMap<>();
    private final JurisdictionJailResolver jailResolver = new JurisdictionJailResolver();

    public static ProofExonerationService get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized LegalCaseRecord openUnwitnessedInvestigation(String orderId, String jurisdictionId) {
        LegalCaseRecord rec = new LegalCaseRecord(
                UUID.randomUUID(), orderId, jurisdictionId, null, "", false,
                LegalCaseRecord.ChargeKind.INVESTIGATION, 0L);
        cases.put(rec.caseId(), rec);
        setDirty();
        return rec;
    }

    public synchronized LegalCaseRecord openWitnessedCase(String orderId, String jurisdictionId,
                                                        UUID accusedUuid, String accusedName,
                                                        LegalCaseRecord.ChargeKind chargeKind,
                                                        long fineAmount, ResourceLocation dim,
                                                        BlockPos cellAnchor, long servedUntilTick) {
        LegalCaseRecord rec = new LegalCaseRecord(
                UUID.randomUUID(), orderId, jurisdictionId, accusedUuid, accusedName, true, chargeKind, fineAmount);
        cases.put(rec.caseId(), rec);
        jailResolver.resolveOrBindCell(jurisdictionId, dim, cellAnchor);
        jailResolver.detain(accusedUuid, jurisdictionId, rec.caseId(), servedUntilTick);
        setDirty();
        return rec;
    }

    /**
     * Proof Scene (§08): presenting a valid dated {@link DeliverySettledReceipt} clears a wrongly
     * accused carrier locally immediately, fires recovery/exoneration payout strictly once, and
     * dispatches a {@link CaseCorrectionReport} that reaches distant merchants only after travel time.
     */
    public synchronized ExonerationOutcome presentReceiptProof(
            @Nullable MinecraftServer server,
            UUID caseId,
            DeliverySettledReceipt receipt,
            long exonerationPayout,
            String distantMerchantSettlementId,
            long routeTravelTicks,
            long nowTick) {
        LegalCaseRecord rec = cases.get(caseId);
        if (rec == null || receipt == null || !rec.relatedOrderId().equals(receipt.orderId())) {
            return new ExonerationOutcome(false, false, 0L, null);
        }
        if (!rec.exonerateWithReceipt(receipt.eventId())) {
            return new ExonerationOutcome(true, false, 0L, null); // Single-fire payout guard!
        }
        if (rec.accusedUuid() != null) {
            jailResolver.releaseDetainee(rec.accusedUuid(), rec.caseId());
        }
        long arrival = nowTick + Math.max(100L, routeTravelTicks);
        CaseCorrectionReport report = new CaseCorrectionReport(
                UUID.randomUUID(),
                rec.caseId(),
                rec.accusedName(),
                rec.jurisdictionId(),
                distantMerchantSettlementId,
                receipt.eventId(),
                nowTick,
                arrival);
        corrections.put(report.reportId(), report);

        if (server != null && distantMerchantSettlementId != null && !distantMerchantSettlementId.isBlank()) {
            EpistemicLedgerSavedData.get(server).publishPublicOutcome(
                    "correction:" + report.reportId(),
                    distantMerchantSettlementId,
                    receipt.businessDay(),
                    arrival,
                    "mcaquests.justice.case_corrected",
                    true,
                    rec.accusedUuid(),
                    rec.accusedName(),
                    "case_correction");
        }
        setDirty();
        return new ExonerationOutcome(true, true, Math.max(0L, exonerationPayout), report);
    }

    public synchronized boolean hasCorrectionReachedSettlement(String settlementId, UUID caseId, long nowTick) {
        for (CaseCorrectionReport report : corrections.values()) {
            if (report.caseId().equals(caseId) && report.targetSettlementId().equals(settlementId)) {
                return report.hasReached(nowTick);
            }
        }
        return false;
    }

    public synchronized Optional<LegalCaseRecord> getCase(UUID caseId) {
        return Optional.ofNullable(cases.get(caseId));
    }

    public synchronized JurisdictionJailResolver jailResolver() {
        return jailResolver;
    }

    public synchronized List<LegalCaseRecord> allCases() {
        return List.copyOf(cases.values());
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag cl = new ListTag();
        cases.values().forEach(c -> cl.add(c.save()));
        tag.put("cases", cl);
        ListTag cr = new ListTag();
        corrections.values().forEach(r -> cr.add(r.save()));
        tag.put("corrections", cr);
        jailResolver.saveInto(tag);
        return tag;
    }

    public static ProofExonerationService load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static ProofExonerationService load(CompoundTag tag) {
        ProofExonerationService svc = new ProofExonerationService();
        ListTag cl = tag.getList("cases", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            LegalCaseRecord r = LegalCaseRecord.load(cl.getCompound(i));
            if (r != null) svc.cases.put(r.caseId(), r);
        }
        ListTag cr = tag.getList("corrections", Tag.TAG_COMPOUND);
        for (int i = 0; i < cr.size(); i++) {
            CaseCorrectionReport r = CaseCorrectionReport.load(cr.getCompound(i));
            if (r != null) svc.corrections.put(r.reportId(), r);
        }
        svc.jailResolver.loadFrom(tag);
        return svc;
    }
}
