package dev.otectus.mcaquests.support;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/** Builds task guides for tests without a running server. */
public final class Guides {

    private Guides() {
    }

    /** A fixed place in the Overworld. */
    public static GuidanceTarget place(String label, int x, int z) {
        return new GuidanceTarget(GuidanceKind.STRUCTURE, OptionalInt.empty(), new BlockPos(x, 64, z),
                Level.OVERWORLD, Component.literal(label), 24, true, false, 0.0F);
    }

    /** A quest task with a place to go. */
    public static TaskGuide task(String path, GuidanceTarget target) {
        return task(path, Optional.of(target), ExecutionStatus.ACTIONABLE);
    }

    /** A quest task with no place: "craft a compass", or a search still running. */
    public static TaskGuide placeless(String path) {
        return task(path, Optional.empty(), ExecutionStatus.ACTIONABLE);
    }

    public static TaskGuide task(String path, Optional<GuidanceTarget> target, ExecutionStatus execution) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mcaquests", path);
        UUID giver = UUID.nameUUIDFromBytes(path.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return TaskGuide.state(TaskGuide.Kind.QUEST, id + "@" + giver, id, giver, Component.literal(path),
                GuideVerb.DO, execution, target.isPresent() ? LocationState.FIXED : LocationState.NONE,
                Component.literal("Do " + path), Optional.empty(), target, false);
    }
}
