package dev.otectus.mcaquests.client.gui.cinematic;

import dev.otectus.mcaquests.client.GuiTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.Consumer;

/**
 * Medieval parchment confirmation modal used for destructive actions (such as abandoning an active
 * quest from the Adventurer's Journal) in CINEMATIC mode instead of vanilla's plain {@code ConfirmScreen}.
 */
public final class CinematicConfirmScreen extends Screen {

    private final Consumer<Boolean> callback;
    private final Component body;
    private final Component confirmLabel;
    private final Component cancelLabel;
    private CinematicGeometry.ModalLayout layout;

    public CinematicConfirmScreen(Consumer<Boolean> callback, Component title, Component body,
                                  Component confirmLabel, Component cancelLabel) {
        super(title);
        this.callback = callback;
        this.body = body;
        this.confirmLabel = confirmLabel;
        this.cancelLabel = cancelLabel;
    }

    @Override
    protected void init() {
        int footerW = CinematicGeometry.estimateModalFooterWidth(this.width, this.height, GuiTheme.scaleFactor());
        int confirmNeed = Math.max(84, CinematicButton.requiredWidth(this.font, confirmLabel, 22, true));
        int cancelNeed = Math.max(84, CinematicButton.requiredWidth(this.font, cancelLabel, 22, false));
        int balanced = Math.max(confirmNeed, cancelNeed);
        int[] widths = (balanced * 2 + 8 <= footerW)
                ? new int[]{balanced, balanced}
                : new int[]{Math.min(footerW, confirmNeed), Math.min(footerW, cancelNeed)};
        CinematicGeometry.FlowLayout previewFlow = CinematicGeometry.layoutCenteredFlowRows(
                0, 0, footerW, 22, 8, 4, widths);
        int footerH = Math.max(CinematicGeometry.FOOTER_HEIGHT, previewFlow.totalHeight() + 6);

        int bodyH = Math.max(36, this.font.split(this.body, 220).size() * 10 + 18);
        this.layout = CinematicGeometry.computeModal(
                this.width, this.height, GuiTheme.scaleFactor(), GuiTheme.showKeyHints(),
                this.font.width(this.title), 0, bodyH, footerH);

        CinematicGeometry.FlowLayout flow = CinematicGeometry.layoutCenteredFlowRows(
                layout.footerBar().x(), layout.footerBar().y(), layout.footerBar().width(), 22, 8, 4, widths);
        CinematicGeometry.Rect cr = flow.items()[0];
        CinematicGeometry.Rect xr = flow.items()[1];

        addRenderableWidget(CinematicButton.create(confirmLabel, b -> callback.accept(true))
                .variant(CinematicButton.Variant.DANGER_ARMED)
                .icon(CinematicTextures.Icon.CROSS)
                .bounds(cr.x(), cr.y(), cr.width(), cr.height())
                .build());
        addRenderableWidget(CinematicButton.create(cancelLabel, b -> callback.accept(false))
                .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                .bounds(xr.x(), xr.y(), xr.width(), xr.height())
                .build());
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            callback.accept(false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        CinematicPrimitives.drawBackdrop(graphics, this.width, this.height, GuiTheme.backdropOpacity(), 1.0F);
        CinematicPrimitives.drawWindowFrame(graphics, this.font, layout.window(), layout.titlePlaque(),
                this.title, CinematicTextures.Icon.WARNING, 1.0F);
        CinematicGeometry.Rect bodyRect = layout.bodyArea();
        int sheetW = layout.window().width() - layout.pad() * 2;
        CinematicPrimitives.drawParchmentSheet(graphics, bodyRect.x(), bodyRect.y(), sheetW, bodyRect.height(), 1.0F);

        int textW = Math.max(40, sheetW - 20);
        int textY = bodyRect.y() + 10;
        for (var line : this.font.split(this.body, textW)) {
            graphics.drawString(this.font, line, bodyRect.x() + 10, textY, CinematicPalette.PARCHMENT_INK, false);
            textY += 10;
        }
        if (layout.hintBar() != null) {
            CinematicPrimitives.drawKeyHintBar(graphics, this.font, layout.hintBar(), List.of(
                    new CinematicPrimitives.KeyHint("Esc", cancelLabel)
            ), 1.0F);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        callback.accept(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
