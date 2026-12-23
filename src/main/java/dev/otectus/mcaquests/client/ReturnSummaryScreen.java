package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.S2CReturnSummaryPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Calm re-entry screen showing prioritized events since the player's last session, properly
 * scissored and scrollable across all GUI scales and window sizes.
 */
public class ReturnSummaryScreen extends McaQuestsScreen {

    private final S2CReturnSummaryPacket payload;

    public ReturnSummaryScreen(S2CReturnSummaryPacket payload) {
        super(Component.translatable("mcaquests.screen.return_summary.title"));
        this.payload = payload;
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.SCROLL_CREST;
    }

    @Override
    protected int preferredModalBodyHeight() {
        int w = Math.max(80, Math.min(340, this.width / 2) - 24);
        int h = 24;
        for (Component line : payload.lines()) {
            h += CardText.height(this.font, line, w) + 16;
        }
        return h;
    }

    @Override
    protected void init() {
        super.init();
        Component closeLabel = Component.translatable("mcaquests.button.close");
        if (GuiTheme.isCinematic()) {
            int closeW = Math.max(104, CinematicButton.requiredWidth(this.font, closeLabel, 20, true));
            addRenderableWidget(CinematicButton.create(closeLabel, b -> onClose())
                    .variant(CinematicButton.Variant.PRIMARY_CYAN)
                    .icon(CinematicTextures.Icon.CHECK)
                    .bounds(centerX() - closeW / 2, footerButtonY(), closeW, 20)
                    .build());
        } else {
            int closeW = Math.max(100, this.font.width(closeLabel) + 16);
            addRenderableWidget(McaButton.create(closeLabel, b -> onClose())
                    .bounds(centerX() - closeW / 2, footerButtonY(), closeW, 20)
                    .build());
        }

        int wrapW = Math.max(80, contentWidth() - 16);
        int y = 4 + CardText.height(this.font, subtitleComponent(), Math.max(80, contentWidth() - 12)) + 6;
        for (Component line : payload.lines()) {
            y += CardText.height(this.font, line, wrapW) + 16;
        }
        view.setContentHeight(y);
    }

    private Component subtitleComponent() {
        return Component.translatable("mcaquests.screen.return_summary.subtitle",
                payload.absenceDays(), payload.currentBusinessDay());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);

        boolean cinematic = GuiTheme.isCinematic();
        float alpha = cinematicAlpha(partialTick);

        beginContentClip(graphics);

        int y = 4;
        y = CardText.draw(graphics, this.font, subtitleComponent(), contentLeft() + 6, view.screenY(y),
                Math.max(80, contentWidth() - 12), uiSubtitleColor()) - view.screenY(0) + 6;

        int wrapW = Math.max(80, contentWidth() - 16);
        for (Component line : payload.lines()) {
            int ch = CardText.height(this.font, line, wrapW) + 10;
            int top = view.screenY(y);
            if (cinematic) {
                CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), ch,
                        false, false, alpha);
            } else {
                Panel.card(graphics, contentLeft(), top, contentWidth(), ch, Panel.CardStyle.RESTING);
            }
            CardText.draw(graphics, this.font, line, contentLeft() + 8, top + 5, wrapW, uiTextColor());
            y += ch + 6;
        }

        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        applyScrolledVisibility();
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
