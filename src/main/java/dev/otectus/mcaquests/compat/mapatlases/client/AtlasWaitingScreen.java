package dev.otectus.mcaquests.compat.mapatlases.client;

import dev.otectus.mcaquests.client.GuiTheme;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.map.MapContextScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

final class AtlasWaitingScreen extends Screen implements MapContextScreen {
    private final Screen parent;
    private final AtlasRuntime runtime;
    @Nullable
    private CinematicGeometry.ModalLayout modalLayout;

    AtlasWaitingScreen(Screen parent, AtlasRuntime runtime) {
        super(Component.translatable("mcaquests.atlas.reason.synchronizing"));
        this.parent = parent;
        this.runtime = runtime;
    }

    @Override
    public Screen mapParent() {
        return parent;
    }

    @Override
    protected void init() {
        if (GuiTheme.isCinematic()) {
            modalLayout = CinematicGeometry.computeModal(width, height, GuiTheme.scaleFactor(),
                    GuiTheme.showKeyHints(), font.width(title), 4, 72);
            addRenderableWidget(CinematicButton.create(Component.translatable("gui.cancel"), b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(modalLayout.window().centerX() - 60, modalLayout.footerBar().y() + 1, 120, 20)
                    .build());
        } else {
            modalLayout = null;
            addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                    .bounds(width / 2 - 75, height / 2 + 12, 150, 20).build());
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int x, int y, float partial) {
        if (modalLayout != null) {
            CinematicPrimitives.drawBackdrop(graphics, width, height, GuiTheme.backdropOpacity(), 1.0F);
            CinematicPrimitives.drawWindowFrame(graphics, font, modalLayout.window(), modalLayout.titlePlaque(),
                    title, CinematicTextures.Icon.MAP_PIN, 1.0F);
            CinematicPrimitives.drawParchmentSheet(graphics,
                    modalLayout.bodyArea().x() - 4, modalLayout.bodyArea().y() - 3,
                    modalLayout.bodyArea().width() + 8 + modalLayout.scrollbarWidth(),
                    modalLayout.bodyArea().height() + 6, 1.0F);
            int tw = font.width(title);
            graphics.drawString(font, title, modalLayout.window().centerX() - tw / 2,
                    modalLayout.bodyArea().centerY() - 4, CinematicPalette.PARCHMENT_INK, false);
                return;
        }
        graphics.fill(0, 0, width, height, 0xE0101018);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 12, -1);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partial) {
        super.render(graphics, x, y, partial);
    }

    @Override
    public void onClose() {
        runtime.cancel();
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
