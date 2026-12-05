package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.QuestText;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * {@code mcaquests:external_reward} (1.9.1): a reward line another mod pays from its own funds, for an external contract
 * ({@code api/ExternalContractApi}). MCA: Quests grants nothing for it; it shows the line and its payment state, which the
 * paying mod reports ({@code reserved}, {@code payable}, {@code paid}, {@code waiting}, {@code failed}). Only external
 * contracts carry it.
 */
public record ExternalReward(QuestText label, long amount, QuestText unit, String state) implements QuestReward {

    // Registered via RewardTypes.register on 1.21.1 as a MapCodec directly.
    public static final MapCodec<ExternalReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            QuestText.CODEC.fieldOf("label").forGetter(ExternalReward::label),
            StrictCodecs.strictOptional(Codec.LONG, "amount", 0L).forGetter(ExternalReward::amount),
            StrictCodecs.strictOptional(QuestText.CODEC, "unit", QuestText.literal("")).forGetter(ExternalReward::unit),
            StrictCodecs.strictOptional(Codec.STRING, "state", "reserved").forGetter(ExternalReward::state)
    ).apply(instance, ExternalReward::new));

    public static final java.util.Set<String> STATES = java.util.Set.of("reserved", "payable", "paid", "waiting", "failed");

    public ExternalReward {
        state = state == null || !STATES.contains(state) ? "reserved" : state;
        amount = Math.max(0L, amount);
    }

    public ExternalReward withState(String next) {
        return new ExternalReward(label, amount, unit, next);
    }

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.EXTERNAL;
    }

    @Override
    public Component describe() {
        Component text = amount > 0
                ? Component.translatableWithFallback("mcaquests.reward.external", "%s: %s %s", label.resolve(), Long.toString(amount), unit.resolve())
                : label.resolve();
        return Component.translatableWithFallback("mcaquests.reward.external.state", "%s (%s)", text,
                Component.translatableWithFallback("mcaquests.reward.external.state." + state, state));
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        // Paid by the contract's owner from its own treasury, never by MCA: Quests.
    }
}
