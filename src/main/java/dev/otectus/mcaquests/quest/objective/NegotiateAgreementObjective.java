package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

/**
 * Diplomatic or commercial negotiation objective with an MCA villager, optionally requiring hearts
 * or a companion skill threshold for skilled persuasion.
 */
public record NegotiateAgreementObjective(
        String topicTag,
        int count,
        VillagerTarget counterparty,
        int minHearts,
        String skillId,
        int minSkillLevel) implements QuestObjective {

    public static final MapCodec<NegotiateAgreementObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "topic_tag", "agreement").forGetter(NegotiateAgreementObjective::topicTag),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(NegotiateAgreementObjective::count),
            VillagerTarget.CODEC.fieldOf("counterparty").forGetter(NegotiateAgreementObjective::counterparty),
            StrictCodecs.strictOptional(Codec.INT, "min_hearts", 0).forGetter(NegotiateAgreementObjective::minHearts),
            StrictCodecs.strictOptional(Codec.STRING, "skill", "").forGetter(NegotiateAgreementObjective::skillId),
            StrictCodecs.strictOptional(Codec.INT, "min_skill_level", 0).forGetter(NegotiateAgreementObjective::minSkillLevel)
    ).apply(instance, NegotiateAgreementObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.NEGOTIATE_AGREEMENT;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.negotiate_agreement", topicTag, counterparty.describe());
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(count, progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    public boolean canNegotiate(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                ServerLevel level, Entity villager) {
        boolean entityMatches = counterparty.resolve(player, active, level, progress.targetUuid())
                .map(t -> t.equals(villager))
                .orElse(false);
        if (!entityMatches) {
            return false;
        }
        int hearts = McaCompat.getHearts(player, villager);
        if (hearts >= minHearts) {
            return true;
        }
        if (!skillId.isBlank() && minSkillLevel > 0) {
            for (ProfessionSkillProvider p : IntegrationContracts.skillProviders()) {
                if (p.getSkillLevel(player, skillId).orElse(0) >= minSkillLevel) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public Optional<GuidanceTarget> guidance(ServerPlayer player, ActiveQuest active,
                                             ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        var resolved = counterparty.resolve(player, active, level, progress.targetUuid());
        if (resolved.isPresent()) {
            return Optional.of(GuidanceTarget.ofEntity(resolved.get(), GuidanceKind.VILLAGER,
                    McaCompat.getVillagerDisplayName(resolved.get())));
        }
        return ObjectiveSupport.lastKnownWhereabouts(player, active, progress, level);
    }

    @Override
    public void validate(ResourceLocation questId, int index, java.util.List<String> errors) {
        if (topicTag.isBlank()) {
            errors.add("Quest '" + questId + "': objective[" + index + "] negotiate_agreement requires non-blank topic_tag");
        }
    }
}
