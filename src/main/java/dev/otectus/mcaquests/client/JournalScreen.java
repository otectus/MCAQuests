package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.IconButton;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicSearchBox;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.JournalArchiveEntry;
import dev.otectus.mcaquests.network.JournalOutcomeEntry;
import dev.otectus.mcaquests.network.JournalVillageEntry;
import dev.otectus.mcaquests.network.OpenStandingC2SPacket;
import dev.otectus.mcaquests.network.RequestJournalC2SPacket;
import dev.otectus.mcaquests.state.QuestHistory;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Progression Journal & Historical Archive (spec 0.7.0 + protocol 23 outcomes): village standings,
 * global titles, completed quests, and non-completion outcomes (failed, abandoned, declined).
 */
public class JournalScreen extends McaQuestsScreen {

    private static final int BAR_ROW = 8;
    private static final int DEEDS_W = 14;
    private static final int ICON_COL_W = 16;

    public enum HistoryFilter {
        ALL("mcaquests.gui.journal.outcome_filter.all"),
        COMPLETED("mcaquests.gui.journal.outcome_filter.completed"),
        FAILED("mcaquests.gui.journal.outcome_filter.failed"),
        ABANDONED("mcaquests.gui.journal.outcome_filter.abandoned"),
        DECLINED("mcaquests.gui.journal.outcome_filter.declined");

        final String key;

        HistoryFilter(String key) {
            this.key = key;
        }
    }

    private record Row(Component text, int indent, int colour, int height,
                       @Nullable GuiTextures.Sprite icon, @Nullable CinematicTextures.Icon cinematicIcon,
                       @Nullable int[] bar, @Nullable JournalVillageEntry deeds, boolean heading) {

        static Row of(Component text, int indent, int colour, int height) {
            return new Row(text, indent, colour, height, null, null, null, null, false);
        }

        static Row icon(Component text, int indent, int colour, int height,
                        GuiTextures.Sprite icon, CinematicTextures.Icon cinematicIcon) {
            return new Row(text, indent, colour, height, icon, cinematicIcon, null, null, false);
        }

        static Row heading(Component text, GuiTextures.Sprite icon, CinematicTextures.Icon cinematicIcon, int color) {
            return new Row(text, 0, color, 14, icon, cinematicIcon, null, null, true);
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private boolean snapshotRequested;
    private List<JournalVillageEntry> renderedVillages = List.of();
    private List<Component> renderedTitles = List.of();
    private List<JournalArchiveEntry> renderedArchive = List.of();
    private List<JournalOutcomeEntry> renderedOutcomes = List.of();

    @Nullable
    private CinematicSearchBox searchBox;
    private String searchQuery = "";
    private HistoryFilter historyFilter = HistoryFilter.ALL;
    private boolean focusSearchAfterRebuild;

    public JournalScreen() {
        super(Component.translatable("mcaquests.screen.journal.title"));
    }

    @Override
    protected int tabStripHeight() {
        return TAB_H;
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.TAB_JOURNAL;
    }

    @Override
    protected int preferredToolbarHeight(int innerWidth) {
        return solveToolbar(0, 0, innerWidth).totalHeight();
    }

    private CinematicGeometry.ToolbarLayout solveToolbar(int originX, int originY, int maxWidth) {
        Component placeholder = Component.translatable("mcaquests.gui.journal.search_placeholder");
        int minSearchW = this.font != null ? Math.max(84, this.font.width(placeholder) + 24) : 100;
        int maxSearchW = Math.max(minSearchW, Math.min(156, maxWidth / 3));
        HistoryFilter[] filters = HistoryFilter.values();
        int[] chipW = new int[filters.length];
        for (int i = 0; i < filters.length; i++) {
            Component label = Component.translatable(filters[i].key);
            int w = this.font != null
                    ? CinematicButton.requiredWidth(this.font, label, 18, false) : 56;
            chipW[i] = Math.max(34, w);
        }
        return CinematicGeometry.layoutToolbar(originX, originY, maxWidth, minSearchW, maxSearchW, chipW, 0, 18, 3, 4);
    }

    @Override
    protected List<CinematicPrimitives.KeyHint> keyHints() {
        List<CinematicPrimitives.KeyHint> hints = new ArrayList<>(super.keyHints());
        if (GuiTheme.isCinematic()) {
            hints.add(new CinematicPrimitives.KeyHint(
                    Component.translatable("mcaquests.gui.cinematic.hint.key.search").getString(),
                    Component.translatable("mcaquests.gui.cinematic.hint.search")));
        }
        return hints;
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - 4);
    }

    @Override
    protected void init() {
        super.init();
        if (!snapshotRequested) {
            snapshotRequested = true;
            PacketDistributor.sendToServer(new RequestJournalC2SPacket());
        }
        addBookTabs(BookTab.JOURNAL);

        if (GuiTheme.isCinematic()) {
            buildCinematicToolbar();
        } else {
            searchBox = null;
        }

        buildRows();

        if (GuiTheme.isCinematic()) {
            Component backLabel = Component.translatable("mcaquests.button.back");
            int backW = Math.max(96, CinematicButton.requiredWidth(this.font, backLabel, 20, true));
            addRenderableWidget(CinematicButton.create(backLabel, b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - backW / 2, footerButtonY(), backW, 20)
                    .build());
            if (focusSearchAfterRebuild && searchBox != null) {
                focusSearchAfterRebuild = false;
                setFocused(searchBox.widget());
            }
        } else {
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .bounds(centerX() - 50, footerButtonY(), 100, 20)
                    .build());
        }
    }

    private void buildCinematicToolbar() {
        CinematicGeometry.JournalLayout layout = bookLayout();
        CinematicGeometry.Rect bar = layout != null ? layout.toolbar() : null;
        if (bar == null) {
            searchBox = null;
            return;
        }
        CinematicGeometry.ToolbarLayout tb = solveToolbar(bar.x(), bar.y(), bar.width());
        boolean wasFocused = searchBox != null && searchBox.widget().isFocused();
        CinematicGeometry.Rect sr = tb.searchBox();
        if (sr != null) {
            searchBox = new CinematicSearchBox(this.font, sr.x(), sr.y(), sr.width(), sr.height(),
                    Component.translatable("mcaquests.gui.journal.search_placeholder"),
                    searchQuery,
                    text -> {
                        if (!searchQuery.equals(text)) {
                            searchQuery = text;
                            focusSearchAfterRebuild = true;
                            rebuildWidgets();
                        }
                    });
            addRenderableWidget(searchBox.widget());
            if (wasFocused) {
                focusSearchAfterRebuild = true;
            }
        } else {
            searchBox = null;
        }

        HistoryFilter[] filters = HistoryFilter.values();
        for (int i = 0; i < filters.length; i++) {
            HistoryFilter f = filters[i];
            CinematicGeometry.Rect cr = tb.chips()[i];
            Component label = Component.translatable(f.key);
            boolean selected = f == historyFilter;
            addRenderableWidget(CinematicButton.create(label, b -> {
                        historyFilter = f;
                        rebuildWidgets();
                    }).variant(selected ? CinematicButton.Variant.PRIMARY_CYAN
                            : CinematicButton.Variant.COMPACT_CHIP)
                    .bounds(cr.x(), cr.y(), cr.width(), cr.height())
                    .build());
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (renderedVillages != ClientJournalData.villages()
                || renderedTitles != ClientJournalData.globalTitles()
                || renderedArchive != ClientJournalData.archive()
                || renderedOutcomes != ClientJournalData.outcomes()) {
            boolean searchFocused = searchBox != null && searchBox.widget().isFocused();
            rebuildWidgets();
            if (searchFocused && searchBox != null) {
                setFocused(searchBox.widget());
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchBox != null && keyCode == GLFW.GLFW_KEY_SLASH && !hasFocusedTextInput()) {
            setFocused(searchBox.widget());
            return true;
        }
        if (searchBox != null && hasFocusedTextInput() && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            setFocused(null);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void buildRows() {
        rows.clear();
        renderedVillages = ClientJournalData.villages();
        renderedTitles = ClientJournalData.globalTitles();
        renderedArchive = ClientJournalData.archive();
        renderedOutcomes = ClientJournalData.outcomes();

        if (isEmpty()) {
            view.setContentHeight(0);
            return;
        }

        boolean cinematic = GuiTheme.isCinematic();
        String needle = cinematic && searchQuery != null ? searchQuery.trim().toLowerCase(Locale.ROOT) : "";
        int headCol = uiHeadingColor();
        int titleCol = uiTitleColor();
        int textCol = uiTextColor();
        int subCol = uiSubtitleColor();
        int titleBadgeCol = cinematic ? CinematicPalette.PARCHMENT_INFO : Palette.PLAYER_TITLE;

        if (!cinematic || historyFilter == HistoryFilter.ALL) {
            List<JournalVillageEntry> villagesFiltered = renderedVillages.stream()
                    .filter(v -> needle.isEmpty() || v.villageName().getString().toLowerCase(Locale.ROOT).contains(needle)
                            || v.currentTier().getString().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
            if (!villagesFiltered.isEmpty() || needle.isEmpty()) {
                rows.add(Row.heading(section("mcaquests.screen.journal.villages"),
                        GuiTextures.ICON_VILLAGE, CinematicTextures.Icon.SETTLEMENT, headCol));
                if (villagesFiltered.isEmpty()) {
                    rows.add(Row.of(dim("mcaquests.screen.journal.no_villages"), 4, subCol, 11));
                }
                for (JournalVillageEntry village : villagesFiltered) {
                    var tierText = Component.literal("  ").append(village.currentTier());
                    Component styledTier = cinematic
                            ? tierText.withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_READY))
                            : tierText.withStyle(ChatFormatting.GOLD);
                    Component nameLine = village.villageName().copy().append(styledTier);
                    rows.add(new Row(nameLine, 0, titleCol, 12, null, null, null,
                            ClientJournalData.reputationPresent() ? village : null, false));
                    Component repLine = village.nextThreshold() >= 0
                            ? Component.translatable("mcaquests.screen.journal.rep_next",
                                    village.reputation(), village.nextTier(), village.nextThreshold())
                            : Component.translatable("mcaquests.screen.journal.rep_max", village.reputation());
                    int[] bar = village.nextThreshold() > 0
                            ? new int[]{village.reputation(), village.nextThreshold()}
                            : null;
                    rows.add(new Row(repLine, 4, textCol, bar != null ? 10 + BAR_ROW : 10,
                            null, null, bar, null, false));
                    for (Component title : village.titles()) {
                        rows.add(Row.icon(title, 6, titleBadgeCol, 11,
                                GuiTextures.ICON_TITLE, CinematicTextures.Icon.TITLE_STAR));
                    }
                    rows.add(Row.of(Component.empty(), 0, textCol, 4));
                }
            }

            List<Component> titlesFiltered = renderedTitles.stream()
                    .filter(t -> needle.isEmpty() || t.getString().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
            if (!titlesFiltered.isEmpty() || needle.isEmpty()) {
                rows.add(Row.of(Component.empty(), 0, textCol, 4));
                rows.add(Row.heading(section("mcaquests.screen.journal.titles"),
                        GuiTextures.ICON_STAR, CinematicTextures.Icon.TITLE_STAR, headCol));
                if (titlesFiltered.isEmpty()) {
                    rows.add(Row.of(dim("mcaquests.screen.journal.no_titles"), 4, subCol, 11));
                }
                for (Component title : titlesFiltered) {
                    rows.add(Row.icon(title, 6, titleBadgeCol, 11,
                            GuiTextures.ICON_TITLE, CinematicTextures.Icon.TITLE_STAR));
                }
            }
        }

        if (!cinematic || historyFilter == HistoryFilter.ALL || historyFilter == HistoryFilter.COMPLETED) {
            List<JournalArchiveEntry> archiveFiltered = renderedArchive.stream()
                    .filter(e -> needle.isEmpty() || e.questTitle().getString().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
            rows.add(Row.of(Component.empty(), 0, textCol, 4));
            rows.add(Row.heading(section("mcaquests.screen.journal.archive"),
                    GuiTextures.ICON_BOOK, CinematicTextures.Icon.READY_STAR, headCol));
            if (archiveFiltered.isEmpty()) {
                rows.add(Row.of(dim("mcaquests.screen.journal.no_archive"), 4, subCol, 11));
            }
            for (JournalArchiveEntry entry : archiveFiltered) {
                var multText = Component.literal("  x" + entry.count());
                Component styledMult = cinematic
                        ? multText.withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                        : multText.withStyle(ChatFormatting.DARK_GRAY);
                Component line = entry.count() > 1
                        ? entry.questTitle().copy().append(styledMult)
                        : entry.questTitle();
                rows.add(Row.icon(line, 6, cinematic ? CinematicPalette.PARCHMENT_READY : Palette.OBJECTIVE,
                        11, GuiTextures.ICON_CHECK, CinematicTextures.Icon.BOX_CHECKED));
            }
        }

        if (cinematic && historyFilter != HistoryFilter.COMPLETED) {
            List<JournalOutcomeEntry> outcomesFiltered = renderedOutcomes.stream()
                    .filter(o -> matchesOutcomeFilter(o) && (needle.isEmpty()
                            || o.questTitle().getString().toLowerCase(Locale.ROOT).contains(needle)))
                    .toList();
            rows.add(Row.of(Component.empty(), 0, textCol, 4));
            rows.add(Row.heading(section("mcaquests.gui.cinematic.section.history"),
                    GuiTextures.ICON_SCROLL, CinematicTextures.Icon.PAUSED, headCol));
            if (outcomesFiltered.isEmpty()) {
                rows.add(Row.of(dim("mcaquests.gui.journal.outcomes_empty"), 4, subCol, 11));
            }
            for (JournalOutcomeEntry entry : outcomesFiltered) {
                String tagKey = switch (entry.outcome()) {
                    case FAILED -> "mcaquests.gui.journal.outcome.failed";
                    case ABANDONED -> "mcaquests.gui.journal.outcome.abandoned";
                    case DECLINED -> "mcaquests.gui.journal.outcome.declined";
                    case COMPLETED -> "mcaquests.gui.journal.outcome_filter.completed";
                };
                int col = switch (entry.outcome()) {
                    case FAILED -> CinematicPalette.PARCHMENT_URGENT;
                    case ABANDONED -> CinematicPalette.PARCHMENT_WARNING;
                    case DECLINED, COMPLETED -> CinematicPalette.PARCHMENT_INK_MUTED;
                };
                CinematicTextures.Icon icon = switch (entry.outcome()) {
                    case FAILED -> CinematicTextures.Icon.BOX_FAILED;
                    case ABANDONED -> CinematicTextures.Icon.CROSS;
                    case DECLINED, COMPLETED -> CinematicTextures.Icon.PAUSED;
                };
                Component line = entry.questTitle().copy()
                        .append(Component.literal(" - "))
                        .append(Component.translatable(tagKey, entry.count()));
                rows.add(Row.icon(line, 6, col, 11, GuiTextures.ICON_SCROLL, icon));
            }
        }

        int y = 0;
        for (Row row : rows) {
            if (row.deeds() != null) {
                if (cinematic) {
                    CinematicButton link = CinematicButton.create(Component.empty(), b -> openDeeds(row.deeds()))
                            .variant(CinematicButton.Variant.COMPACT_CHIP)
                            .icon(CinematicTextures.Icon.REPUTATION)
                            .bounds(contentRight() - 18, view.screenY(y), 16, 14)
                            .tooltip(Component.translatable("mcaquests.screen.journal.view_deeds"))
                            .build();
                    addScrolledWidget(link, y, 14);
                } else {
                    IconButton link = IconButton.of(contentRight() - DEEDS_W - 2, view.screenY(y),
                            GuiTextures.ICON_REPUTATION,
                            Component.translatable("mcaquests.screen.journal.view_deeds"),
                            Component.translatable("mcaquests.screen.journal.view_deeds"),
                            b -> openDeeds(row.deeds()));
                    link.setWidth(DEEDS_W);
                    link.setHeight(12);
                    addScrolledWidget(link, y, 12);
                }
            }
            y += rowHeight(row);
        }
        view.setContentHeight(y);
    }

    private boolean matchesOutcomeFilter(JournalOutcomeEntry entry) {
        return switch (historyFilter) {
            case ALL -> true;
            case FAILED -> entry.outcome() == QuestHistory.Outcome.FAILED;
            case ABANDONED -> entry.outcome() == QuestHistory.Outcome.ABANDONED;
            case DECLINED -> entry.outcome() == QuestHistory.Outcome.DECLINED;
            case COMPLETED -> false;
        };
    }

    private void openDeeds(JournalVillageEntry village) {
        PacketDistributor.sendToServer(
                new OpenStandingC2SPacket(village.dimension(), village.villageId()));
    }

    private boolean isEmpty() {
        return ClientJournalData.villages().isEmpty()
                && ClientJournalData.globalTitles().isEmpty()
                && ClientJournalData.archive().isEmpty()
                && ClientJournalData.outcomes().isEmpty();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);
        if (searchBox != null) {
            searchBox.renderChrome(graphics, cinematicAlpha(partialTick));
        }

        if (rows.isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.screen.journal.empty"));
            return;
        }

        beginContentClip(graphics);
        int y = 0;
        for (Row row : rows) {
            renderRow(graphics, row, y);
            y += rowHeight(row);
        }
        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!rows.isEmpty()) {
            applyScrolledVisibility();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderRow(GuiGraphics graphics, Row row, int contentY) {
        boolean cinematic = GuiTheme.isCinematic();
        int screenY = view.screenY(contentY);
        int baseX = contentLeft() + row.indent();
        if (row.heading()) {
            if (cinematic) {
                CinematicPrimitives.drawSectionRibbon(graphics, this.font, contentLeft(), screenY, contentWidth(),
                        row.cinematicIcon(), row.text(), cinematicAlpha());
                return;
            }
            // Fix icon clipping inside well scissor: draw icon inside contentLeft() + 2, text at + 18.
            int textX = baseX;
            if (row.icon() != null) {
                Panel.icon(graphics, row.icon(), baseX + 1, screenY - 3);
                textX += ICON_COL_W + 2;
            }
            if (!row.text().getString().isEmpty()) {
                CardText.draw(graphics, this.font, row.text(), textX, screenY,
                        Math.max(20, rowWidth(row) - (textX - baseX)), row.colour());
            }
            Panel.divider(graphics, contentLeft(), screenY + textHeight(row), contentWidth());
            return;
        }

        int textX = baseX;
        if (cinematic && row.cinematicIcon() != null) {
            CinematicNineSlice.blitIcon(graphics, row.cinematicIcon(), baseX + 1, screenY, 10, cinematicAlpha());
            textX += 13;
        } else if (row.icon() != null) {
            Panel.icon(graphics, row.icon(), baseX + 1, screenY - 4);
            textX += ICON_COL_W + 2;
        }
        int drawW = Math.max(20, rowWidth(row) - (textX - baseX));
        if (!row.text().getString().isEmpty()) {
            CardText.draw(graphics, this.font, row.text(), textX, screenY, drawW, row.colour());
        }
        if (row.bar() != null) {
            if (cinematic) {
                CinematicPrimitives.drawProgressBar(graphics, textX, screenY + textHeight(row) + 2,
                        Math.max(20, wrapWidth() - (textX - contentLeft()) - 8),
                        row.bar()[0], row.bar()[1], CinematicTextures.BAR_EMERALD, cinematicAlpha());
            } else {
                Panel.bar(graphics, textX, screenY + textHeight(row) + 2,
                        Math.max(20, wrapWidth() - (textX - contentLeft()) - 8),
                        row.bar()[0], row.bar()[1], GuiTextures.BAR_GREEN);
            }
        }
    }

    private int rowWidth(Row row) {
        return Math.max(1, wrapWidth() - row.indent() - (row.deeds() != null ? DEEDS_W + 6 : 0));
    }

    private int textHeight(Row row) {
        if (row.text().getString().isEmpty()) {
            return 0;
        }
        int iconOffset = (!GuiTheme.isCinematic() && row.icon() != null) ? (ICON_COL_W + 2)
                : (GuiTheme.isCinematic() && !row.heading() && row.cinematicIcon() != null) ? 13 : 0;
        return CardText.height(this.font, row.text(), Math.max(20, rowWidth(row) - iconOffset));
    }

    private int rowHeight(Row row) {
        int decoration = row.bar() != null ? BAR_ROW + 2 : row.heading() ? 4 : 1;
        return Math.max(row.height(), textHeight(row) + decoration);
    }

    private Component section(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.BOLD);
    }

    private Component dim(String key) {
        var text = Component.translatable(key);
        return GuiTheme.isCinematic()
                ? text.withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : text.withStyle(ChatFormatting.GRAY);
    }
}
