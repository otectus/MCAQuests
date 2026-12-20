package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.C2SAcceptOpportunityPacket;
import dev.otectus.mcaquests.network.C2SRequestWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.CircumstanceSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.OpportunitySummary;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/**
 * The "World & Opportunities" tab (2.0.0): shows active local/known circumstances alongside available
 * and claimed emergent quest opportunities with wrapping filter chips and CINEMATIC styling.
 */
public class OpportunitiesScreen extends McaQuestsScreen {

    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 5;
    private static final int ACTION_W = 68;
    private static final int ACTION_H = 14;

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
    private long renderedAffairsRevision = -1L;
    private List<CircumstanceSummary> renderedCircumstances = List.of();
    private List<OpportunitySummary> renderedOpportunities = List.of();
    private final List<OpportunitySummary> filteredOpportunities = new ArrayList<>();
    private final java.util.Map<String, AbstractWidget> actionWidgets = new java.util.LinkedHashMap<>();
    private final List<JournalLayoutKey.RowBand> rowBands = new ArrayList<>();

    public OpportunitiesScreen() {
        super(Component.translatable("mcaquests.screen.opportunities.title"));
    }

    @Override
    protected int tabStripHeight() {
        return TAB_H;
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.TAB_OPPORTUNITIES;
    }

    @Override
    protected int extraHeaderHeight() {
        return computeFilterRows() * 18 + 2;
    }

    private int computeFilterRows() {
        int estWellW = Math.max(160, Math.min(410, (int) (this.width * 0.68F)) - 22);
        int fx = 0;
        int rows = 1;
        for (Filter filter : Filter.values()) {
            int w = this.font != null
                    ? Math.min(86, Math.max(40, this.font.width(Component.translatable(filter.key)) + 10))
                    : 64;
            if (fx > 0 && fx + w > estWellW) {
                rows++;
                fx = 0;
            }
            fx += w + 3;
        }
        return rows;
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
        renderedAffairsRevision = ClientWorldAffairsData.affairsRevision();
        renderedCircumstances = ClientWorldAffairsData.circumstances();
        renderedOpportunities = ClientWorldAffairsData.opportunities();
        actionWidgets.clear();
        rowBands.clear();

        addBookTabs(BookTab.OPPORTUNITIES);

        boolean cinematic = GuiTheme.isCinematic();
        int fx = wellLeft();
        int fy = headerBandBottom() + 2;
        for (Filter filter : Filter.values()) {
            Component label = Component.translatable(filter.key);
            int w = Math.min(86, Math.max(40, this.font.width(label) + 10));
            if (fx > wellLeft() && fx + w > wellRight()) {
                fy += 18;
                fx = wellLeft();
            }
            boolean selected = filter == activeFilter;
            if (cinematic) {
                CinematicButton btn = CinematicButton.create(label, b -> {
                            activeFilter = filter;
                            rebuildWidgets();
                        }).variant(selected ? CinematicButton.Variant.PRIMARY_CYAN
                                : CinematicButton.Variant.COMPACT_CHIP)
                        .bounds(fx, fy, w, 16)
                        .build();
                addRenderableWidget(btn);
                actionWidgets.put(JournalLayoutKey.actionId("filter", filter.name(), "select"), btn);
            } else {
                McaButton btn = McaButton.create(label, b -> {
                            activeFilter = filter;
                            rebuildWidgets();
                        }).style(McaButton.Style.COMPACT)
                        .bounds(fx, fy, w, 14)
                        .build();
                btn.active = !selected;
                addRenderableWidget(btn);
                actionWidgets.put(JournalLayoutKey.actionId("filter", filter.name(), "select"), btn);
            }
            fx += w + 3;
        }

        if (cinematic) {
            addRenderableWidget(CinematicButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - 52, footerButtonY(), 104, 20)
                    .build());
        } else {
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .bounds(centerX() - 50, footerButtonY(), 100, 20)
                    .build());
        }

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
            // MED-02: server-authoritative eligibility drives Join/Accept availability directly so
            // shared cooperative work stays joinable while IN_PROGRESS until capacity/intake closes.
            boolean active = opp.canClaim();
            Component tooltip = active
                    ? Component.translatable("mcaquests.tooltip.accept_opportunity")
                    : dev.otectus.mcaquests.quest.RecoveryReasons.translateBare(
                            opp.reasonKey().isBlank()
                                    ? dev.otectus.mcaquests.quest.RecoveryReasons.INTAKE_CLOSED
                                    : opp.reasonKey());
            AbstractWidget acceptBtn = cinematic
                    ? CinematicButton.create(label, b ->
                                    PacketDistributor.sendToServer(
                                            new C2SAcceptOpportunityPacket(opp.opportunityId(), opp.revision())))
                            .variant(active ? CinematicButton.Variant.PRIMARY_CYAN : CinematicButton.Variant.SECONDARY_BRONZE)
                            .icon(opp.claimedByMe() ? CinematicTextures.Icon.CHECK : null)
                            .active(active)
                            .bounds(contentRight() - CARD_PAD - ACTION_W, view.screenY(buttonY), ACTION_W, ACTION_H)
                            .tooltip(tooltip)
                            .build()
                    : buildClassicAccept(label, opp, buttonY, active, tooltip);
            addScrolledWidget(acceptBtn, buttonY, ACTION_H);
            actionWidgets.put(JournalLayoutKey.actionId("opp", opp.opportunityId().toString(), "claim"), acceptBtn);
            int cardH = opportunityHeight(opp);
            rowBands.add(new JournalLayoutKey.RowBand(opp.opportunityId().toString(), y, cardH));
            y += cardH + CARD_GAP;
        }
        view.setContentHeight(y);
    }

    private McaButton buildClassicAccept(Component label, OpportunitySummary opp, int buttonY,
                                         boolean active, Component tooltip) {
        McaButton btn = McaButton.create(label, b ->
                        PacketDistributor.sendToServer(
                                new C2SAcceptOpportunityPacket(opp.opportunityId(), opp.revision())))
                .style(McaButton.Style.COMPACT)
                .bounds(contentRight() - CARD_PAD - ACTION_W, view.screenY(buttonY), ACTION_W, 12)
                .tooltip(tooltip)
                .build();
        btn.active = active;
        return btn;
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
                    || "settlement_wide".equals(opp.ownership())
                    || "settlement_exclusive".equals(opp.ownership())
                    || "noticeboard".equals(opp.discoveryChannel())
                    || "notice_board".equals(opp.discoveryChannel());
            case PERSONAL -> "personal".equals(opp.ownership());
            case INVITATIONS -> opp.informalInvitation();
        };
    }

    @Override
    public void tick() {
        super.tick();
        if (renderedAffairsRevision != ClientWorldAffairsData.affairsRevision()) {
            JournalLayoutKey.ScrollAnchor anchor = JournalLayoutKey.ScrollAnchor.capture(rowBands, view.scroll());
            String focusedId = focusedActionId();
            rebuildWidgets();
            view.setScroll(anchor.resolve(rowBands, view.maxScroll()));
            if (focusedId != null) {
                AbstractWidget restored = actionWidgets.get(focusedId);
                if (restored != null) {
                    setFocused(restored);
                }
            }
        }
    }

    @javax.annotation.Nullable
    private String focusedActionId() {
        var focused = getFocused();
        for (var entry : actionWidgets.entrySet()) {
            if (entry.getValue() == focused) {
                return entry.getKey();
            }
        }
        return null;
    }

    private int circumstancesHeight() {
        if (renderedCircumstances.isEmpty()) {
            return 0;
        }
        int h = 16;
        for (CircumstanceSummary c : renderedCircumstances) {
            Component stats = Component.translatable("mcaquests.screen.opportunities.circ_meta",
                    c.severity(), c.stage(), c.status());
            h += CARD_PAD * 2 + CardText.height(this.font, circTitleLine(c), wrapWidth())
                    + CardText.height(this.font, c.description(), wrapWidth())
                    + CardText.height(this.font, stats, wrapWidth()) + 2 + CARD_GAP;
        }
        return h + 4;
    }

    private int opportunityHeight(OpportunitySummary opp) {
        int h = CARD_PAD * 2;
        h += CardText.height(this.font, oppTitleLine(opp), Math.max(40, wrapWidth() - ACTION_W - 8)) + 2;
        h += CardText.height(this.font, opp.contextLine(), wrapWidth()) + 1;
        Component meta = Component.translatable("mcaquests.screen.opportunities.meta_v2",
                opp.settlementName(), opp.discoveryChannel(), opp.claimCount(),
                Math.max(1, opp.maxParticipants()), opp.status());
        h += CardText.height(this.font, meta, wrapWidth());
        return h;
    }

    private Component circTitleLine(CircumstanceSummary c) {
        boolean cinematic = GuiTheme.isCinematic();
        Component dash = cinematic
                ? Component.literal(" - ").withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : Component.literal(" - ").withStyle(ChatFormatting.GRAY);
        Component settlement = cinematic
                ? c.settlementName().copy().withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : c.settlementName().copy().withStyle(ChatFormatting.GRAY);
        return c.title().copy().withStyle(ChatFormatting.BOLD)
                .append(dash)
                .append(settlement);
    }

    private Component oppTitleLine(OpportunitySummary opp) {
        MutableComponent line = opp.title().copy();
        boolean guaranteed = opp.claimedByMe() || "settlement_exclusive".equals(opp.ownership())
                || "personal".equals(opp.ownership());
        line.append(Component.literal(" ["))
                .append(GuiTheme.commitmentBadgeLabel(guaranteed))
                .append(Component.literal("]"));
        if (opp.informalInvitation()) {
            boolean cinematic = GuiTheme.isCinematic();
            Component openB = cinematic
                    ? Component.literal(" [").withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_WARNING))
                    : Component.literal(" [").withStyle(ChatFormatting.GOLD);
            Component closeB = cinematic
                    ? Component.literal("]").withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_WARNING))
                    : Component.literal("]").withStyle(ChatFormatting.GOLD);
            line.append(openB)
                    .append(Component.translatable("mcaquests.ui.opportunity.invitation"))
                    .append(closeB);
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

        boolean cinematic = GuiTheme.isCinematic();
        float alpha = cinematicAlpha(partialTick);

        beginContentClip(graphics);

        int y = 0;
        if (!renderedCircumstances.isEmpty()) {
            int sy = view.screenY(y);
            if (cinematic) {
                CinematicPrimitives.drawSectionRibbon(graphics, this.font, contentLeft(), sy, contentWidth(),
                        CinematicTextures.Icon.WARNING,
                        Component.translatable("mcaquests.screen.opportunities.circumstances_heading"), alpha);
                y += 16;
            } else {
                Panel.icon(graphics, GuiTextures.ICON_SITUATION, contentLeft() + 1, sy - 3);
                graphics.drawString(this.font, Component.translatable("mcaquests.screen.opportunities.circumstances_heading"),
                        contentLeft() + 19, sy, Palette.HEADING, false);
                y += 14;
            }
            for (CircumstanceSummary c : renderedCircumstances) {
                Component stats = Component.translatable("mcaquests.screen.opportunities.circ_meta",
                        c.severity(), c.stage(), c.status());
                int ch = CARD_PAD * 2 + CardText.height(this.font, circTitleLine(c), wrapWidth())
                        + CardText.height(this.font, c.description(), wrapWidth())
                        + CardText.height(this.font, stats, wrapWidth()) + 2;
                int top = view.screenY(y);
                if (cinematic) {
                    CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), ch,
                            c.urgency() >= 70, false, alpha);
                } else {
                    Panel.card(graphics, contentLeft(), top, contentWidth(), ch,
                            c.urgency() >= 70 ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);
                }
                int ly = top + CARD_PAD;
                ly = CardText.draw(graphics, this.font, circTitleLine(c), contentLeft() + CARD_PAD, ly, wrapWidth(), uiTitleColor());
                ly = CardText.draw(graphics, this.font, c.description(), contentLeft() + CARD_PAD, ly, wrapWidth(), uiContextColor());
                int statCol = c.urgency() >= 70
                        ? (cinematic ? CinematicPalette.PARCHMENT_URGENT : Palette.URGENT) : uiSubtitleColor();
                CardText.draw(graphics, this.font, stats, contentLeft() + CARD_PAD, ly + 1, wrapWidth(), statCol);
                y += ch + CARD_GAP;
            }
            if (cinematic) {
                CinematicPrimitives.drawQuestDivider(graphics, contentLeft(), view.screenY(y), contentWidth(), alpha);
            } else {
                Panel.divider(graphics, contentLeft(), view.screenY(y), contentWidth());
            }
            y += 6;
        }

        for (OpportunitySummary opp : filteredOpportunities) {
            int oh = opportunityHeight(opp);
            int top = view.screenY(y);
            boolean hover = hoveringInWell(contentLeft(), top, contentWidth(), oh, mouseX, mouseY);
            if (cinematic) {
                CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), oh,
                        hover, opp.claimedByMe(), alpha);
            } else {
                Panel.card(graphics, contentLeft(), top, contentWidth(), oh,
                        opp.claimedByMe() ? Panel.CardStyle.READY
                                : hover ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);
            }
            int ly = top + CARD_PAD;
            boolean guaranteed = opp.claimedByMe() || "settlement_exclusive".equals(opp.ownership())
                    || "personal".equals(opp.ownership());
            int titleColor = GuiTheme.isHighContrastCommitmentBadges()
                    ? GuiTheme.commitmentBadgeColor(guaranteed)
                    : (opp.claimedByMe() ? uiReadyColor() : uiTitleColor());
            ly = CardText.draw(graphics, this.font, oppTitleLine(opp), contentLeft() + CARD_PAD, ly,
                    Math.max(40, wrapWidth() - ACTION_W - 8), titleColor) + 2;
            ly = CardText.draw(graphics, this.font, opp.contextLine(), contentLeft() + CARD_PAD, ly,
                    wrapWidth(), uiContextColor()) + 1;
            Component meta = Component.translatable("mcaquests.screen.opportunities.meta_v2",
                    opp.settlementName(), opp.discoveryChannel(), opp.claimCount(),
                    Math.max(1, opp.maxParticipants()), opp.status());
            CardText.draw(graphics, this.font, meta, contentLeft() + CARD_PAD, ly, wrapWidth(), uiSubtitleColor());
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
