package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.S2COpenNoticeBoardPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Diegetic Settlement Notice Board screen surfacing the 6 essential decision fields cleanly with
 * accurate text wrapping, one-time audio cue on open, and CINEMATIC / CLASSIC dual styling.
 */
public class NoticeBoardScreen extends McaQuestsScreen {

    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 5;

    private final S2COpenNoticeBoardPacket data;
    private boolean showLedgers;
    private boolean soundPlayed;

    public NoticeBoardScreen(S2COpenNoticeBoardPacket data) {
        super(Component.translatable("mcaquests.screen.notice_board.title",
                data.settlementName().isBlank() ? Component.translatable("mcaquests.ui.settlement.wilderness") : data.settlementName()));
        this.data = data;
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.NOTICE_BOARD;
    }

    private record FooterAction(Component label, Runnable action) {
    }

    @Override
    protected int preferredFooterHeight(int footerWidth) {
        if (!GuiTheme.isCinematic()) {
            return CinematicGeometry.FOOTER_HEIGHT;
        }
        List<FooterAction> actions = buildFooterActions();
        CinematicGeometry.FlowLayout flow = solveFooterFlow(0, 0, footerWidth, actions, true);
        return Math.max(CinematicGeometry.FOOTER_HEIGHT, flow.totalHeight() + 6);
    }

    private List<FooterAction> buildFooterActions() {
        List<FooterAction> actions = new ArrayList<>();
        boolean localOrder = "live_local".equals(data.boardMode()) && data.entries().size() == 1
                && "minecraft:bread".equals(data.entries().get(0).what());
        boolean reserve = localOrder && !data.entries().get(0).shareGuaranteed();
        if (localOrder) {
            if (reserve) {
                actions.add(new FooterAction(Component.translatable("mcaquests.board.reserve_button"),
                        () -> boardAction("reserve")));
            }
            actions.add(new FooterAction(Component.translatable("mcaquests.board.deliver_button"),
                    () -> boardAction("deliver")));
        }
        actions.add(new FooterAction(Component.translatable(showLedgers
                ? "mcaquests.screen.notice_board.hide_ledgers" : "mcaquests.screen.notice_board.show_ledgers"),
                () -> {
                    showLedgers = !showLedgers;
                    rebuildWidgets();
                }));
        actions.add(new FooterAction(Component.translatable("mcaquests.button.back"), this::onClose));
        return actions;
    }

    private CinematicGeometry.FlowLayout solveFooterFlow(
            int originX, int originY, int maxWidth, List<FooterAction> actions, boolean cinematic) {
        int[] widths = new int[actions.size()];
        for (int i = 0; i < actions.size(); i++) {
            Component label = actions.get(i).label();
            int need = cinematic
                    ? CinematicButton.requiredWidth(this.font, label, 20, false)
                    : ((this.font != null ? this.font.width(label) : 64) + 14);
            widths[i] = Math.min(maxWidth, Math.max(48, need));
        }
        return CinematicGeometry.layoutCenteredFlowRows(originX, originY, maxWidth, 20, 4, 4, widths);
    }

    @Override
    protected void init() {
        super.init();
        if (!soundPlayed && !data.entries().isEmpty()) {
            soundPlayed = true;
            QuestAudio.play(QuestAudio.Cue.NOTICE_AMENDED,
                    Component.translatable("mcaquests.audio.caption.notice_amended"));
        }
        boolean cinematic = GuiTheme.isCinematic();
        List<FooterAction> actions = buildFooterActions();
        CinematicGeometry.ModalLayout modal = cinematicLayout();
        if (cinematic && modal != null) {
            CinematicGeometry.FlowLayout flow = solveFooterFlow(
                    modal.footerBar().x(), modal.footerBar().y() + 1, modal.footerBar().width(), actions, true);
            for (int i = 0; i < actions.size(); i++) {
                FooterAction a = actions.get(i);
                CinematicGeometry.Rect r = flow.items()[i];
                footerButton(true, a.label(), r.x(), r.y(), r.width(), a.action());
            }
        } else {
            int avail = Math.max(80, wellRight() - wellLeft());
            int[] widths = new int[actions.size()];
            int total = Math.max(0, (actions.size() - 1) * 4);
            for (int i = 0; i < actions.size(); i++) {
                widths[i] = Math.max(44, this.font.width(actions.get(i).label()) + 14);
                total += widths[i];
            }
            if (total > avail && actions.size() > 2) {
                // On narrow classic screens keep Ledgers + Back at full width so nothing clips.
                actions = actions.subList(actions.size() - 2, actions.size());
                widths = new int[]{
                        Math.min(avail / 2 - 2, Math.max(44, this.font.width(actions.get(0).label()) + 14)),
                        Math.min(avail / 2 - 2, Math.max(44, this.font.width(actions.get(1).label()) + 14))
                };
            }
            CinematicGeometry.FlowLayout flow = CinematicGeometry.layoutCenteredFlowRows(
                    wellLeft(), footerButtonY(), avail, 20, 4, 4, widths);
            for (int i = 0; i < actions.size(); i++) {
                FooterAction a = actions.get(i);
                CinematicGeometry.Rect r = flow.items()[i];
                footerButton(false, a.label(), r.x(), r.y(), r.width(), a.action());
            }
        }

        int y = headerBlockHeight();
        for (S2COpenNoticeBoardPacket.NoticeEntry e : data.entries()) {
            y += entryHeight(e) + CARD_GAP;
        }
        view.setContentHeight(y);
    }

    private void footerButton(boolean cinematic, Component label, int x, int y, int width, Runnable action) {
        if (cinematic) {
            addRenderableWidget(CinematicButton.create(label, b -> action.run())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .bounds(x, y, width, 20).build());
        } else {
            addRenderableWidget(McaButton.create(label, b -> action.run())
                    .bounds(x, y, width, 20).build());
        }
    }

    private void boardAction(String action) {
        if (minecraft == null || minecraft.getConnection() == null) return;
        minecraft.getConnection().sendCommand("mcaquests board " + action);
        onClose();
    }

    private int headerBlockHeight() {
        int h = CardText.height(this.font, headerComponent(), contentWidth()) + 4;
        if (!data.plaqueText().isBlank()) {
            h += CardText.height(this.font, plaqueComponent(), contentWidth()) + 4;
        }
        for (Component corr : data.corrections()) {
            h += CardText.height(this.font, corr, contentWidth()) + 2;
        }
        return h;
    }

    private Component headerComponent() {
        boolean remote = "remote_timestamped".equals(data.boardMode());
        return remote
                ? Component.translatable("mcaquests.screen.notice_board.remote_stamp", data.observedBusinessDay())
                : Component.translatable("mcaquests.screen.notice_board.live_header");
    }

    private Component plaqueComponent() {
        var plaque = Component.literal(data.plaqueText());
        return GuiTheme.isCinematic()
                ? plaque.withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : plaque.withStyle(ChatFormatting.GRAY);
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2);
    }

    private Component titleLine(S2COpenNoticeBoardPacket.NoticeEntry e) {
        Component guaranteeTag = Component.translatable(
                e.shareGuaranteed() ? "mcaquests.offer.share_guaranteed" : "mcaquests.offer.open_spot");
        Component title = "minecraft:bread".equals(e.what()) ? Component.translatable("item.minecraft.bread") : Component.literal(e.what());
        return title.copy().append(" ")
                .append(Component.literal("[").append(guaranteeTag).append("]")
                        .withStyle(e.shareGuaranteed() ? ChatFormatting.BOLD : ChatFormatting.ITALIC));
    }

    private Component qtyLine(S2COpenNoticeBoardPacket.NoticeEntry e) {
        return e.coveredByInboundShipment()
                ? Component.translatable("mcaquests.notice_board.covered_inbound")
                : Component.translatable("mcaquests.offer.six_field.how_many",
                        e.reservedShare(), e.remainingUnits());
    }

    private Component receiver(String name) {
        return name.isBlank() ? Component.translatable("block.mcaquests.notice_board") : Component.literal(name);
    }

    private int entryHeight(S2COpenNoticeBoardPacket.NoticeEntry e) {
        int w = wrapWidth();
        int h = CARD_PAD * 2;
        h += CardText.height(this.font, titleLine(e), w) + 2;
        h += CardText.height(this.font, qtyLine(e), w) + 1;
        h += CardText.height(this.font,
                Component.translatable("mcaquests.offer.six_field.where", receiver(e.whereReceiver()), receiver(e.deputyName())), w) + 1;
        h += CardText.height(this.font,
                Component.translatable("mcaquests.offer.six_field.when_pay",
                        e.expiresBusinessDay() > 0 ? e.expiresBusinessDay() : "-", e.unitPay()), w) + 1;
        if (showLedgers && !e.lastReceiptLine().isBlank()) {
            h += CardText.height(this.font,
                    Component.translatable("mcaquests.notice_board.receipt_line", e.lastReceiptLine()), w) + 1;
        }
        return h;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);

        boolean cinematic = GuiTheme.isCinematic();
        float alpha = cinematicAlpha(partialTick);

        beginContentClip(graphics);

        int y = 0;
        y = CardText.draw(graphics, this.font, headerComponent(), contentLeft(), view.screenY(y),
                contentWidth(), uiHeadingColor()) - view.screenY(0) + 4;
        if (!data.plaqueText().isBlank()) {
            y = CardText.draw(graphics, this.font, plaqueComponent(), contentLeft(), view.screenY(y),
                    contentWidth(), uiTextColor()) - view.screenY(0) + 4;
        }
        int warnCol = cinematic ? CinematicPalette.PARCHMENT_WARNING : Palette.WARNING;
        for (Component corr : data.corrections()) {
            y = CardText.draw(graphics, this.font, corr, contentLeft(), view.screenY(y),
                    contentWidth(), warnCol) - view.screenY(0) + 2;
        }

        if (data.entries().isEmpty()) {
            endContentClip(graphics);
            renderEmptyState(graphics, Component.translatable("mcaquests.screen.notice_board.empty"));
            return;
        }

        int w = wrapWidth();
        for (S2COpenNoticeBoardPacket.NoticeEntry e : data.entries()) {
            int eh = entryHeight(e);
            int top = view.screenY(y);
            if (cinematic) {
                CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), eh,
                        false, e.shareGuaranteed(), alpha);
            } else {
                Panel.card(graphics, contentLeft(), top, contentWidth(), eh,
                        e.shareGuaranteed() ? Panel.CardStyle.READY : Panel.CardStyle.RESTING);
            }
            int ly = top + CARD_PAD;
            int titleCol = GuiTheme.isHighContrastCommitmentBadges()
                    ? GuiTheme.commitmentBadgeColor(e.shareGuaranteed())
                    : uiTitleColor();
            ly = CardText.draw(graphics, this.font, titleLine(e), contentLeft() + CARD_PAD, ly, w, titleCol) + 2;
            ly = CardText.draw(graphics, this.font, qtyLine(e), contentLeft() + CARD_PAD, ly, w, uiTextColor()) + 1;
            ly = CardText.draw(graphics, this.font,
                    Component.translatable("mcaquests.offer.six_field.where", receiver(e.whereReceiver()), receiver(e.deputyName())),
                    contentLeft() + CARD_PAD, ly, w, uiContextColor()) + 1;
            ly = CardText.draw(graphics, this.font,
                    Component.translatable("mcaquests.offer.six_field.when_pay",
                            e.expiresBusinessDay() > 0 ? e.expiresBusinessDay() : "-", e.unitPay()),
                    contentLeft() + CARD_PAD, ly, w, uiSubtitleColor()) + 1;
            if (showLedgers && !e.lastReceiptLine().isBlank()) {
                CardText.draw(graphics, this.font,
                        Component.translatable("mcaquests.notice_board.receipt_line", e.lastReceiptLine()),
                        contentLeft() + CARD_PAD, ly, w, uiSubtitleColor());
            }
            y += eh + CARD_GAP;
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
