package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Pushes progress or resolution onto a live settlement circumstance upon quest completion.
 */
public record NarrativeConsequenceReward(
        Optional<ResourceLocation> circumstanceType,
        int progressDelta,
        int severityDelta,
        String outcomeTag) implements QuestReward {

    public static final MapCodec<NarrativeConsequenceReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "circumstance_type")
                    .forGetter(NarrativeConsequenceReward::circumstanceType),
            StrictCodecs.strictOptional(Codec.INT, "progress_delta", 35)
                    .forGetter(NarrativeConsequenceReward::progressDelta),
            StrictCodecs.strictOptional(Codec.INT, "severity_delta", -25)
                    .forGetter(NarrativeConsequenceReward::severityDelta),
            StrictCodecs.strictOptional(Codec.STRING, "outcome_tag", "player_intervention")
                    .forGetter(NarrativeConsequenceReward::outcomeTag)
    ).apply(instance, NarrativeConsequenceReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.NARRATIVE_CONSEQUENCE;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.narrative_consequence");
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        grant(player, villager, new RewardContext(
                player.getUUID(), Component.empty(), player.level().dimension().location(),
                java.util.OptionalInt.empty(), net.minecraft.resources.ResourceLocation.tryParse("mcaquests:direct")));
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        RewardEconomyGuard.runGuarded(player, context, "consequence:" + outcomeTag, true, () -> {
            CircumstanceSavedData data = CircumstanceSavedData.get(server);
            long now = server.overworld().getGameTime();
            for (Circumstance c : data.allLive()) {
                if (circumstanceType.isPresent() && !c.typeId().equals(circumstanceType.get())) {
                    continue;
                }
                if (context.villageId().isPresent()
                        && c.settlementId().isPresent()
                        && c.settlementId().getAsInt() != context.villageId().getAsInt()) {
                    continue;
                }
                c.applyDelta(progressDelta, severityDelta, -5, now);
                if (c.progress() >= 100 || c.severity() <= 10) {
                    CircumstanceManager.resolve(server, c.id(), outcomeTag, player.getUUID());
                } else {
                    data.markUpdated(c);
                }
                break;
            }
        });
    }
}
