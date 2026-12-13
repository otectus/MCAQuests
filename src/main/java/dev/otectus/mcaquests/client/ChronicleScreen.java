package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.network.C2SRequestWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChronicleSummary;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The "World Chronicle" tab (2.0.0): displays bounded historical records while explicitly
 * distinguishing confirmed historical facts from witnessed accounts and unverified rumors.
 */
public class ChronicleScreen extends McaQuestsScreen {

    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 4;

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
    protected int extraHeaderHeight() {
        return 18;
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2 - 14);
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

        int fx = wellLeft();
        int fy = headerBandBottom() + 2;
        for (ReliabilityFilter f : ReliabilityFilter.values()) {
            Component label = Component.translatable(f.key);
            int w = Math.min(90, Math.max(48, this.font.width(label) + 12));
            if (fx + w > wellRight()) {
                break;
            }
            McaButton btn = McaButton.create(label, b -> {
                        filter = f;
                        rebuildWidgets();
                    })
                    .style(McaButton.Style.COMPACT)
                    .bounds(fx, fy, w, 14)
                    .build();
            btn.active = f != filter;
            addRenderableWidget(btn);
            fx += w + 4;
        }

        addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                .bounds(centerX() - 50, footerButtonY(), 100, 20)
                .build());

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

    private int cardHeight(ChronicleSummary entry) {
        int h = CARD_PAD * 2;
        h += 11;
        h += CardText.height(this.font, entry.summary(), wrapWidth()) + 2;
        h += 10;
        return h;
    }

    @Override
    public void tick() {
        if (rendered != ClientWorldAffairsData.chronicle()) {
            rebuildWidgets();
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

        beginContentClip(graphics);

        int y = 0;
        for (ChronicleSummary entry : filtered) {
            int ch = cardHeight(entry);
            int top = view.screenY(y);
            boolean rumor = "rumor".equals(entry.reliability()) || "hearsay".equals(entry.reliability());
            Panel.card(graphics, contentLeft(), top, contentWidth(), ch, Panel.CardStyle.RESTING);
            Panel.icon(graphics, rumor ? GuiTextures.ICON_SITUATION : GuiTextures.ICON_BOOK,
                    contentLeft() + CARD_PAD, top + CARD_PAD - 2);

            int textX = contentLeft() + CARD_PAD + 16;
            long day = Math.max(1L, (entry.gameTime() / 24000L) + 1L);
            Component header = Component.translatable(
                            rumor ? "mcaquests.screen.chronicle.rumor_tag" : "mcaquests.screen.chronicle.fact_tag")
                    .copy().withStyle(rumor ? ChatFormatting.ITALIC : ChatFormatting.BOLD)
                    .append(Component.literal(" - ").withStyle(ChatFormatting.GRAY))
                    .append(entry.settlementName())
                    .append(Component.literal("  "))
                    .append(Component.translatable("mcaquests.screen.chronicle.day", day)
                            .withStyle(ChatFormatting.DARK_GRAY));

            graphics.drawString(this.font, header, textX, top + CARD_PAD,
                    rumor ? Palette.WARNING : Palette.HEADING, false);
            int ly = CardText.draw(graphics, this.font, entry.summary(), textX, top + CARD_PAD + 11,
                    wrapWidth(), Palette.TEXT) + 2;
            Component footer = Component.translatable("mcaquests.screen.chronicle.meta",
                    entry.category(), entry.significance());
            graphics.drawString(this.font, footer, textX, ly, Palette.SUBTITLE, false);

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
