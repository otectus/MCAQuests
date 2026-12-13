package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Checks whether a live {@link Circumstance} matches type/category/severity criteria.
 */
public record CircumstanceActiveCondition(
        Optional<ResourceLocation> circumstanceType,
        String category,
        int minSeverity,
        boolean sameSettlement) implements QuestCondition {

    public static final MapCodec<CircumstanceActiveCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "circumstance_type")
                    .forGetter(CircumstanceActiveCondition::circumstanceType),
            StrictCodecs.strictOptional(Codec.STRING, "category", "").forGetter(CircumstanceActiveCondition::category),
            StrictCodecs.strictOptional(Codec.INT, "min_severity", 0)
                    .forGetter(CircumstanceActiveCondition::minSeverity),
            StrictCodecs.strictOptional(Codec.BOOL, "same_settlement", true)
                    .forGetter(CircumstanceActiveCondition::sameSettlement)
    ).apply(instance, CircumstanceActiveCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.CIRCUMSTANCE_ACTIVE;
    }

    @Override
    public boolean test(QuestContext context) {
        MinecraftServer server = context.player().getServer();
        if (server == null) {
            return false;
        }
        OptionalInt giverVillage = sameSettlement ? McaCompat.getHomeVillageId(context.villager()) : OptionalInt.empty();
        for (Circumstance c : CircumstanceSavedData.get(server).allLive()) {
            if (circumstanceType.isPresent() && !c.typeId().equals(circumstanceType.get())) {
                continue;
            }
            if (!category.isBlank() && !c.category().serializedName().equals(category)) {
                continue;
            }
            if (c.severity() < minSeverity) {
                continue;
            }
            if (sameSettlement && giverVillage.isPresent()) {
                if (c.settlementId().isEmpty() || c.settlementId().getAsInt() != giverVillage.getAsInt()) {
                    continue;
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.circumstance_active");
    }
}
