package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.C2SRequestWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChronicleSummary;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The "World Chronicle" tab (2.0.0): displays bounded historical records while explicitly
 * distinguishing confirmed historical facts from witnessed accounts and unverified rumors.
 */
public class ChronicleScreen extends McaQuestsScreen {

    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 5;

    private enum ReliabilityFilter {
        ALL("mcaquests.screen.chronicle.filter.all"),
        FACTS("mcaquests.screen.chronicle.filter.facts"),
        RUMORS("mcaquests.screen.chronicle.filter.rumors");

        final String key;

        ReliabilityFilter(String key) {
            this.key = key;
        }
    }

    private ReliabilityFilter filter = ReliabilityFilter.ALL;
    private dev.otectus.mcaquests.narrative.history.ChroniclePerspective perspective =
            dev.otectus.mcaquests.narrative.history.ChroniclePerspective.TOWN_CHRONICLE;
    private boolean snapshotRequested;
    private List<ChronicleSummary> rendered = List.of();
    private final List<ChronicleSummary> filtered = new ArrayList<>();

    public ChronicleScreen() {
        super(Component.translatable("mcaquests.screen.chronicle.title"));
    }

    @Override
    protected int tabStripHeight() {
        return TAB_H;
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.TAB_CHRONICLE;
    }

    @Override
    protected int preferredToolbarHeight(int innerWidth) {
        return solveToolbar(0, 0, innerWidth, true).totalHeight();
    }

    @Override
    protected int extraHeaderHeight() {
        if (GuiTheme.isCinematic()) {
            return 0;
        }
        PanelGeometry g = new PanelGeometry(this.width, this.height, tabStripHeight(), 0);
        int wellW = Math.max(80, g.wellRight() - g.wellLeft());
        return solveToolbar(0, 0, wellW, false).totalHeight() + 4;
    }

    private CinematicGeometry.ToolbarLayout solveToolbar(int originX, int originY, int maxWidth, boolean cinematic) {
        int rowH = cinematic ? 18 : 14;
        ReliabilityFilter[] filters = ReliabilityFilter.values();
        int[] chipW = new int[filters.length];
        for (int i = 0; i < filters.length; i++) {
            Component label = Component.translatable(filters[i].key);
            int w = cinematic
                    ? (this.font != null ? CinematicButton.requiredWidth(this.font, label, rowH, false) : 68)
                    : ((this.font != null ? this.font.width(label) : 56) + 12);
            chipW[i] = Math.max(34, w);
        }
        Component perspLabel = Component.translatable(
                "mcaquests.screen.chronicle.perspective." + perspective.serializedName());
        int perspW = Math.max(56, cinematic
                ? (this.font != null ? CinematicButton.requiredWidth(this.font, perspLabel, rowH, false) : 76)
                : ((this.font != null ? this.font.width(perspLabel) : 64) + 12));
        return CinematicGeometry.layoutToolbar(originX, originY, maxWidth, 0, 0, chipW, perspW, rowH, 4, 4);
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2 - 16);
    }

    @Override
    protected void init() {
        super.init();
        if (!snapshotRequested) {
            snapshotRequested = true;
            PacketDistributor.sendToServer(new C2SRequestWorldAffairsPacket());
        }
        rendered = ClientWorldAffairsData.chronicle();

        addBookTabs(BookTab.CHRONICLE);

        boolean cinematic = GuiTheme.isCinematic();
        CinematicGeometry.JournalLayout layout = bookLayout();
        int barX = cinematic && layout != null && layout.toolbar() != null ? layout.toolbar().x() : wellLeft();
        int barY = cinematic && layout != null && layout.toolbar() != null ? layout.toolbar().y() : headerBandBottom() + 2;
        int barW = cinematic && layout != null && layout.toolbar() != null
                ? layout.toolbar().width() : Math.max(80, wellRight() - wellLeft());
        CinematicGeometry.ToolbarLayout tb = solveToolbar(barX, barY, barW, cinematic);
        ReliabilityFilter[] filters = ReliabilityFilter.values();
        for (int i = 0; i < filters.length; i++) {
            ReliabilityFilter f = filters[i];
            CinematicGeometry.Rect cr = tb.chips()[i];
            Component label = Component.translatable(f.key);
            boolean selected = f == filter;
            if (cinematic) {
                addRenderableWidget(CinematicButton.create(label, b -> {
                            filter = f;
                            rebuildWidgets();
                        }).variant(selected ? CinematicButton.Variant.PRIMARY_CYAN
                                : CinematicButton.Variant.COMPACT_CHIP)
                        .bounds(cr.x(), cr.y(), cr.width(), cr.height())
                        .build());
            } else {
                McaButton btn = McaButton.create(label, b -> {
                            filter = f;
                            rebuildWidgets();
                        }).style(McaButton.Style.COMPACT)
                        .bounds(cr.x(), cr.y(), cr.width(), cr.height())
                        .build();
                btn.active = !selected;
                addRenderableWidget(btn);
            }
        }

        Component perspLabel = Component.translatable(
                "mcaquests.screen.chronicle.perspective." + perspective.serializedName());
        CinematicGeometry.Rect pr = tb.trailingButton();
        if (cinematic) {
            if (pr != null) {
                addRenderableWidget(CinematicButton.create(perspLabel, b -> {
                            var values = dev.otectus.mcaquests.narrative.history.ChroniclePerspective.values();
                            perspective = values[(perspective.ordinal() + 1) % values.length];
                            rebuildWidgets();
                        }).variant(CinematicButton.Variant.SECONDARY_BRONZE)
                        .bounds(pr.x(), pr.y(), pr.width(), pr.height())
                        .build());
            }
            Component backLabel = Component.translatable("mcaquests.button.back");
            int backW = Math.max(96, CinematicButton.requiredWidth(this.font, backLabel, 20, true));
            addRenderableWidget(CinematicButton.create(backLabel, b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - backW / 2, footerButtonY(), backW, 20)
                    .build());
        } else {
            if (pr != null) {
                addRenderableWidget(McaButton.create(perspLabel, b -> {
                            var values = dev.otectus.mcaquests.narrative.history.ChroniclePerspective.values();
                            perspective = values[(perspective.ordinal() + 1) % values.length];
                            rebuildWidgets();
                        }).style(McaButton.Style.COMPACT)
                        .bounds(pr.x(), pr.y(), pr.width(), pr.height())
                        .build());
            }
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .bounds(centerX() - 50, footerButtonY(), 100, 20)
                    .build());
        }

        filtered.clear();
        for (ChronicleSummary entry : rendered) {
            if (matches(entry)) {
                filtered.add(entry);
            }
        }

        int y = 0;
        for (ChronicleSummary entry : filtered) {
            y += cardHeight(entry) + CARD_GAP;
        }
        view.setContentHeight(y);
    }

    private boolean matches(ChronicleSummary entry) {
        return switch (filter) {
            case ALL -> true;
            case FACTS -> "confirmed_fact".equals(entry.reliability()) || "witnessed_account".equals(entry.reliability());
            case RUMORS -> "rumor".equals(entry.reliability()) || "hearsay".equals(entry.reliability());
        };
    }

    private Component headerComponent(ChronicleSummary entry) {
        boolean rumor = "rumor".equals(entry.reliability()) || "hearsay".equals(entry.reliability());
        long day = Math.max(1L, (entry.gameTime() / 24000L) + 1L);
        boolean cinematic = GuiTheme.isCinematic();
        Component sep = cinematic
                ? Component.literal(" - ").withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : Component.literal(" - ").withStyle(ChatFormatting.GRAY);
        Component dayComp = Component.translatable("mcaquests.screen.chronicle.day", day);
        Component styledDay = cinematic
                ? dayComp.copy().withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : dayComp.copy().withStyle(ChatFormatting.DARK_GRAY);
        return Component.translatable(
                        rumor ? "mcaquests.screen.chronicle.rumor_tag" : "mcaquests.screen.chronicle.fact_tag")
                .copy().withStyle(rumor ? ChatFormatting.ITALIC : ChatFormatting.BOLD)
                .append(sep)
                .append(entry.settlementName())
                .append(Component.literal("  "))
                .append(styledDay);
    }

    private Component footerComponent(ChronicleSummary entry) {
        return Component.translatable("mcaquests.screen.chronicle.meta",
                        entry.category(), entry.significance())
                .copy()
                .append(Component.literal(" · "))
                .append(Component.translatable("mcaquests.screen.chronicle.perspective." + perspective.serializedName()));
    }

    private int cardHeight(ChronicleSummary entry) {
        int h = CARD_PAD * 2;
        h += CardText.height(this.font, headerComponent(entry), wrapWidth()) + 1;
        h += CardText.height(this.font, entry.summary(), wrapWidth()) + 2;
        h += CardText.height(this.font, footerComponent(entry), wrapWidth());
        return h;
    }

    @Override
    public void tick() {
        super.tick();
        if (rendered != ClientWorldAffairsData.chronicle()) {
            Component focused = getFocused() instanceof AbstractWidget w ? w.getMessage() : null;
            rebuildWidgets();
            if (focused != null) {
                children().stream().filter(c -> c instanceof AbstractWidget w && w.getMessage().equals(focused))
                        .findFirst().ifPresent(this::setFocused);
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);

        if (filtered.isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.screen.chronicle.empty"));
            return;
        }

        boolean cinematic = GuiTheme.isCinematic();
        float alpha = cinematicAlpha(partialTick);

        beginContentClip(graphics);

        int y = 0;
        for (ChronicleSummary entry : filtered) {
            int ch = cardHeight(entry);
            int top = view.screenY(y);
            boolean rumor = "rumor".equals(entry.reliability()) || "hearsay".equals(entry.reliability());
            if (cinematic) {
                CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), ch,
                        false, !rumor, alpha);
                CinematicNineSlice.blitIcon(graphics,
                        rumor ? CinematicTextures.Icon.WARNING : CinematicTextures.Icon.TAB_CHRONICLE,
                        contentLeft() + CARD_PAD, top + CARD_PAD, 12, alpha);
            } else {
                Panel.card(graphics, contentLeft(), top, contentWidth(), ch, Panel.CardStyle.RESTING);
                Panel.icon(graphics, rumor ? GuiTextures.ICON_SITUATION : GuiTextures.ICON_BOOK,
                        contentLeft() + CARD_PAD, top + CARD_PAD - 2);
            }

            int textX = contentLeft() + CARD_PAD + 16;
            int headCol = rumor ? (cinematic ? CinematicPalette.PARCHMENT_WARNING : Palette.WARNING) : uiHeadingColor();
            int ly = CardText.draw(graphics, this.font, headerComponent(entry), textX, top + CARD_PAD, wrapWidth(), headCol) + 1;
            ly = CardText.draw(graphics, this.font, entry.summary(), textX, ly, wrapWidth(), uiTextColor()) + 2;
            CardText.draw(graphics, this.font, footerComponent(entry), textX, ly, wrapWidth(), uiSubtitleColor());

            y += ch + CARD_GAP;
        }

        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!filtered.isEmpty()) {
            applyScrolledVisibility();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
