package dev.otectus.mcaquests.narrative.profession;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Data-driven profession category metadata loaded from
 * {@code data/<ns>/mcaquests/profession_categories/*.json}. Supports both combat and noncombat
 * lifestyles equally, mapping villager professions, lifestyle tags, and mod skills/items together.
 */
public record ProfessionCategory(
        ResourceLocation id,
        String categoryKey,
        boolean combat,
        List<String> villagerProfessionIds,
        List<String> itemTagHints,
        List<String> skillIds,
        int baseWeight) {

    public static final Codec<ProfessionCategory> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("id").forGetter(ProfessionCategory::id),
            Codec.STRING.fieldOf("category_key").forGetter(ProfessionCategory::categoryKey),
            StrictCodecs.strictOptional(Codec.BOOL, "combat", false).forGetter(ProfessionCategory::combat),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "villager_professions", List.of())
                    .forGetter(ProfessionCategory::villagerProfessionIds),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "item_tags", List.of())
                    .forGetter(ProfessionCategory::itemTagHints),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "skill_ids", List.of())
                    .forGetter(ProfessionCategory::skillIds),
            StrictCodecs.strictOptional(Codec.INT, "base_weight", 10).forGetter(ProfessionCategory::baseWeight)
    ).apply(instance, ProfessionCategory::new));
}
