package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.quest.reputation.AudienceStandingService;
import dev.otectus.mcaquests.quest.reputation.QuestReputation;
import dev.otectus.mcaquests.quest.reputation.StandingAudience;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Standing reward adjusting one of the six Runecraft §08 audiences independently.
 */
public record AudienceStandingReward(
        StandingAudience audience,
        int delta,
        Optional<String> scope) implements QuestReward {

    public static final MapCodec<AudienceStandingReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StandingAudience.CODEC.fieldOf("audience").forGetter(AudienceStandingReward::audience),
            Codec.INT.fieldOf("delta").forGetter(AudienceStandingReward::delta),
            StrictCodecs.strictOptional(Codec.STRING, "scope").forGetter(AudienceStandingReward::scope)
    ).apply(instance, AudienceStandingReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.AUDIENCE_STANDING;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.audience_standing",
                delta >= 0 ? "+" + delta : String.valueOf(delta), audience.serializedName());
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        grant(player, villager, null);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        if (player == null || delta == 0) {
            return;
        }
        RewardEconomyGuard.runGuarded(player, context, "audience_standing:" + audience.serializedName(), false, () -> {
            QuestReputation.Community comm = null;
            if (villager != null && player.level() instanceof ServerLevel sl) {
                OptionalInt vid = McaCompat.getHomeVillageId(villager);
                if (vid.isPresent()) {
                    comm = QuestReputation.inLevel(sl, vid.getAsInt());
                }
            }
            AudienceStandingService.addScore(player.getServer(), player, audience, comm, scope.orElse(null), delta);
        });
    }
}
