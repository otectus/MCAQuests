package dev.otectus.mcaquests.sound;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Restrained three-event audio vocabulary (Runecraft §15 / §6.3):
 * {@code hand_in_settled}, {@code notice_amended}, and {@code significant_gathering}.
 */
public final class ModSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, McaQuests.MOD_ID);

    public static final RegistryObject<SoundEvent> HAND_IN_SETTLED = register("hand_in_settled");
    public static final RegistryObject<SoundEvent> NOTICE_AMENDED = register("notice_amended");
    public static final RegistryObject<SoundEvent> SIGNIFICANT_GATHERING = register("significant_gathering");

    private ModSounds() {
    }

    private static RegistryObject<SoundEvent> register(String path) {
        return SOUND_EVENTS.register(path,
                () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(McaQuests.MOD_ID, path)));
    }

    public static void register(IEventBus modBus) {
        SOUND_EVENTS.register(modBus);
    }
}
