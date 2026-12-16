package dev.otectus.mcaquests.sound;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Restrained three-event audio vocabulary (Runecraft §15 / §6.3):
 * {@code hand_in_settled}, {@code notice_amended}, and {@code significant_gathering}.
 */
public final class ModSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, McaQuests.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> HAND_IN_SETTLED = register("hand_in_settled");
    public static final DeferredHolder<SoundEvent, SoundEvent> NOTICE_AMENDED = register("notice_amended");
    public static final DeferredHolder<SoundEvent, SoundEvent> SIGNIFICANT_GATHERING = register("significant_gathering");

    private ModSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> register(String path) {
        return SOUND_EVENTS.register(path,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, path)));
    }

    public static void register(IEventBus modBus) {
        SOUND_EVENTS.register(modBus);
    }
}
