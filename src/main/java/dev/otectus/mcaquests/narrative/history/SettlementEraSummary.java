package dev.otectus.mcaquests.narrative.history;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Compact rolled-up historical totals per settlement so older low-significance events can be safely
 * compacted out without losing macro reputation/category history.
 */
public final class SettlementEraSummary {

    private final ResourceLocation dimension;
    private final int settlementId;
    private int totalResolvedCircumstances;
    private int totalNotableDeeds;
    private final Map<String, Integer> categoryCounts = new LinkedHashMap<>();

    public SettlementEraSummary(ResourceLocation dimension, int settlementId) {
        this.dimension = dimension;
        this.settlementId = settlementId;
    }

    public ResourceLocation dimension() { return dimension; }
    public int settlementId() { return settlementId; }
    public int totalResolvedCircumstances() { return totalResolvedCircumstances; }
    public int totalNotableDeeds() { return totalNotableDeeds; }

    public int countForCategory(String category) {
        return categoryCounts.getOrDefault(category, 0);
    }

    public void absorb(HistoricalRecord rec) {
        totalNotableDeeds++;
        if (rec.relatedCircumstanceId() != null) {
            totalResolvedCircumstances++;
        }
        if (rec.category() != null && !rec.category().isBlank()) {
            categoryCounts.merge(rec.category(), 1, Integer::sum);
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", dimension.toString());
        tag.putInt("settlement", settlementId);
        tag.putInt("resolved_circs", totalResolvedCircumstances);
        tag.putInt("deeds", totalNotableDeeds);
        if (!categoryCounts.isEmpty()) {
            CompoundTag cats = new CompoundTag();
            categoryCounts.forEach(cats::putInt);
            tag.put("categories", cats);
        }
        return tag;
    }

    public static SettlementEraSummary load(CompoundTag tag) {
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dim == null) return null;
        SettlementEraSummary sum = new SettlementEraSummary(dim, tag.getInt("settlement"));
        sum.totalResolvedCircumstances = tag.getInt("resolved_circs");
        sum.totalNotableDeeds = tag.getInt("deeds");
        if (tag.contains("categories", CompoundTag.TAG_COMPOUND)) {
            CompoundTag cats = tag.getCompound("categories");
            for (String k : cats.getAllKeys()) {
                sum.categoryCounts.put(k, cats.getInt(k));
            }
        }
        return sum;
    }
}
