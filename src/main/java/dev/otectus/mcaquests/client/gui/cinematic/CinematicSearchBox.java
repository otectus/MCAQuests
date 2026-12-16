package dev.otectus.mcaquests.client.gui.cinematic;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Borderless {@link EditBox} framed inside a dark bronze-charcoal search slot with search icon.
 */
public final class CinematicSearchBox {

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final EditBox editBox;

    public CinematicSearchBox(Font font, int x, int y, int width, int height,
                              Component hint, String initialValue, Consumer<String> onChanged) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.editBox = new EditBox(font, x + 16, y + (height - 8) / 2, Math.max(20, width - 22), height - 4, hint);
        this.editBox.setBordered(false);
        this.editBox.setMaxLength(64);
        this.editBox.setTextColor(CinematicPalette.TEXT_PRIMARY);
        this.editBox.setHint(hint.copy().withStyle(style -> style.withColor(CinematicPalette.TEXT_MUTED & 0xFFFFFF)));
        if (initialValue != null && !initialValue.isEmpty()) {
            this.editBox.setValue(initialValue);
        }
        this.editBox.setResponder(onChanged);
    }

    public EditBox widget() {
        return editBox;
    }

    public String value() {
        return editBox.getValue();
    }

    public void renderChrome(GuiGraphics graphics, float alpha) {
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.HEADER_BOX, x, y, width, height, alpha);
        if (editBox.isFocused()) {
            graphics.renderOutline(x, y, width, height,
                    CinematicPalette.withAlpha(CinematicPalette.CYAN_ACCENT, alpha));
        }
        CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.SEARCH,
                x + 3, y + (height - 10) / 2, 10, alpha);
    }
}
