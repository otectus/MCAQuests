package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.history.WorldHistorySavedData;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/**
 * Checks recorded world history for prior events/deeds matching category/tag/player/settlement.
 */
public record WorldHistoryCondition(
        String category,
        String tag,
        boolean requirePlayerParticipation,
        boolean sameSettlement) implements QuestCondition {

    public static final MapCodec<WorldHistoryCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "category", "").forGetter(WorldHistoryCondition::category),
            StrictCodecs.strictOptional(Codec.STRING, "tag", "").forGetter(WorldHistoryCondition::tag),
            StrictCodecs.strictOptional(Codec.BOOL, "for_player", false)
                    .forGetter(WorldHistoryCondition::requirePlayerParticipation),
            StrictCodecs.strictOptional(Codec.BOOL, "same_settlement", false)
                    .forGetter(WorldHistoryCondition::sameSettlement)
    ).apply(instance, WorldHistoryCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.WORLD_HISTORY;
    }

    @Override
    public boolean test(QuestContext context) {
        MinecraftServer server = context.player().getServer();
        if (server == null) {
            return false;
        }
        int village = sameSettlement ? McaCompat.getHomeVillageId(context.villager()).orElse(-1) : -1;
        if (sameSettlement && village < 0) {
            return false;
        }
        return WorldHistorySavedData.get(server).hasMatchingRecord(
                category,
                tag,
                requirePlayerParticipation ? context.player().getUUID() : null,
                village);
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.world_history");
    }
}
