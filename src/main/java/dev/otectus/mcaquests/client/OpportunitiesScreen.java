package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.network.C2SAcceptOpportunityPacket;
import dev.otectus.mcaquests.network.C2SRequestWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.CircumstanceSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.OpportunitySummary;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The "World & Opportunities" tab (2.0.0): shows active local/known circumstances (without leaking
 * hidden quest graph branches) alongside available and claimed emergent quest opportunities.
 */
public class OpportunitiesScreen extends McaQuestsScreen {

    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 5;
    private static final int ACTION_W = 64;
    private static final int ACTION_H = 12;

    private enum Filter {
        ALL("mcaquests.screen.opportunities.filter.all"),
        COMMISSIONS("mcaquests.screen.opportunities.filter.commissions"),
        SETTLEMENT("mcaquests.screen.opportunities.filter.settlement"),
        PERSONAL("mcaquests.screen.opportunities.filter.personal"),
        INVITATIONS("mcaquests.screen.opportunities.filter.invitations");

        final String key;

        Filter(String key) {
            this.key = key;
        }
    }

    private Filter activeFilter = Filter.ALL;
    private boolean snapshotRequested;
    private List<CircumstanceSummary> renderedCircumstances = List.of();
    private List<OpportunitySummary> renderedOpportunities = List.of();
    private final List<OpportunitySummary> filteredOpportunities = new ArrayList<>();

    public OpportunitiesScreen() {
        super(Component.translatable("mcaquests.screen.opportunities.title"));
    }

    @Override
    protected int tabStripHeight() {
        return TAB_H;
    }

    @Override
    protected int extraHeaderHeight() {
        return 18;
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2);
    }

    @Override
    protected void init() {
        super.init();
        if (!snapshotRequested) {
            snapshotRequested = true;
            PacketDistributor.sendToServer(new C2SRequestWorldAffairsPacket());
        }
        renderedCircumstances = ClientWorldAffairsData.circumstances();
        renderedOpportunities = ClientWorldAffairsData.opportunities();

        addBookTabs(BookTab.OPPORTUNITIES);

        int fx = wellLeft();
        int fy = headerBandBottom() + 2;
        for (Filter filter : Filter.values()) {
            Component label = Component.translatable(filter.key);
            int w = Math.min(82, Math.max(40, this.font.width(label) + 10));
            if (fx + w > wellRight()) {
                break;
            }
            McaButton btn = McaButton.create(label, b -> {
                        activeFilter = filter;
                        rebuildWidgets();
                    })
                    .style(McaButton.Style.COMPACT)
                    .bounds(fx, fy, w, 14)
                    .build();
            btn.active = filter != activeFilter;
            addRenderableWidget(btn);
            fx += w + 3;
        }

        addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                .bounds(centerX() - 50, footerButtonY(), 100, 20)
                .build());

        filteredOpportunities.clear();
        for (OpportunitySummary opp : renderedOpportunities) {
            if (matchesFilter(opp)) {
                filteredOpportunities.add(opp);
            }
        }

        int y = circumstancesHeight();
        for (OpportunitySummary opp : filteredOpportunities) {
            int buttonY = y + CARD_PAD;
            Component label = opp.claimedByMe()
                    ? Component.translatable("mcaquests.button.claimed")
                    : ("shared_cooperative".equals(opp.ownership())
                    ? Component.translatable("mcaquests.button.join")
                    : Component.translatable("mcaquests.button.accept"));
            McaButton acceptBtn = McaButton.create(label, b ->
                            PacketDistributor.sendToServer(new C2SAcceptOpportunityPacket(opp.opportunityId())))
                    .style(McaButton.Style.COMPACT)
                    .bounds(contentRight() - CARD_PAD - ACTION_W, view.screenY(buttonY), ACTION_W, ACTION_H)
                    .tooltip(Component.translatable("mcaquests.tooltip.accept_opportunity"))
                    .build();
            boolean full = opp.claimCount() >= Math.max(1, opp.maxParticipants()) && !opp.claimedByMe();
            acceptBtn.active = !opp.claimedByMe() && !full && "available".equals(opp.status());
            addScrolledWidget(acceptBtn, buttonY, ACTION_H);
            y += opportunityHeight(opp) + CARD_GAP;
        }
        view.setContentHeight(y);
    }

    private boolean matchesFilter(OpportunitySummary opp) {
        return switch (activeFilter) {
            case ALL -> true;
            case COMMISSIONS -> "correspondence".equals(opp.discoveryChannel())
                    || opp.questId().getPath().contains("armorer")
                    || opp.questId().getPath().contains("toolsmith")
                    || opp.questId().getPath().contains("weaponsmith")
                    || opp.questId().getPath().contains("leatherworker")
                    || opp.questId().getPath().contains("mason")
                    || opp.questId().getPath().contains("butcher")
                    || opp.questId().getPath().contains("fletcher")
                    || opp.questId().getPath().contains("librarian")
                    || opp.questId().getPath().contains("commission");
            case SETTLEMENT -> "shared_cooperative".equals(opp.ownership())
                    || "settlement_exclusive".equals(opp.ownership())
                    || "noticeboard".equals(opp.discoveryChannel());
            case PERSONAL -> "personal".equals(opp.ownership());
            case INVITATIONS -> opp.informalInvitation();
        };
    }

    @Override
    public void tick() {
        if (renderedCircumstances != ClientWorldAffairsData.circumstances()
                || renderedOpportunities != ClientWorldAffairsData.opportunities()) {
            rebuildWidgets();
        }
    }

    private int circumstancesHeight() {
        if (renderedCircumstances.isEmpty()) {
            return 0;
        }
        int h = 14;
        for (CircumstanceSummary c : renderedCircumstances) {
            h += CARD_PAD * 2 + CardText.height(this.font, circTitleLine(c), wrapWidth())
                    + CardText.height(this.font, c.description(), wrapWidth()) + 12 + CARD_GAP;
        }
        return h + 4;
    }

    private int opportunityHeight(OpportunitySummary opp) {
        int h = CARD_PAD * 2;
        h += CardText.height(this.font, oppTitleLine(opp), Math.max(40, wrapWidth() - ACTION_W - 8)) + 2;
        h += CardText.height(this.font, opp.contextLine(), wrapWidth()) + 1;
        h += 10;
        return h;
    }

    private Component circTitleLine(CircumstanceSummary c) {
        return c.title().copy().withStyle(ChatFormatting.BOLD)
                .append(Component.literal(" - ").withStyle(ChatFormatting.GRAY))
                .append(c.settlementName().copy().withStyle(ChatFormatting.GRAY));
    }

    private Component oppTitleLine(OpportunitySummary opp) {
        MutableComponent line = opp.title().copy();
        if (opp.informalInvitation()) {
            line.append(Component.literal(" [").withStyle(ChatFormatting.DARK_AQUA))
                    .append(Component.translatable("mcaquests.ui.opportunity.invitation"))
                    .append(Component.literal("]").withStyle(ChatFormatting.DARK_AQUA));
        }
        return line;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);

        if (renderedCircumstances.isEmpty() && filteredOpportunities.isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.screen.opportunities.empty"));
            return;
        }

        beginContentClip(graphics);

        int y = 0;
        if (!renderedCircumstances.isEmpty()) {
            int sy = view.screenY(y);
            Panel.icon(graphics, GuiTextures.ICON_SITUATION, contentLeft(), sy - 3);
            graphics.drawString(this.font, Component.translatable("mcaquests.screen.opportunities.circumstances_heading"),
                    contentLeft() + 18, sy, Palette.HEADING, false);
            y += 14;
            for (CircumstanceSummary c : renderedCircumstances) {
                int ch = CARD_PAD * 2 + CardText.height(this.font, circTitleLine(c), wrapWidth())
                        + CardText.height(this.font, c.description(), wrapWidth()) + 12;
                int top = view.screenY(y);
                Panel.card(graphics, contentLeft(), top, contentWidth(), ch,
                        c.urgency() >= 70 ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);
                int ly = top + CARD_PAD;
                ly = CardText.draw(graphics, this.font, circTitleLine(c), contentLeft() + CARD_PAD, ly, wrapWidth(), Palette.TITLE);
                ly = CardText.draw(graphics, this.font, c.description(), contentLeft() + CARD_PAD, ly, wrapWidth(), Palette.CONTEXT);
                Component stats = Component.translatable("mcaquests.screen.opportunities.circ_meta",
                        c.severity(), c.stage(), c.status());
                graphics.drawString(this.font, stats, contentLeft() + CARD_PAD, ly + 1,
                        c.urgency() >= 70 ? Palette.URGENT : Palette.SUBTITLE, false);
                y += ch + CARD_GAP;
            }
            Panel.divider(graphics, contentLeft(), view.screenY(y), contentWidth());
            y += 4;
        }

        for (OpportunitySummary opp : filteredOpportunities) {
            int oh = opportunityHeight(opp);
            int top = view.screenY(y);
            boolean hover = hoveringInWell(contentLeft(), top, contentWidth(), oh, mouseX, mouseY);
            Panel.card(graphics, contentLeft(), top, contentWidth(), oh,
                    opp.claimedByMe() ? Panel.CardStyle.READY
                            : hover ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);
            int ly = top + CARD_PAD;
            ly = CardText.draw(graphics, this.font, oppTitleLine(opp), contentLeft() + CARD_PAD, ly,
                    Math.max(40, wrapWidth() - ACTION_W - 8), opp.claimedByMe() ? Palette.READY : Palette.TITLE) + 2;
            ly = CardText.draw(graphics, this.font, opp.contextLine(), contentLeft() + CARD_PAD, ly,
                    wrapWidth(), Palette.CONTEXT) + 1;
            Component meta = Component.translatable("mcaquests.screen.opportunities.meta",
                    opp.settlementName(), opp.discoveryChannel(), opp.claimCount(), Math.max(1, opp.maxParticipants()));
            graphics.drawString(this.font, meta, contentLeft() + CARD_PAD, ly, Palette.SUBTITLE, false);
            y += oh + CARD_GAP;
        }

        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!renderedCircumstances.isEmpty() || !filteredOpportunities.isEmpty()) {
            applyScrolledVisibility();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
