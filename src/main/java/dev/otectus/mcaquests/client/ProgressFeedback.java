package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * The short "that counted" lines under the tracker (1.9.0).
 *
 * <p>The server sends one line per objective whose earned count went up. They are shown for a few
 * seconds and then go; a newer line about the same quest replaces the older one, so a run of
 * placements reads as one number climbing rather than as a column of messages. The sound, when
 * enabled, plays once per packet, never once per item.
 */
public final class ProgressFeedback {

    private record Line(Component text, String subject, long until) {
    }

    private static final int MAX_LINES = 3;
    private static volatile List<Line> lines = List.of();

    private ProgressFeedback() {
    }

    public static void show(List<Component> incoming) {
        if (incoming.isEmpty() || !McaQuestsConfig.CLIENT.showProgressFeedback.get()) {
            return;
        }
        long until = System.currentTimeMillis() + McaQuestsConfig.CLIENT.progressFeedbackSeconds.get() * 1000L;
        List<Line> next = new ArrayList<>(lines);
        for (Component text : incoming) {
            // The quest's title is the first argument of every acknowledgement; it identifies the line.
            String subject = subjectOf(text);
            next.removeIf(line -> line.subject().equals(subject));
            next.add(new Line(text, subject, until));
        }
        while (next.size() > MAX_LINES) {
            next.remove(0);
        }
        lines = List.copyOf(next);
        if (McaQuestsConfig.CLIENT.playQuestSounds.get()
                && !McaQuestsConfig.CLIENT.quietMode.get()
                && McaQuestsConfig.CLIENT.progressFeedbackSound.get()) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4F, 0.35F));
        }
        if (McaQuestsConfig.CLIENT.narrateGuidance.get()) {
            Minecraft.getInstance().getNarrator().sayNow(incoming.get(incoming.size() - 1));
        }
    }

    private static String subjectOf(Component text) {
        if (text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translatable
                && translatable.getArgs().length > 0) {
            Object first = translatable.getArgs()[0];
            return first instanceof Component component ? component.getString() : String.valueOf(first);
        }
        return text.getString();
    }

    /** The lines still worth showing, oldest first. */
    public static List<Component> current() {
        List<Line> held = lines;
        if (held.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        List<Component> live = new ArrayList<>(held.size());
        boolean expired = false;
        for (Line line : held) {
            if (line.until() > now) {
                live.add(line.text());
            } else {
                expired = true;
            }
        }
        if (expired && live.isEmpty()) {
            lines = List.of();
        }
        return live;
    }

    public static void clear() {
        lines = List.of();
    }
}
