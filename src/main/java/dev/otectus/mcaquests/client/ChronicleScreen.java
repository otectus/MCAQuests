package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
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
    protected int extraHeaderHeight() {
        return computeFilterRows() * 18 + 2;
    }

    private int computeFilterRows() {
        int estWellW = Math.max(160, Math.min(410, (int) (this.width * 0.68F)) - 22);
        int fx = 0;
        int rows = 1;
        for (ReliabilityFilter f : ReliabilityFilter.values()) {
            int w = this.font != null
                    ? Math.min(90, Math.max(48, this.font.width(Component.translatable(f.key)) + 12))
                    : 68;
            if (fx > 0 && fx + w > estWellW) {
                rows++;
                fx = 0;
            }
            fx += w + 4;
        }
        int pw = this.font != null
                ? Math.min(120, Math.max(64, this.font.width(
                        Component.translatable("mcaquests.screen.chronicle.perspective." + perspective.serializedName())) + 14))
                : 90;
        if (fx + pw > estWellW) {
            rows++;
        }
        return rows;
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
        int fx = wellLeft();
        int fy = headerBandBottom() + 2;
        for (ReliabilityFilter f : ReliabilityFilter.values()) {
            Component label = Component.translatable(f.key);
            int w = Math.min(90, Math.max(48, this.font.width(label) + 12));
            if (fx > wellLeft() && fx + w > wellRight()) {
                fy += 18;
                fx = wellLeft();
            }
            boolean selected = f == filter;
            if (cinematic) {
                addRenderableWidget(CinematicButton.create(label, b -> {
                            filter = f;
                            rebuildWidgets();
                        }).variant(selected ? CinematicButton.Variant.PRIMARY_CYAN
                                : CinematicButton.Variant.COMPACT_CHIP)
                        .bounds(fx, fy, w, 16)
                        .build());
            } else {
                McaButton btn = McaButton.create(label, b -> {
                            filter = f;
                            rebuildWidgets();
                        }).style(McaButton.Style.COMPACT)
                        .bounds(fx, fy, w, 14)
                        .build();
                btn.active = !selected;
                addRenderableWidget(btn);
            }
            fx += w + 4;
        }

        Component perspLabel = Component.translatable(
                "mcaquests.screen.chronicle.perspective." + perspective.serializedName());
        int pw = Math.min(124, Math.max(64, this.font.width(perspLabel) + 14));
        if (fx + pw > wellRight()) {
            fy += 18;
            fx = wellLeft();
        } else {
            fx = Math.max(fx, wellRight() - pw);
        }
        if (cinematic) {
            addRenderableWidget(CinematicButton.create(perspLabel, b -> {
                        var values = dev.otectus.mcaquests.narrative.history.ChroniclePerspective.values();
                        perspective = values[(perspective.ordinal() + 1) % values.length];
                        rebuildWidgets();
                    }).variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .bounds(fx, fy, pw, 16)
                    .build());
            addRenderableWidget(CinematicButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - 52, footerButtonY(), 104, 20)
                    .build());
        } else {
            addRenderableWidget(McaButton.create(perspLabel, b -> {
                        var values = dev.otectus.mcaquests.narrative.history.ChroniclePerspective.values();
                        perspective = values[(perspective.ordinal() + 1) % values.length];
                        rebuildWidgets();
                    }).style(McaButton.Style.COMPACT)
                    .bounds(fx, fy, pw, 14)
                    .build());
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
