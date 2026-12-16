package dev.otectus.mcaquests.api.integration;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Durable settlement identity bridging MCA villages, MCA: Kingdoms settlements, and Townstead districts
 * across renames, hamlet merges, and minor center shifts (Runecraft §04 / §16).
 */
public record SettlementIdentityRef(
        String canonicalId,
        Set<String> aliases,
        ResourceLocation dimension,
        OptionalInt localVillageId,
        @Nullable BlockPos anchorPos,
        int extentRadius) {

    public SettlementIdentityRef {
        canonicalId = canonicalId == null ? "" : canonicalId;
        aliases = aliases == null ? Set.of() : Set.copyOf(aliases);
        dimension = dimension == null ? ResourceLocation.withDefaultNamespace("overworld") : dimension;
        localVillageId = localVillageId == null ? OptionalInt.empty() : localVillageId;
        extentRadius = Math.max(0, extentRadius);
    }

    public static SettlementIdentityRef forVillage(ResourceLocation dimension, int villageId,
                                                   @Nullable BlockPos anchorPos, int radius) {
        String id = dimension + "|" + villageId;
        return new SettlementIdentityRef(id, Set.of(id), dimension, OptionalInt.of(villageId), anchorPos, radius);
    }

    public boolean matchesKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        return canonicalId.equals(key) || aliases.contains(key);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("canonical", canonicalId);
        tag.putString("dimension", dimension.toString());
        localVillageId.ifPresent(v -> tag.putInt("village_id", v));
        if (anchorPos != null) {
            tag.putInt("x", anchorPos.getX());
            tag.putInt("y", anchorPos.getY());
            tag.putInt("z", anchorPos.getZ());
        }
        tag.putInt("radius", extentRadius);
        ListTag list = new ListTag();
        aliases.forEach(a -> list.add(StringTag.valueOf(a)));
        tag.put("aliases", list);
        return tag;
    }

    @Nullable
    public static SettlementIdentityRef load(CompoundTag tag) {
        if (tag == null || !tag.contains("canonical", Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dim == null) {
            dim = ResourceLocation.withDefaultNamespace("overworld");
        }
        OptionalInt vid = tag.contains("village_id", Tag.TAG_INT)
                ? OptionalInt.of(tag.getInt("village_id"))
                : OptionalInt.empty();
        BlockPos pos = tag.contains("x", Tag.TAG_INT)
                ? new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"))
                : null;
        Set<String> aliases = new LinkedHashSet<>();
        ListTag list = tag.getList("aliases", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            aliases.add(list.getString(i));
        }
        return new SettlementIdentityRef(tag.getString("canonical"), aliases, dim, vid, pos, tag.getInt("radius"));
    }
}
