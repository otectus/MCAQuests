package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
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
 * Investigative non-combat objective: question distinct witnesses or inspect a site for clues.
 */
public record InvestigateClueObjective(
        String clueTag,
        int count,
        Optional<VillagerTarget> witness,
        Optional<LocationAnchor> location) implements QuestObjective {

    public static final MapCodec<InvestigateClueObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "clue_tag", "incident").forGetter(InvestigateClueObjective::clueTag),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(InvestigateClueObjective::count),
            StrictCodecs.strictOptional(VillagerTarget.CODEC, "witness").forGetter(InvestigateClueObjective::witness),
            StrictCodecs.strictOptional(LocationAnchor.CODEC, "location").forGetter(InvestigateClueObjective::location)
    ).apply(instance, InvestigateClueObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.INVESTIGATE_CLUE;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.investigate_clue", count, clueTag);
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

    public boolean matchesVillager(Entity villager, ServerPlayer player, ActiveQuest active, ServerLevel level) {
        if (witness.isEmpty()) {
            return McaCompat.isMcaVillager(villager);
        }
        return witness.get().resolve(player, active, level).map(target -> target.equals(villager)).orElse(false);
    }

    @Override
    public Optional<GuidanceTarget> guidance(ServerPlayer player, ActiveQuest active,
                                             ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        if (location.isPresent()) {
            Optional<GuidanceTarget> anchorTarget = ObjectiveSupport.anchorGuidance(
                    location.get(), player, active, level, 12);
            if (anchorTarget.isPresent()) {
                return anchorTarget;
            }
        }
        if (witness.isPresent()) {
            var resolved = witness.get().resolve(player, active, level, progress.targetUuid());
            if (resolved.isPresent()) {
                return Optional.of(GuidanceTarget.ofEntity(resolved.get(), GuidanceKind.VILLAGER,
                        McaCompat.getVillagerDisplayName(resolved.get())));
            }
            return ObjectiveSupport.lastKnownWhereabouts(player, active, progress, level);
        }
        return Optional.of(GuidanceTarget.instruction(level.dimension(),
                Component.translatable("mcaquests.guide.investigate_clue.instruction", clueTag)));
    }

    @Override
    public void validate(ResourceLocation questId, int index, java.util.List<String> errors) {
        if (clueTag.isBlank()) {
            errors.add("Quest '" + questId + "': objective[" + index + "] investigate_clue requires non-blank clue_tag");
        }
    }
}
