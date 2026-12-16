package dev.otectus.mcaquests.narrative.economy;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * Breadcrumb persisted at a departed stop when an overdue cart or travelling NPC moves on
 * ("The Misleading Clue", Runecraft §07). Speaking to a local or inspecting a Notice Board yields an
 * attributed correction and updates Wayfinder instead of pointing to an empty spot.
 */
public record LocationBreadcrumbRecord(
        String breadcrumbKey,
        String stopSettlementId,
        String targetId,
        String targetDisplayName,
        String nextSettlementId,
        ResourceLocation dimension,
        @Nullable BlockPos nextPos,
        long observedBusinessDay,
        String attributedSpeaker) {

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("key", breadcrumbKey);
        tag.putString("stop", stopSettlementId);
        tag.putString("target_id", targetId);
        tag.putString("target_name", targetDisplayName);
        tag.putString("next_settlement", nextSettlementId);
        tag.putString("dimension", dimension.toString());
        if (nextPos != null) {
            tag.putInt("nx", nextPos.getX());
            tag.putInt("ny", nextPos.getY());
            tag.putInt("nz", nextPos.getZ());
        }
        tag.putLong("day", observedBusinessDay);
        tag.putString("speaker", attributedSpeaker);
        return tag;
    }

    @Nullable
    public static LocationBreadcrumbRecord load(CompoundTag tag) {
        if (tag == null || !tag.contains("key", Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        BlockPos pos = tag.contains("nx", Tag.TAG_INT)
                ? new BlockPos(tag.getInt("nx"), tag.getInt("ny"), tag.getInt("nz"))
                : null;
        return new LocationBreadcrumbRecord(
                tag.getString("key"),
                tag.getString("stop"),
                tag.getString("target_id"),
                tag.getString("target_name"),
                tag.getString("next_settlement"),
                dim == null ? ResourceLocation.withDefaultNamespace("overworld") : dim,
                pos,
                tag.getLong("day"),
                tag.getString("speaker"));
    }
}
