package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.Palette;
import net.minecraft.network.chat.Component;

/**
 * Subtle toast shown for major emergent narrative updates or completed branching decisions.
 */
public class NarrativeToast extends McaToast {

    public NarrativeToast(Component heading, Component title) {
        super(heading, Palette.TOAST_SITUATION, title, GuiTextures.ICON_SCROLL);
    }
}
