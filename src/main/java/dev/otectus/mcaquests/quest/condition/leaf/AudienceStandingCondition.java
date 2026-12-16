package dev.otectus.mcaquests.quest.condition.leaf;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.reputation.AudienceStandingService;
import dev.otectus.mcaquests.quest.reputation.QuestReputation;
import dev.otectus.mcaquests.quest.reputation.StandingAudience;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Standing condition inspecting any of the six Runecraft §08 audiences independently.
 */
public record AudienceStandingCondition(
        StandingAudience audience,
        Optional<String> scope,
        Optional<Integer> minScore,
        Optional<Integer> maxScore) implements QuestCondition {

    public static final MapCodec<AudienceStandingCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StandingAudience.CODEC.fieldOf("audience").forGetter(AudienceStandingCondition::audience),
            StrictCodecs.strictOptional(Codec.STRING, "scope").forGetter(AudienceStandingCondition::scope),
            StrictCodecs.strictOptional(Codec.INT, "min").forGetter(AudienceStandingCondition::minScore),
            StrictCodecs.strictOptional(Codec.INT, "max").forGetter(AudienceStandingCondition::maxScore)
    ).apply(instance, AudienceStandingCondition::new));

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.AUDIENCE_STANDING;
    }

    @Override
    public boolean test(QuestContext context) {
        if (context.player() == null) {
            return false;
        }
        QuestReputation.Community comm = null;
        if (context.villager() != null && context.player().level() instanceof ServerLevel sl) {
            OptionalInt vid = McaCompat.getHomeVillageId(context.villager());
            if (vid.isPresent()) {
                comm = QuestReputation.inLevel(sl, vid.getAsInt());
            }
        }
        int score = AudienceStandingService.getScore(
                context.player().getServer(), context.player(), audience, comm, scope.orElse(null));
        if (minScore.isPresent() && score < minScore.get()) {
            return false;
        }
        return maxScore.isEmpty() || score <= maxScore.get();
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.condition.audience_standing",
                audience.serializedName(), minScore.orElse(0));
    }
}
