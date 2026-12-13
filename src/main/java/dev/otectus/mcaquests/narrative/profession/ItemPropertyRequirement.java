package dev.otectus.mcaquests.narrative.profession;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Generic property and quality predicate evaluated against commissioned items.
 * Enforces specialized quality/maker attributes only when the supporting crafting system is present,
 * degrading gracefully to condition/enchantment validation otherwise.
 */
public record ItemPropertyRequirement(
        int minQuality,
        double minCondition,
        boolean requireMakerMatch,
        boolean requireEnchanted,
        List<String> requiredProperties) {

    public static final ItemPropertyRequirement NONE = new ItemPropertyRequirement(
            0, 0.0, false, false, List.of());

    public static final Codec<ItemPropertyRequirement> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.INT, "min_quality", 0).forGetter(ItemPropertyRequirement::minQuality),
            StrictCodecs.strictOptional(Codec.DOUBLE, "min_condition", 0.0).forGetter(ItemPropertyRequirement::minCondition),
            StrictCodecs.strictOptional(Codec.BOOL, "require_maker_match", false)
                    .forGetter(ItemPropertyRequirement::requireMakerMatch),
            StrictCodecs.strictOptional(Codec.BOOL, "require_enchanted", false)
                    .forGetter(ItemPropertyRequirement::requireEnchanted),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "required_properties", List.of())
                    .forGetter(ItemPropertyRequirement::requiredProperties)
    ).apply(instance, ItemPropertyRequirement::new));

    public boolean matches(ItemStack stack, @Nullable UUID playerUuid, @Nullable String playerName) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        QualitySnapshot snap = ItemQualityRegistry.inspect(stack);
        if (snap.conditionRatio() + 1e-6 < minCondition) {
            return false;
        }
        if (requireEnchanted && !stack.isEnchanted()) {
            return false;
        }
        if (minQuality > 0 && (snap.specializedDataPresent() || ItemQualityRegistry.isAnySpecializationModLoaded())) {
            if (snap.qualityScore() < minQuality) {
                return false;
            }
        }
        if (requireMakerMatch && snap.specializedDataPresent()) {
            boolean matchesUuid = playerUuid != null && playerUuid.equals(snap.makerUuid());
            boolean matchesName = playerName != null && snap.makerName() != null
                    && playerName.equalsIgnoreCase(snap.makerName());
            if (!matchesUuid && !matchesName) {
                return false;
            }
        }
        if (!requiredProperties.isEmpty() && snap.specializedDataPresent()) {
            for (String req : requiredProperties) {
                if (!snap.properties().contains(req)) {
                    return false;
                }
            }
        }
        return true;
    }
}
