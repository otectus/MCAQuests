package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * One building registered in an MCA village, carrying normalized family/tier, completeness,
 * provenance, and center evidence.
 */
public record TownsteadVillageBuilding(
        int id,
        String type,
        String family,
        int level,
        int size,
        Optional<BlockPos> centerOpt,
        Optional<Boolean> rawComplete,
        Completeness completeness,
        EvidenceSource evidenceSource,
        String evidenceReason) {

    public enum Completeness {
        COMPLETE,
        INCOMPLETE,
        UNKNOWN,
        VERIFIED_LEGACY_SYNTHETIC
    }

    public enum EvidenceSource {
        TOWNSTEAD_API_V1,
        MCA_REGISTRY,
        MCA_LEGACY_SYNTHETIC_VERIFIED
    }

    public TownsteadVillageBuilding {
        type = type == null ? "" : type;
        family = (family == null || family.isBlank()) ? TownsteadBuildings.normalise(type) : TownsteadBuildings.normalise(family);
        level = level > 0 ? level : TownsteadBuildingView.levelOf(type);
        centerOpt = centerOpt == null ? Optional.empty() : centerOpt;
        rawComplete = rawComplete == null ? Optional.empty() : rawComplete;
        completeness = completeness == null ? Completeness.UNKNOWN : completeness;
        evidenceSource = evidenceSource == null ? EvidenceSource.MCA_REGISTRY : evidenceSource;
        evidenceReason = evidenceReason == null ? "" : evidenceReason;
    }

    /** The shape before 1.8.2, for a registry read that says nothing about completeness. */
    public TownsteadVillageBuilding(int id, String type, int size, @Nullable BlockPos center) {
        this(id, type, size, center, Optional.empty());
    }

    /** Standard 5-argument constructor preserving full backward compatibility. */
    public TownsteadVillageBuilding(int id, String type, int size, @Nullable BlockPos center,
                                    @Nullable Optional<Boolean> complete) {
        this(id,
                type,
                TownsteadBuildings.normalise(type),
                TownsteadBuildingView.levelOf(type),
                size,
                Optional.ofNullable(center),
                complete == null ? Optional.empty() : complete,
                complete == null || complete.isEmpty() ? Completeness.UNKNOWN
                        : complete.get() ? Completeness.COMPLETE : Completeness.INCOMPLETE,
                EvidenceSource.MCA_REGISTRY,
                complete == null || complete.isEmpty() ? "completeness_unknown"
                        : complete.get() ? "mca_complete" : "mca_incomplete");
    }

    /** Returns the building center when known, or {@link BlockPos#ZERO} only for legacy callers. */
    public BlockPos center() {
        return centerOpt.orElse(BlockPos.ZERO);
    }

    public boolean hasCenter() {
        return centerOpt.isPresent();
    }

    /** Effective completeness (verified legacy synthetic buildings count as complete). */
    public Optional<Boolean> complete() {
        return switch (completeness) {
            case COMPLETE, VERIFIED_LEGACY_SYNTHETIC -> Optional.of(true);
            case INCOMPLETE -> Optional.of(false);
            case UNKNOWN -> Optional.empty();
        };
    }

    /**
     * True when complete, verified complete on legacy synthetic storage, or completeness could not be read.
     */
    public boolean completeOrUnknown() {
        return completeness != Completeness.INCOMPLETE;
    }

    /** True only when proven complete (raw complete or live-verified synthetic completeness). */
    public boolean isCompleteOrVerified() {
        return completeness == Completeness.COMPLETE || completeness == Completeness.VERIFIED_LEGACY_SYNTHETIC;
    }

    /** Canonical alias-aware selector match respecting explicit tier qualifiers when provided. */
    public boolean matches(String wanted) {
        return TownsteadBuildings.matchesSelector(type, family, level, wanted);
    }
}
