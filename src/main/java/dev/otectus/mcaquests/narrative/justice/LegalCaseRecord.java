package dev.otectus.mcaquests.narrative.justice;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.UUID;

/**
 * Legal case entity strictly decoupled from economic {@code OrderRecord} and quest {@code ActiveQuest}
 * records (Runecraft §08). Unwitnessed losses open investigations only, never automatic accusations.
 */
public final class LegalCaseRecord {

    public enum ChargeKind {
        INVESTIGATION("investigation"),
        CARGO_SEARCH("cargo_search"),
        THEFT("theft"),
        CONTRACT_DISPUTE("contract_dispute");

        private final String serializedName;

        ChargeKind(String serializedName) { this.serializedName = serializedName; }

        public String serializedName() { return serializedName; }

        public static ChargeKind byName(String raw) {
            if (raw != null) {
                String n = raw.trim().toLowerCase(Locale.ROOT);
                for (ChargeKind k : values()) {
                    if (k.serializedName.equals(n)) return k;
                }
            }
            return INVESTIGATION;
        }
    }

    public enum CaseStage {
        OPEN_INVESTIGATION("open_investigation", false),
        HEARING("hearing", false),
        RESTITUTION("restitution", false),
        COMMUNITY_SERVICE("community_service", false),
        EXONERATED("exonerated", true),
        PARDONED("pardoned", true),
        SERVED("served", true);

        private final String serializedName;
        private final boolean closed;

        CaseStage(String serializedName, boolean closed) {
            this.serializedName = serializedName;
            this.closed = closed;
        }

        public String serializedName() { return serializedName; }
        public boolean isClosed() { return closed; }

        public static CaseStage byName(String raw) {
            if (raw != null) {
                String n = raw.trim().toLowerCase(Locale.ROOT);
                for (CaseStage s : values()) {
                    if (s.serializedName.equals(n)) return s;
                }
            }
            return OPEN_INVESTIGATION;
        }
    }

    private final UUID caseId;
    private final String relatedOrderId;
    private final String jurisdictionId;
    @Nullable private final UUID accusedUuid;
    private final String accusedName;
    private final boolean witnessed;
    private final ChargeKind chargeKind;
    private CaseStage stage;
    private long fineAmount;
    private boolean fineSettledOnce;
    private boolean propertyReturnedOnce;
    private boolean releasedOnce;
    private boolean exonerationPayoutGrantedOnce;
    private String clearingReceiptEventId = "";

    public LegalCaseRecord(UUID caseId,
                           String relatedOrderId,
                           String jurisdictionId,
                           @Nullable UUID accusedUuid,
                           String accusedName,
                           boolean witnessed,
                           ChargeKind chargeKind,
                           long fineAmount) {
        this.caseId = caseId;
        this.relatedOrderId = relatedOrderId == null ? "" : relatedOrderId;
        this.jurisdictionId = jurisdictionId == null ? "" : jurisdictionId;
        this.accusedUuid = witnessed ? accusedUuid : null; // Unwitnessed losses cannot accuse an unseen culprit (§08)
        this.accusedName = witnessed && accusedName != null ? accusedName : "Unknown";
        this.witnessed = witnessed;
        this.chargeKind = witnessed ? (chargeKind == null ? ChargeKind.THEFT : chargeKind)
                : (chargeKind == ChargeKind.CARGO_SEARCH ? ChargeKind.CARGO_SEARCH : ChargeKind.INVESTIGATION);
        this.stage = witnessed ? CaseStage.HEARING : CaseStage.OPEN_INVESTIGATION;
        this.fineAmount = Math.max(0L, fineAmount);
    }

    public UUID caseId() { return caseId; }
    public String relatedOrderId() { return relatedOrderId; }
    public String jurisdictionId() { return jurisdictionId; }
    @Nullable public UUID accusedUuid() { return accusedUuid; }
    public String accusedName() { return accusedName; }
    public boolean witnessed() { return witnessed; }
    public ChargeKind chargeKind() { return chargeKind; }
    public CaseStage stage() { return stage; }
    public long fineAmount() { return fineAmount; }
    public boolean fineSettledOnce() { return fineSettledOnce; }
    public boolean propertyReturnedOnce() { return propertyReturnedOnce; }
    public boolean releasedOnce() { return releasedOnce; }
    public boolean exonerationPayoutGrantedOnce() { return exonerationPayoutGrantedOnce; }
    public String clearingReceiptEventId() { return clearingReceiptEventId; }

    public boolean settleFineOnce() {
        if (fineSettledOnce) return false;
        fineSettledOnce = true;
        if (stage == CaseStage.HEARING || stage == CaseStage.RESTITUTION) {
            stage = CaseStage.SERVED;
        }
        return true;
    }

    public boolean markPropertyReturnedOnce() {
        if (propertyReturnedOnce) return false;
        propertyReturnedOnce = true;
        return true;
    }

    public boolean markReleasedOnce() {
        if (releasedOnce) return false;
        releasedOnce = true;
        if (!stage.isClosed()) {
            stage = CaseStage.SERVED;
        }
        return true;
    }

    public boolean exonerateWithReceipt(String receiptEventId) {
        if (stage == CaseStage.EXONERATED || exonerationPayoutGrantedOnce) {
            return false;
        }
        this.stage = CaseStage.EXONERATED;
        this.clearingReceiptEventId = receiptEventId == null ? "" : receiptEventId;
        this.exonerationPayoutGrantedOnce = true;
        this.releasedOnce = true;
        return true;
    }

    public void pardon() {
        this.stage = CaseStage.PARDONED;
        this.releasedOnce = true;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("case_id", caseId);
        tag.putString("order_id", relatedOrderId);
        tag.putString("jurisdiction", jurisdictionId);
        if (accusedUuid != null) tag.putUUID("accused", accusedUuid);
        tag.putString("accused_name", accusedName);
        tag.putBoolean("witnessed", witnessed);
        tag.putString("charge", chargeKind.serializedName());
        tag.putString("stage", stage.serializedName());
        tag.putLong("fine", fineAmount);
        tag.putBoolean("fine_settled", fineSettledOnce);
        tag.putBoolean("prop_returned", propertyReturnedOnce);
        tag.putBoolean("released", releasedOnce);
        tag.putBoolean("exon_paid", exonerationPayoutGrantedOnce);
        if (!clearingReceiptEventId.isEmpty()) tag.putString("receipt_id", clearingReceiptEventId);
        return tag;
    }

    @Nullable
    public static LegalCaseRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("case_id")) return null;
        LegalCaseRecord rec = new LegalCaseRecord(
                tag.getUUID("case_id"),
                tag.getString("order_id"),
                tag.getString("jurisdiction"),
                tag.hasUUID("accused") ? tag.getUUID("accused") : null,
                tag.getString("accused_name"),
                tag.getBoolean("witnessed"),
                ChargeKind.byName(tag.getString("charge")),
                tag.getLong("fine"));
        rec.stage = CaseStage.byName(tag.getString("stage"));
        rec.fineSettledOnce = tag.getBoolean("fine_settled");
        rec.propertyReturnedOnce = tag.getBoolean("prop_returned");
        rec.releasedOnce = tag.getBoolean("released");
        rec.exonerationPayoutGrantedOnce = tag.getBoolean("exon_paid");
        rec.clearingReceiptEventId = tag.getString("receipt_id");
        return rec;
    }
}
