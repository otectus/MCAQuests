package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Grants religious/divine favor when a supporting provider (e.g. Runic Gods) handles {@code godId};
 * records piety flag and grants minor XP when running standalone.
 */
public record DivineFavorReward(String godId, int favorDelta) implements QuestReward {

    public static final MapCodec<DivineFavorReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("god_id").forGetter(DivineFavorReward::godId),
            StrictCodecs.strictOptional(Codec.INT, "delta", 10).forGetter(DivineFavorReward::favorDelta)
    ).apply(instance, DivineFavorReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.DIVINE_FAVOR;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.divine_favor", favorDelta, godId);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        boolean handled = false;
        for (ProfessionSkillProvider provider : IntegrationContracts.skillProviders()) {
            if (provider.grantSkillXpOrLevels(player, "divine_favor:" + godId, favorDelta)) {
                handled = true;
            }
        }
        if (!handled) {
            dev.otectus.mcaquests.state.QuestCapabilities.get(player)
                    .ifPresent(d -> d.addKnowledgeFlag("blessing:" + godId));
            if (favorDelta > 0) {
                player.giveExperiencePoints(favorDelta);
            }
        }
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        boolean external = !IntegrationContracts.skillProviders().isEmpty();
        RewardEconomyGuard.runGuarded(player, context, "divine:" + godId, external, () -> grant(player, villager));
    }
}
