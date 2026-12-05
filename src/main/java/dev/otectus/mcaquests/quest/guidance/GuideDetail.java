package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the journal's detail page shows for one task (1.9.0): its next action, every objective's
 * full guide, and the lines that belong to the task as a whole.
 *
 * <p>Sent only for a task the player has open, on the same server pass that computes the tracker's
 * summaries, so a request from a client never runs a world read of its own.
 *
 * @param objectives every objective's guide, in the accepted definition's order
 * @param recent     the last few things that counted or were refused for this task, newest first
 * @param notes      whole-task lines: a pause and how it ends, an aggregate shortfall, a held reward
 */
public record GuideDetail(TaskGuide task, List<ObjectiveGuide> objectives, List<Component> recent,
                          List<Component> notes) {

    public static final int MAX_OBJECTIVES = 32;

    public GuideDetail {
        objectives = objectives.size() > MAX_OBJECTIVES
                ? List.copyOf(objectives.subList(0, MAX_OBJECTIVES)) : List.copyOf(objectives);
        recent = recent.size() > ObjectiveGuide.MAX_LINES
                ? List.copyOf(recent.subList(0, ObjectiveGuide.MAX_LINES)) : List.copyOf(recent);
        notes = notes.size() > ObjectiveGuide.MAX_LINES
                ? List.copyOf(notes.subList(0, ObjectiveGuide.MAX_LINES)) : List.copyOf(notes);
    }

    public static void encode(RegistryFriendlyByteBuf buf, GuideDetail detail) {
        TaskGuide.encode(buf, detail.task);
        buf.writeVarInt(detail.objectives.size());
        detail.objectives.forEach(guide -> ObjectiveGuide.encode(buf, guide));
        ObjectiveGuide.writeLines(buf, detail.recent);
        ObjectiveGuide.writeLines(buf, detail.notes);
    }

    public static GuideDetail decode(RegistryFriendlyByteBuf buf) {
        TaskGuide task = TaskGuide.decode(buf);
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_OBJECTIVES) {
            throw new io.netty.handler.codec.DecoderException("guide objective count out of bounds: " + size);
        }
        List<ObjectiveGuide> objectives = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            objectives.add(ObjectiveGuide.decode(buf));
        }
        return new GuideDetail(task, objectives, ObjectiveGuide.readLines(buf), ObjectiveGuide.readLines(buf));
    }
}
