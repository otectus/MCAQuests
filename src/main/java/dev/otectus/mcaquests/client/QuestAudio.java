package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.sound.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;

import javax.annotation.Nullable;

/**
 * Client-side restrained three-event audio dispatcher (Runecraft §15 / §6.3) honoring
 * {@code playQuestSounds}, {@code quietMode}, individual cue volume sliders, and visual caption
 * fallback when sound is muted or suppressed.
 */
public final class QuestAudio {

    public enum Cue {
        HAND_IN_SETTLED("hand_in_settled"),
        NOTICE_AMENDED("notice_amended"),
        SIGNIFICANT_GATHERING("significant_gathering");

        private final String id;

        Cue(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public SoundEvent soundEvent() {
            return switch (this) {
                case HAND_IN_SETTLED -> ModSounds.HAND_IN_SETTLED.get();
                case NOTICE_AMENDED -> ModSounds.NOTICE_AMENDED.get();
                case SIGNIFICANT_GATHERING -> ModSounds.SIGNIFICANT_GATHERING.get();
            };
        }
    }

    private QuestAudio() {
    }

    /** Pure deterministic volume resolution for unit tests & UI cues. */
    public static float resolvePlaybackVolume(boolean playQuestSounds, boolean quietMode, double sliderVolume) {
        if (!playQuestSounds || quietMode || sliderVolume <= 0.0) {
            return 0.0F;
        }
        return (float) Math.max(0.0, Math.min(1.0, sliderVolume));
    }

    public static float currentVolume(Cue cue) {
        try {
            var c = McaQuestsConfig.CLIENT;
            double slider = switch (cue) {
                case HAND_IN_SETTLED -> c.handInSoundVolume.get();
                case NOTICE_AMENDED -> c.noticeSoundVolume.get();
                case SIGNIFICANT_GATHERING -> c.gatheringSoundVolume.get();
            };
            return resolvePlaybackVolume(c.playQuestSounds.get(), c.quietMode.get(), slider);
        } catch (IllegalStateException ignored) {
            return 0.0F;
        }
    }

    public static void play(Cue cue, @Nullable Component visualFallbackCaption) {
        float vol = currentVolume(cue);
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        if (vol > 0.0F) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(cue.soundEvent(), 1.0F, vol));
        } else if (visualFallbackCaption != null && mc.player != null) {
            mc.player.displayClientMessage(visualFallbackCaption, true);
        } else if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable("mcaquests.audio.caption." + cue.id()), true);
        }
    }
}
