package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.IconButton;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicConfirmScreen;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicScrollbar;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicSearchBox;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTabButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.map.ClientMapWaypointRegistry;
import dev.otectus.mcaquests.network.C2SSelectQuestChoicePacket;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.ProjectObjectiveLine;
import dev.otectus.mcaquests.network.QuestAbandonFromLogC2SPacket;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.network.QuestTrackC2SPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.project.ProjectLogEntry;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import dev.otectus.mcaquests.quest.guidance.ActiveGuidance;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Adventurer's Journal / Quest Log (spec section 21), rendering in CINEMATIC two-pane spread
 * (with search, category filters, sorting, storyline metadata, branching decisions, and confirm
 * modal) or legacy CLASSIC stacked list mode.
 */
public class QuestLogScreen extends McaQuestsScreen {

    private static final String BULLET = ObjectiveGlyphs.GUTTER;
    private static final int CARD_PAD = 5;
    private static final int CARD_GAP = 4;
    private static final int ABANDON_W = 60;
    private static final int ABANDON_H = 12;
    private static final int TRACK_W = 12;
    private static final int TRACK_GAP = 3;
    private static final int SIDE_W = TRACK_W;

    public enum FilterMode {
        ALL("mcaquests.gui.journal.filter.all"),
        READY("mcaquests.gui.journal.filter.ready"),
        ACTIVE("mcaquests.gui.journal.filter.active"),
        TIMED("mcaquests.gui.journal.filter.timed");

        final String key;

        FilterMode(String key) {
            this.key = key;
        }
    }

    public enum SortMode {
        URGENCY("mcaquests.gui.journal.sort.urgency"),
        NAME("mcaquests.gui.journal.sort.name"),
        GIVER("mcaquests.gui.journal.sort.giver");

        final String key;

        SortMode(String key) {
            this.key = key;
        }
    }

    private enum Control {
        ABANDON, TRACK, DETAIL, COPY, WAYPOINT, AREA
    }

    private record ControlKey(UUID villagerUuid, ResourceLocation questId, Control control) {
    }

    private record ListHitbox(String instanceKey, boolean project, int contentY, int height) {
    }

    private List<QuestLogEntry> rendered = List.of();
    private List<ProjectLogEntry> renderedProjects = List.of();
    @Nullable
    private JournalLayoutKey renderedLayoutKey;
    private boolean affairsRequested;
    private final Map<ControlKey, AbstractWidget> controls = new LinkedHashMap<>();
    private final Map<String, AbstractWidget> actionWidgets = new LinkedHashMap<>();
    private final List<JournalLayoutKey.RowBand> classicRowBands = new ArrayList<>();

    @Nullable
    private final Screen parent;
    private String mapSelectedQuest;
    private final Map<String, AbstractWidget> projectFocusControls = new LinkedHashMap<>();

    // CINEMATIC journal state (preserved cleanly across ticks / rebuilds)
    @Nullable
    private CinematicGeometry.JournalLayout journalLayout;
    private final ScrollView listView = new ScrollView();
    private final CinematicScrollbar listScrollbar = new CinematicScrollbar();
    private final CinematicScrollbar detailScrollbar = new CinematicScrollbar();
    private final List<ListHitbox> listHitboxes = new ArrayList<>();
    @Nullable
    private CinematicSearchBox searchBox;
    private String searchQuery = "";
    private FilterMode filterMode = FilterMode.ALL;
    private SortMode sortMode = SortMode.URGENCY;
    @Nullable
    private String selectedInstanceKey;
    private List<QuestLogEntry> filteredEntries = List.of();
    private List<ProjectLogEntry> filteredProjects = List.of();
    private boolean focusSearchAfterRebuild;

    private GuidanceMode renderedMode = GuidanceMode.AUTO;
    private List<Component> renderedNotices = List.of();

    public QuestLogScreen() {
        this(null, null);
    }

    public QuestLogScreen(@Nullable Screen parent, @Nullable String focusInstanceKey) {
        super(Component.translatable("mcaquests.screen.log.title"));
        this.parent = parent;
        if (focusInstanceKey != null) {
            this.selectedInstanceKey = focusInstanceKey;
            ClientQuestData.active().stream().filter(entry -> entry.instanceKey().equals(focusInstanceKey))
                    .findFirst().ifPresent(entry -> selectMapQuest(entry.instanceKey()));
            ClientProjectData.projects().stream().filter(project -> project.instanceKey().equals(focusInstanceKey))
                    .findFirst().ifPresent(project -> selectMapQuest(project.instanceKey()));
        }
    }

    public void selectMapQuest(String key) {
        this.mapSelectedQuest = key;
        this.selectedInstanceKey = key;
    }

    @Override
    public void onClose() {
        if (parent != null && this.minecraft != null) {
            this.minecraft.setScreen(parent);
            return;
        }
        super.onClose();
    }

    @Override
    protected int tabStripHeight() {
        return TAB_H;
    }

    @Override
    protected boolean usesDefaultParchmentWell() {
        return !GuiTheme.isCinematic();
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.TAB_QUESTS;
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

    @Override
    protected int panelWidth() {
        return journalLayout != null ? journalLayout.window().width() : super.panelWidth();
    }

    @Override
    protected int panelHeight() {
        return journalLayout != null ? journalLayout.window().height() : super.panelHeight();
    }

    @Override
    protected int leftPos() {
        return journalLayout != null ? journalLayout.window().x() : super.leftPos();
    }

    @Override
    protected int topPos() {
        return journalLayout != null ? journalLayout.window().y() : super.topPos();
    }

    @Override
    protected int centerX() {
        return journalLayout != null ? journalLayout.window().centerX() : super.centerX();
    }

    @Override
    protected int wellLeft() {
        return journalLayout != null ? journalLayout.detailPane().x() : super.wellLeft();
    }

    @Override
    protected int wellRight() {
        return journalLayout != null ? journalLayout.detailPane().right() : super.wellRight();
    }

    @Override
    protected int wellTop() {
        return journalLayout != null ? journalLayout.detailPane().y() : super.wellTop();
    }

    @Override
    protected int wellBottom() {
        return journalLayout != null ? journalLayout.detailPane().bottom() : super.wellBottom();
    }

    @Override
    protected int contentLeft() {
        return journalLayout != null ? journalLayout.detailViewport().x() : super.contentLeft();
    }

    @Override
    protected int contentRight() {
        return journalLayout != null ? journalLayout.detailViewport().right() : super.contentRight();
    }

    @Override
    protected int contentTop() {
        return journalLayout != null ? journalLayout.detailViewport().y() : super.contentTop();
    }

    @Override
    protected int contentBottom() {
        return journalLayout != null ? journalLayout.detailViewport().bottom() : super.contentBottom();
    }

    @Override
    protected int footerButtonY() {
        return journalLayout != null ? journalLayout.footerBar().y() + 1 : super.footerButtonY();
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2);
    }

    private int titleWidth(QuestLogEntry entry) {
        int side = sideButtonCount(entry) * (SIDE_W + TRACK_GAP);
        return Math.max(1, wrapWidth() - ABANDON_W - TRACK_W - TRACK_GAP - side - 6);
    }

    private static boolean hasMapActions() {
        return ClientMapWaypointRegistry.backends().stream().anyMatch(b -> b.isUsable() || b.supportsNavigation());
    }

    private static int sideButtonCount(QuestLogEntry entry) {
        int area = (entry.hasArea() ? 1 : 0) + 1;
        if (drawableDestination(entry).isEmpty()) {
            return area;
        }
        return (hasMapActions() ? 2 : 1) + area;
    }

    private static Optional<ActiveGuidance> drawableDestination(QuestLogEntry entry) {
        return destination(entry).filter(g -> g.target().kind() != GuidanceKind.INSTRUCTION);
    }

    @Override
    protected void init() {
        super.init();
        if (!affairsRequested) {
            affairsRequested = true;
            QuestNetwork.CHANNEL.sendToServer(new dev.otectus.mcaquests.network.C2SRequestWorldAffairsPacket());
        }
        rendered = ClientQuestData.active();
        renderedNotices = ClientGuidanceData.notices();
        renderedProjects = ClientProjectData.projects();
        controls.clear();
        actionWidgets.clear();
        classicRowBands.clear();

        if (GuiTheme.isCinematic()) {
            int titleW = this.font != null ? this.font.width(this.title) : 90;
            journalLayout = CinematicGeometry.computeJournal(
                    this.width, this.height, GuiTheme.scaleFactor(), GuiTheme.showKeyHints(),
                    true, true, titleW);
            view.setViewport(journalLayout.detailViewport().y(), journalLayout.detailViewport().bottom());
            listView.setViewport(journalLayout.listViewport().y(), journalLayout.listViewport().bottom());
            initCinematic();
            renderedLayoutKey = computeLayoutKey();
            dev.otectus.mcaquests.debug.PerfTelemetry.recordJournalLayoutRecompute();
            return;
        }

        journalLayout = null;
        searchBox = null;
        initClassic();
        renderedLayoutKey = computeLayoutKey();
        dev.otectus.mcaquests.debug.PerfTelemetry.recordJournalLayoutRecompute();
    }

    private void initCinematic() {
        CinematicGeometry.JournalLayout layout = journalLayout;
        if (layout == null) {
            return;
        }
        addCinematicTabs(layout);
        buildToolbar(layout);
        applyFilterAndSort();

        if (layout.splitPane()) {
            buildSplitPaneContent(layout);
        } else {
            buildSinglePaneCinematicContent();
        }
        buildCinematicFooter(layout);

        if (focusSearchAfterRebuild && searchBox != null) {
            focusSearchAfterRebuild = false;
            setFocused(searchBox.widget());
        }
    }

    private void addCinematicTabs(CinematicGeometry.JournalLayout layout) {
        CinematicGeometry.Rect strip = layout.tabStrip();
        boolean hasRail = CrossModJournalRail.hasCompanionJournal();
        int railReserve = hasRail ? 96 : 0;
        int availW = Math.max(100, strip.width() - railReserve);
        int gap = 4;
        int tabCount = BookTab.values().length;
        int tabW = Math.max(24, Math.min(96, (availW - (tabCount - 1) * gap) / tabCount));
        int x = strip.x();
        for (BookTab tab : BookTab.values()) {
            boolean selected = tab == BookTab.LOG;
            int badge = tab == BookTab.LOG ? rendered.size() : 0;
            CinematicTabButton btn = new CinematicTabButton(x, strip.y(), tabW, strip.height(), tab.title(),
                    tab.cinematicIcon(), selected, badge, b -> {
                if (!selected && this.minecraft != null) {
                    this.minecraft.setScreen(switch (tab) {
                        case LOG -> new QuestLogScreen();
                        case OPPORTUNITIES -> new OpportunitiesScreen();
                        case JOURNAL -> new JournalScreen();
                        case CHRONICLE -> new ChronicleScreen();
                    });
                }
            });
            btn.setTooltip(Tooltip.create(tab.title()));
            addRenderableWidget(btn);
            x += tabW + gap;
        }
        if (hasRail) {
            CrossModJournalRail.attachSwitcherIfPresent(this, x + 4, strip.y() + 1);
        }
    }

    private void buildToolbar(CinematicGeometry.JournalLayout layout) {
        CinematicGeometry.Rect bar = layout.toolbar();
        if (bar == null) {
            searchBox = null;
            return;
        }
        int searchW = Math.max(70, Math.min(132, bar.width() / 3));
        boolean wasFocused = searchBox != null && searchBox.widget().isFocused();
        searchBox = new CinematicSearchBox(this.font, bar.x(), bar.y(), searchW, 18,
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

        int fx = bar.x() + searchW + 6;
        int rightLimit = bar.right();

        Component sortLabel = Component.translatable(sortMode.key);
        int sortW = Math.min(98, Math.max(54, this.font.width(sortLabel) + 16));
        if (fx + sortW <= rightLimit) {
            int sx = rightLimit - sortW;
            addRenderableWidget(CinematicButton.create(sortLabel, b -> {
                        SortMode[] vals = SortMode.values();
                        sortMode = vals[(sortMode.ordinal() + 1) % vals.length];
                        rebuildWidgets();
                    }).variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .bounds(sx, bar.y(), sortW, 18)
                    .build());
            rightLimit = sx - 4;
        }

        for (FilterMode mode : FilterMode.values()) {
            Component label = Component.translatable(mode.key);
            int w = Math.min(62, Math.max(32, this.font.width(label) + 10));
            if (fx + w > rightLimit) {
                break;
            }
            boolean activeFilter = mode == filterMode;
            CinematicButton chip = CinematicButton.create(label, b -> {
                        filterMode = mode;
                        rebuildWidgets();
                    }).variant(activeFilter ? CinematicButton.Variant.PRIMARY_CYAN
                            : CinematicButton.Variant.COMPACT_CHIP)
                    .bounds(fx, bar.y(), w, 18)
                    .build();
            addRenderableWidget(chip);
            fx += w + 3;
        }
    }

    private void applyFilterAndSort() {
        String needle = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        long gameTime = this.minecraft != null && this.minecraft.level != null
                ? this.minecraft.level.getGameTime() : 0L;

        List<QuestLogEntry> qList = new ArrayList<>();
        for (QuestLogEntry e : rendered) {
            if (!matchesQuestFilter(e) || !matchesQuery(needle, e)) {
                continue;
            }
            qList.add(e);
        }
        Comparator<QuestLogEntry> cmp = switch (sortMode) {
            case URGENCY -> Comparator.<QuestLogEntry>comparingInt(e -> e.ready() ? 0 : (e.tracked() ? 1 : 2))
                    .thenComparingLong(e -> e.deadlineGameTime().orElse(Long.MAX_VALUE) - gameTime)
                    .thenComparing(e -> e.title().getString(), String.CASE_INSENSITIVE_ORDER);
            case NAME -> Comparator.comparing(e -> e.title().getString(), String.CASE_INSENSITIVE_ORDER);
            case GIVER -> Comparator.comparing(e -> e.giverName().getString(), String.CASE_INSENSITIVE_ORDER);
        };
        qList.sort(cmp);
        filteredEntries = List.copyOf(qList);

        List<ProjectLogEntry> pList = new ArrayList<>();
        for (ProjectLogEntry p : renderedProjects) {
            if (filterMode == FilterMode.READY || filterMode == FilterMode.TIMED) {
                continue;
            }
            if (needle.isEmpty() || p.title().getString().toLowerCase(Locale.ROOT).contains(needle)
                    || p.sponsorLabel().getString().toLowerCase(Locale.ROOT).contains(needle)) {
                pList.add(p);
            }
        }
        filteredProjects = List.copyOf(pList);

        // Ensure valid selection in split-pane mode
        boolean selectionValid = false;
        if (selectedInstanceKey != null) {
            for (QuestLogEntry e : filteredEntries) {
                if (e.instanceKey().equals(selectedInstanceKey)) {
                    selectionValid = true;
                    break;
                }
            }
            if (!selectionValid) {
                for (ProjectLogEntry p : filteredProjects) {
                    if (p.instanceKey().equals(selectedInstanceKey)) {
                        selectionValid = true;
                        break;
                    }
                }
            }
        }
        if (!selectionValid) {
            if (!filteredEntries.isEmpty()) {
                selectedInstanceKey = filteredEntries.get(0).instanceKey();
            } else if (!filteredProjects.isEmpty()) {
                selectedInstanceKey = filteredProjects.get(0).instanceKey();
            } else {
                selectedInstanceKey = null;
            }
        }
    }

    private boolean matchesQuestFilter(QuestLogEntry entry) {
        return switch (filterMode) {
            case ALL -> true;
            case READY -> entry.ready();
            case ACTIVE -> !entry.ready() && !entry.suspended();
            case TIMED -> entry.deadlineGameTime().isPresent();
        };
    }

    private static boolean matchesQuery(String needle, QuestLogEntry entry) {
        if (needle.isEmpty()) {
            return true;
        }
        if (entry.title().getString().toLowerCase(Locale.ROOT).contains(needle)
                || entry.giverName().getString().toLowerCase(Locale.ROOT).contains(needle)
                || entry.description().getString().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        for (CardObjective obj : entry.objectives()) {
            if (obj.text().getString().toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private void buildSplitPaneContent(CinematicGeometry.JournalLayout layout) {
        listHitboxes.clear();
        int ly = noticesHeight();
        int listW = layout.listViewport().width();
        int cardTextW = Math.max(24, listW - 22);
        for (QuestLogEntry entry : filteredEntries) {
            int ch = measureLeftQuestCard(entry, cardTextW);
            listHitboxes.add(new ListHitbox(entry.instanceKey(), false, ly, ch));
            ly += ch + 4;
        }
        if (!filteredProjects.isEmpty()) {
            ly += 14;
            for (ProjectLogEntry proj : filteredProjects) {
                int ch = measureLeftProjectCard(proj, cardTextW);
                listHitboxes.add(new ListHitbox(proj.instanceKey(), true, ly, ch));
                ly += ch + 4;
            }
        }
        listView.setContentHeight(Math.max(0, ly - 2));

        // Right detail pane widgets (inside `view`)
        int dy = 4;
        QuestLogEntry selectedQuest = findSelectedQuest();
        ProjectLogEntry selectedProject = selectedQuest == null ? findSelectedProject() : null;
        if (selectedQuest != null) {
            dy = layoutDetailQuest(selectedQuest, layout.detailViewport(), dy);
        } else if (selectedProject != null) {
            dy = layoutDetailProject(selectedProject, layout.detailViewport(), dy);
        }
        view.setContentHeight(Math.max(0, dy));
    }

    private int measureLeftQuestCard(QuestLogEntry entry, int textW) {
        int h = 10;
        h += CardText.height(this.font, entry.title(), textW);
        h += CardText.height(this.font, entry.giverName(), textW);
        if (entry.ready() || entry.deadlineGameTime().isPresent() || entry.suspended()) {
            h += 10;
        }
        return Math.max(28, h);
    }

    private int measureLeftProjectCard(ProjectLogEntry project, int textW) {
        int h = 10;
        h += CardText.height(this.font, project.title(), textW);
        h += CardText.height(this.font, project.phaseLabel(), textW);
        return Math.max(26, h);
    }

    private int layoutDetailQuest(QuestLogEntry entry, CinematicGeometry.Rect vp, int startY) {
        int y = startY;
        int w = Math.max(60, vp.width() - 8);
        y += CardText.height(this.font, entry.title(), Math.max(40, w - 20)) + 2;
        y += CardText.height(this.font, entry.giverName(), w) + 2;
        if (!entry.chainLabel().getString().isEmpty()) {
            y += 12;
        }
        if (entry.ready() || entry.suspended() || entry.deadlineGameTime().isPresent()) {
            y += 12;
        }
        y += 8; // divider

        if (!entry.description().getString().isEmpty()) {
            y += CardText.height(this.font, entry.description(), w) + 6;
        }

        if (!entry.objectives().isEmpty()) {
            y += 18; // Objectives ribbon
            for (CardObjective objective : entry.objectives()) {
                y += Math.max(12, CardText.height(this.font, objectiveText(objective), Math.max(40, w - 26))) + 2;
                if (showsBar(objective)) {
                    y += 9;
                }
            }
            y += 4;
        }

        for (Component line : nextLine(entry).stream().toList()) {
            y += CardText.height(this.font, line, w) + 2;
        }
        for (Component line : destinationLine(entry).stream().toList()) {
            y += CardText.height(this.font, line, w) + 2;
        }
        for (Component note : entry.notes()) {
            y += CardText.height(this.font, note, Math.max(40, w - 8)) + 2;
        }
        if (showContext()) {
            for (Component context : entry.townsteadContext()) {
                y += CardText.height(this.font, context, Math.max(40, w - 8)) + 2;
            }
        }

        if (!entry.rewards().isEmpty()) {
            y += 18; // Rewards ribbon
            y += CardText.height(this.font, joinRewards(entry.rewards()), w) + 6;
        }

        var pendingChoicesOpt = ClientWorldAffairsData.pendingChoicesFor(entry.instanceKey());
        List<ChoiceEntry> choices = pendingChoicesOpt.map(
                dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices::choices).orElse(List.of());
        String expectedNodeId = pendingChoicesOpt.map(
                dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices::currentNodeId).orElse("");
        if (!choices.isEmpty() && !expectedNodeId.isBlank()) {
            y += 18; // Decisions ribbon
            for (ChoiceEntry choice : choices) {
                CinematicButton choiceBtn = CinematicButton.create(choice.label(),
                                b -> QuestNetwork.CHANNEL.sendToServer(
                                        new C2SSelectQuestChoicePacket(entry.instanceKey(), expectedNodeId, choice.choiceId())))
                        .variant(CinematicButton.Variant.PRIMARY_CYAN)
                        .icon(CinematicTextures.Icon.BRANCH_FORK)
                        .active(choice.available())
                        .tooltip(!choice.available() && !choice.unavailableReason().getString().isEmpty()
                                ? choice.unavailableReason() : choice.tooltip())
                        .bounds(vp.x() + 4, view.screenY(y), Math.min(200, w), 20)
                        .build();
                addScrolledWidget(choiceBtn, y, 20);
                actionWidgets.put(JournalLayoutKey.actionId("choice", entry.instanceKey(),
                        expectedNodeId + ":" + choice.choiceId()), choiceBtn);
                y += 23;
            }
        }

        y += 4;
        y = addDetailActionButtons(entry, vp, y, w);
        return y + 4;
    }

    private int addDetailActionButtons(QuestLogEntry entry, CinematicGeometry.Rect vp, int startY, int w) {
        List<ActionSpec> specs = new ArrayList<>();
        boolean tracked = entry.tracked();
        specs.add(new ActionSpec(
                Component.translatable(tracked ? "mcaquests.button.untrack" : "mcaquests.button.track"),
                Component.translatable(tracked ? "mcaquests.tooltip.untrack" : "mcaquests.tooltip.track"),
                tracked ? CinematicButton.Variant.SECONDARY_BRONZE : CinematicButton.Variant.PRIMARY_CYAN,
                CinematicTextures.Icon.COMPASS,
                () -> QuestNetwork.CHANNEL.sendToServer(tracked
                        ? QuestTrackC2SPacket.auto()
                        : QuestTrackC2SPacket.focus(entry.villagerUuid(), entry.questId()))));
        specs.add(new ActionSpec(
                Component.translatable("mcaquests.detail.section.help"),
                Component.translatable("mcaquests.tooltip.details"),
                CinematicButton.Variant.SECONDARY_BRONZE,
                CinematicTextures.Icon.SCROLL_CREST,
                () -> {
                    if (this.minecraft != null) {
                        this.minecraft.setScreen(new QuestDetailScreen(this, entry.instanceKey()));
                    }
                }));
        drawableDestination(entry).ifPresent(guidance -> {
            specs.add(new ActionSpec(
                    Component.translatable("mcaquests.detail.button.copy"),
                    Component.translatable("mcaquests.tooltip.copy_coords"),
                    CinematicButton.Variant.SECONDARY_BRONZE,
                    CinematicTextures.Icon.COMPASS,
                    () -> copyCoordinates(guidance.target())));
            if (hasMapActions()) {
                specs.add(new ActionSpec(
                        Component.translatable("mcaquests.detail.button.map"),
                        Component.translatable("mcaquests.atlas.actions"),
                        CinematicButton.Variant.SECONDARY_BRONZE,
                        CinematicTextures.Icon.MAP_PIN,
                        () -> addWaypoint(guidance)));
            }
        });
        if (entry.hasArea()) {
            String areaKey = BuildAreaClient.questKey(entry.villagerUuid(), entry.questId());
            boolean showing = BuildAreaClient.isShowing(areaKey);
            specs.add(new ActionSpec(
                    Component.translatable("mcaquests.detail.button.area"),
                    Component.translatable(showing ? "mcaquests.tooltip.hide_area" : "mcaquests.tooltip.show_area"),
                    CinematicButton.Variant.SECONDARY_BRONZE,
                    CinematicTextures.Icon.SETTLEMENT,
                    () -> {
                        if (BuildAreaClient.isShowing(areaKey)) {
                            BuildAreaClient.clear();
                        } else {
                            BuildAreaClient.expect(areaKey);
                            QuestNetwork.CHANNEL.sendToServer(new dev.otectus.mcaquests.network
                                    .QuestAreaRequestC2SPacket(entry.villagerUuid(), entry.questId()));
                        }
                        rebuildWidgets();
                    }));
        }
        specs.add(new ActionSpec(
                Component.translatable("mcaquests.button.abandon"),
                Component.translatable("mcaquests.tooltip.abandon"),
                CinematicButton.Variant.DANGER_ARMED,
                CinematicTextures.Icon.CROSS,
                () -> confirmAbandon(entry)));

        int x = vp.x() + 4;
        int y = startY;
        int gap = 4;
        int rowH = 20;
        for (ActionSpec spec : specs) {
            int btnW = Math.min(Math.max(58, this.font.width(spec.label()) + 22), w);
            if (x > vp.x() + 4 && x + btnW > vp.x() + 4 + w) {
                x = vp.x() + 4;
                y += rowH + 4;
            }
            CinematicButton btn = CinematicButton.create(spec.label(), b -> spec.action().run())
                    .variant(spec.variant())
                    .icon(spec.icon())
                    .tooltip(spec.tooltip())
                    .bounds(x, view.screenY(y), btnW, rowH)
                    .build();
            addScrolledWidget(btn, y, rowH);
            x += btnW + gap;
        }
        return y + rowH + 2;
    }

    private record ActionSpec(Component label, Component tooltip, CinematicButton.Variant variant,
                              CinematicTextures.Icon icon, Runnable action) {
    }

    private int layoutDetailProject(ProjectLogEntry project, CinematicGeometry.Rect vp, int startY) {
        int w = Math.max(60, vp.width() - 8);
        int y = startY;
        y += CardText.height(this.font, projectTitleLine(project), w) + 12;
        if (project.pausedReason().isPresent()) {
            y += CardText.height(this.font, pausedLine(project), w) + 2;
        }
        for (Component line : projectNext(project).stream().toList()) {
            y += CardText.height(this.font, line, w) + 2;
        }
        for (ProjectObjectiveLine line : project.objectives()) {
            y += CardText.heightBulleted(this.font, BULLET, projectObjectiveLabel(line), w) + 9;
            if (line.yourContribution() > 0) {
                y += 10;
            }
        }
        if (!project.instanceKey().isEmpty()) {
            y += 6;
            String focused = ClientGuidanceData.mode() == GuidanceMode.FOCUS
                    ? ClientGuidanceData.primaryTask().map(task -> task.instanceKey()).orElse("") : "";
            boolean following = project.instanceKey().equals(focused);
            CinematicButton followBtn = CinematicButton.create(
                            Component.translatable(following ? "mcaquests.button.untrack" : "mcaquests.button.track"),
                            b -> QuestNetwork.CHANNEL.sendToServer(following ? QuestTrackC2SPacket.auto()
                                    : QuestTrackC2SPacket.project(project.instanceKey(), "")))
                    .variant(following ? CinematicButton.Variant.SECONDARY_BRONZE : CinematicButton.Variant.PRIMARY_CYAN)
                    .icon(CinematicTextures.Icon.COMPASS)
                    .bounds(vp.x() + 4, view.screenY(y), 86, 20)
                    .build();
            addScrolledWidget(followBtn, y, 20);
            CinematicButton detailsBtn = CinematicButton.create(
                            Component.translatable("mcaquests.detail.section.help"),
                            b -> {
                                if (this.minecraft != null) {
                                    this.minecraft.setScreen(new QuestDetailScreen(this, project.instanceKey()));
                                }
                            })
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.SCROLL_CREST)
                    .bounds(vp.x() + 94, view.screenY(y), 80, 20)
                    .build();
            addScrolledWidget(detailsBtn, y, 20);
            y += 24;
        }
        return y;
    }

    private void buildSinglePaneCinematicContent() {
        int y = noticesHeight();
        for (QuestLogEntry entry : filteredEntries) {
            int buttonY = y + CARD_PAD - 1;
            CinematicButton abandon = CinematicButton.create(Component.translatable("mcaquests.button.abandon"),
                            b -> confirmAbandon(entry))
                    .variant(CinematicButton.Variant.DANGER_ARMED)
                    .bounds(contentRight() - CARD_PAD - ABANDON_W, view.screenY(buttonY), ABANDON_W, 14)
                    .tooltip(Component.translatable("mcaquests.tooltip.abandon"))
                    .build();
            addControl(entry, Control.ABANDON, abandon, buttonY);

            boolean tracked = entry.tracked();
            CinematicButton track = CinematicButton.create(Component.empty(),
                            b -> QuestNetwork.CHANNEL.sendToServer(tracked
                                    ? QuestTrackC2SPacket.auto()
                                    : QuestTrackC2SPacket.focus(entry.villagerUuid(), entry.questId())))
                    .variant(tracked ? CinematicButton.Variant.PRIMARY_CYAN : CinematicButton.Variant.COMPACT_CHIP)
                    .icon(CinematicTextures.Icon.COMPASS)
                    .bounds(contentRight() - CARD_PAD - ABANDON_W - TRACK_GAP - 16, view.screenY(buttonY), 16, 14)
                    .tooltip(Component.translatable(tracked ? "mcaquests.tooltip.untrack" : "mcaquests.tooltip.track"))
                    .build();
            addControl(entry, Control.TRACK, track, buttonY);
            int cardH = entryHeight(entry);
            classicRowBands.add(new JournalLayoutKey.RowBand(entry.instanceKey(), y, cardH));
            y += cardH + CARD_GAP;
        }
        projectButtons(y);
        view.setContentHeight(y + projectsHeight(filteredProjects));
    }

    private void buildCinematicFooter(CinematicGeometry.JournalLayout layout) {
        CinematicGeometry.Rect footer = layout.footerBar();
        GuidanceMode mode = ClientGuidanceData.mode();
        renderedMode = mode;
        Component modeLabel = Component.translatable(switch (mode) {
            case AUTO -> "mcaquests.guide.mode.button.auto";
            case FOCUS -> "mcaquests.guide.mode.button.focus";
            case OFF -> "mcaquests.guide.mode.button.off";
        });
        int modeW = Math.min(130, Math.max(60, this.font.width(modeLabel) + 16));
        addRenderableWidget(CinematicButton.create(modeLabel, b -> QuestNetwork.CHANNEL.sendToServer(
                        mode == GuidanceMode.AUTO ? QuestTrackC2SPacket.off() : QuestTrackC2SPacket.auto()))
                .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                .icon(CinematicTextures.Icon.COMPASS)
                .bounds(footer.x(), footer.y(), modeW, 20)
                .tooltip(Component.translatable(switch (mode) {
                    case AUTO -> "mcaquests.guide.mode.tooltip.auto";
                    case FOCUS -> "mcaquests.guide.mode.tooltip.focus";
                    case OFF -> "mcaquests.guide.mode.tooltip.off";
                }))
                .build());

        int backW = 96;
        addRenderableWidget(CinematicButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                .icon(CinematicTextures.Icon.CROSS)
                .bounds(footer.right() - backW, footer.y(), backW, 20)
                .build());
    }

    @Nullable
    private QuestLogEntry findSelectedQuest() {
        if (selectedInstanceKey == null) {
            return null;
        }
        for (QuestLogEntry entry : filteredEntries) {
            if (entry.instanceKey().equals(selectedInstanceKey)) {
                return entry;
            }
        }
        return null;
    }

    @Nullable
    private ProjectLogEntry findSelectedProject() {
        if (selectedInstanceKey == null) {
            return null;
        }
        for (ProjectLogEntry p : filteredProjects) {
            if (p.instanceKey().equals(selectedInstanceKey)) {
                return p;
            }
        }
        return null;
    }

    private void initClassic() {
        int y = noticesHeight();
        for (QuestLogEntry entry : rendered) {
            int buttonY = y + CARD_PAD - 1;
            McaButton abandon = McaButton.create(Component.translatable("mcaquests.button.abandon"),
                            b -> confirmAbandon(entry))
                    .style(McaButton.Style.COMPACT)
                    .bounds(contentRight() - CARD_PAD - ABANDON_W, view.screenY(buttonY),
                            ABANDON_W, ABANDON_H)
                    .tooltip(Component.translatable("mcaquests.tooltip.abandon"))
                    .build();
            addControl(entry, Control.ABANDON, abandon, buttonY);

            boolean tracked = entry.tracked();
            IconButton track = new IconButton(
                    contentRight() - CARD_PAD - ABANDON_W - TRACK_GAP - TRACK_W, view.screenY(buttonY),
                    TRACK_W, ABANDON_H,
                    Component.translatable(tracked ? "mcaquests.button.untrack" : "mcaquests.button.track"),
                    tracked ? GuiTextures.ICON_DOT : GuiTextures.ICON_COMPASS,
                    IconButton.Look.BUTTON,
                    b -> QuestNetwork.CHANNEL.sendToServer(tracked
                            ? QuestTrackC2SPacket.auto()
                            : QuestTrackC2SPacket.focus(entry.villagerUuid(), entry.questId())));
            track.setTooltip(Tooltip.create(Component.translatable(
                    tracked ? "mcaquests.tooltip.untrack" : "mcaquests.tooltip.track")));
            addControl(entry, Control.TRACK, track, buttonY);

            int sideX = contentRight() - CARD_PAD - ABANDON_W - TRACK_GAP - TRACK_W;
            sideX -= TRACK_GAP + SIDE_W;
            IconButton details = new IconButton(sideX, view.screenY(buttonY), SIDE_W, ABANDON_H,
                    Component.translatable("mcaquests.tooltip.details"), GuiTextures.ICON_SCROLL,
                    IconButton.Look.BUTTON,
                    b -> this.minecraft.setScreen(new QuestDetailScreen(this, entry.instanceKey())));
            details.setTooltip(Tooltip.create(Component.translatable("mcaquests.tooltip.details")));
            addControl(entry, Control.DETAIL, details, buttonY);
            for (ActiveGuidance guidance : drawableDestination(entry).stream().toList()) {
                sideX -= TRACK_GAP + SIDE_W;
                IconButton copy = new IconButton(sideX, view.screenY(buttonY), SIDE_W, ABANDON_H,
                        Component.translatable("mcaquests.tooltip.copy_coords"),
                        GuiTextures.ICON_DISTANCE, IconButton.Look.BUTTON,
                        b -> drawableDestination(entry).ifPresent(current -> copyCoordinates(current.target())));
                copy.setTooltip(Tooltip.create(Component.translatable("mcaquests.tooltip.copy_coords")));
                addControl(entry, Control.COPY, copy, buttonY);

                if (!hasMapActions()) {
                    continue;
                }
                sideX -= TRACK_GAP + SIDE_W;
                Component pinTooltip = Component.translatable("mcaquests.atlas.actions");
                IconButton waypoint = new IconButton(sideX, view.screenY(buttonY), SIDE_W, ABANDON_H,
                        pinTooltip, GuiTextures.ICON_STAR, IconButton.Look.BUTTON,
                        b -> drawableDestination(entry).ifPresent(this::addWaypoint));
                waypoint.setTooltip(Tooltip.create(pinTooltip));
                addControl(entry, Control.WAYPOINT, waypoint, buttonY);
            }
            if (entry.hasArea()) {
                sideX -= TRACK_GAP + SIDE_W;
                String key = BuildAreaClient.questKey(entry.villagerUuid(), entry.questId());
                boolean showing = BuildAreaClient.isShowing(key);
                Component areaTooltip = Component.translatable(showing
                        ? "mcaquests.tooltip.hide_area" : "mcaquests.tooltip.show_area");
                IconButton area = new IconButton(sideX, view.screenY(buttonY), SIDE_W, ABANDON_H,
                        areaTooltip, GuiTextures.ICON_VILLAGE, IconButton.Look.BUTTON,
                        b -> {
                            if (BuildAreaClient.isShowing(key)) {
                                BuildAreaClient.clear();
                            } else {
                                BuildAreaClient.expect(key);
                                QuestNetwork.CHANNEL.sendToServer(new dev.otectus.mcaquests.network
                                        .QuestAreaRequestC2SPacket(entry.villagerUuid(), entry.questId()));
                            }
                            rebuildWidgets();
                        });
                area.setTooltip(Tooltip.create(areaTooltip));
                addControl(entry, Control.AREA, area, buttonY);
            }
            int cardH = entryHeight(entry);
            classicRowBands.add(new JournalLayoutKey.RowBand(entry.instanceKey(), y, cardH));
            y += cardH + CARD_GAP;
        }
        projectButtons(y);
        view.setContentHeight(y + projectsHeight(renderedProjects));
        if (mapSelectedQuest != null) {
            String wanted = mapSelectedQuest;
            AbstractWidget targetWidget = rendered.stream()
                    .filter(entry -> entry.instanceKey().equals(wanted))
                    .findFirst()
                    .flatMap(entry -> controls.entrySet().stream()
                            .filter(e -> e.getKey().questId().equals(entry.questId())
                                    && e.getKey().villagerUuid().equals(entry.villagerUuid())
                                    && e.getKey().control() == Control.TRACK)
                            .map(Map.Entry::getValue)
                            .findFirst())
                    .orElseGet(() -> projectFocusControls.get(wanted));
            if (targetWidget != null) {
                setFocused(targetWidget);
                scrolledWidgets.stream().filter(w -> w.widget() == targetWidget).findFirst()
                        .ifPresent(w -> view.scrollIntoView(w.contentY(), w.height()));
                applyScrolledVisibility();
            }
            mapSelectedQuest = null;
        }

        addBookTabs(BookTab.LOG);
        addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                .bounds(centerX() - 50, footerButtonY(), 100, 20)
                .build());
        GuidanceMode mode = ClientGuidanceData.mode();
        renderedMode = mode;
        Component modeLabel = Component.translatable(switch (mode) {
            case AUTO -> "mcaquests.guide.mode.button.auto";
            case FOCUS -> "mcaquests.guide.mode.button.focus";
            case OFF -> "mcaquests.guide.mode.button.off";
        });
        int modeWidth = Math.min(this.font.width(modeLabel) + 12, Math.max(40, centerX() - 56 - wellLeft()));
        addRenderableWidget(McaButton.create(modeLabel, b -> QuestNetwork.CHANNEL.sendToServer(
                        mode == GuidanceMode.AUTO ? QuestTrackC2SPacket.off() : QuestTrackC2SPacket.auto()))
                .style(McaButton.Style.COMPACT)
                .bounds(wellLeft(), footerButtonY() + 3, modeWidth, 14)
                .tooltip(Component.translatable(switch (mode) {
                    case AUTO -> "mcaquests.guide.mode.tooltip.auto";
                    case FOCUS -> "mcaquests.guide.mode.tooltip.focus";
                    case OFF -> "mcaquests.guide.mode.tooltip.off";
                }))
                .build());
    }

    private int noticesHeight() {
        if (renderedNotices.isEmpty()) {
            return 0;
        }
        int height = 12;
        int w = journalLayout != null && journalLayout.splitPane()
                ? Math.max(40, journalLayout.listViewport().width() - 8) : wrapWidth();
        for (Component notice : renderedNotices) {
            height += CardText.height(this.font, notice, w);
        }
        return height + CARD_GAP;
    }

    private int renderNotices(GuiGraphics graphics, int left, int width, ScrollView sv) {
        if (renderedNotices.isEmpty()) {
            return 0;
        }
        int y = sv.screenY(0);
        if (GuiTheme.isCinematic()) {
            CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.REWARDS_GIFT, left, y - 1, 12, cinematicAlpha());
            graphics.drawString(this.font, Component.translatable("mcaquests.screen.log.rewards_pending"),
                    left + 15, y + 1, CinematicPalette.PARCHMENT_WARNING, false);
        } else {
            Panel.icon(graphics, GuiTextures.ICON_GIFT, left, y - 4);
            graphics.drawString(this.font, Component.translatable("mcaquests.screen.log.rewards_pending"),
                    left + 18, y, Palette.WARNING, false);
        }
        y += 12;
        for (Component notice : renderedNotices) {
            y = CardText.draw(graphics, this.font, notice, left + 4, y, Math.max(30, width - 4), uiTextColor());
        }
        return noticesHeight();
    }

    private void projectButtons(int contentY) {
        projectFocusControls.clear();
        List<ProjectLogEntry> projects = GuiTheme.isCinematic() ? filteredProjects : renderedProjects;
        if (projects.isEmpty()) {
            return;
        }
        int y = contentY + 5 + 12;
        String focused = ClientGuidanceData.mode() == GuidanceMode.FOCUS
                ? ClientGuidanceData.primaryTask().map(task -> task.instanceKey()).orElse("") : "";
        for (ProjectLogEntry project : projects) {
            int x = contentRight() - CARD_PAD - SIDE_W;
            if (!project.instanceKey().isEmpty()) {
                boolean following = project.instanceKey().equals(focused);
                IconButton follow = new IconButton(x, view.screenY(y - 2), SIDE_W, ABANDON_H,
                        Component.translatable(following ? "mcaquests.button.untrack" : "mcaquests.button.track"),
                        following ? GuiTextures.ICON_DOT : GuiTextures.ICON_COMPASS, IconButton.Look.BUTTON,
                        b -> QuestNetwork.CHANNEL.sendToServer(following ? QuestTrackC2SPacket.auto()
                                : QuestTrackC2SPacket.project(project.instanceKey(), "")));
                follow.setTooltip(Tooltip.create(Component.translatable(
                        following ? "mcaquests.tooltip.untrack" : "mcaquests.tooltip.track_project")));
                addScrolledWidget(follow, y - 2, ABANDON_H);
                projectFocusControls.put(project.instanceKey(), follow);
                x -= TRACK_GAP + SIDE_W;
                IconButton details = new IconButton(x, view.screenY(y - 2), SIDE_W, ABANDON_H,
                        Component.translatable("mcaquests.tooltip.details"), GuiTextures.ICON_SCROLL,
                        IconButton.Look.BUTTON,
                        b -> this.minecraft.setScreen(new QuestDetailScreen(this, project.instanceKey())));
                details.setTooltip(Tooltip.create(Component.translatable("mcaquests.tooltip.details")));
                addScrolledWidget(details, y - 2, ABANDON_H);
            }
            y += projectHeight(project);
        }
    }

    private int projectTitleWidth() {
        return Math.max(1, wrapWidth() - 2 * (SIDE_W + TRACK_GAP) - 4);
    }

    private int projectHeight(ProjectLogEntry project) {
        int height = CardText.height(this.font, projectTitleLine(project), projectTitleWidth()) + 1 + 10 + 6;
        if (project.pausedReason().isPresent()) {
            height += CardText.height(this.font, pausedLine(project), wrapWidth());
        }
        for (Component line : projectNext(project).stream().toList()) {
            height += CardText.height(this.font, line, wrapWidth() - 2);
        }
        for (ProjectObjectiveLine line : project.objectives()) {
            height += CardText.heightBulleted(this.font, BULLET, projectObjectiveLabel(line), wrapWidth());
            height += Panel.barHeight() + 2;
            height += line.yourContribution() > 0 ? 9 : 0;
        }
        return height;
    }

    private static Optional<Component> projectNext(ProjectLogEntry project) {
        return ClientGuidanceData.task(project.instanceKey())
                .map(task -> Component.translatable("mcaquests.log.next", task.action()));
    }

    private static Optional<Component> nextLine(QuestLogEntry entry) {
        return ClientGuidanceData.task(entry.instanceKey())
                .map(task -> Component.translatable("mcaquests.log.next", task.action()));
    }

    private void addControl(QuestLogEntry entry, Control control, AbstractWidget widget, int contentY) {
        addScrolledWidget(widget, contentY, ABANDON_H);
        controls.put(new ControlKey(entry.villagerUuid(), entry.questId(), control), widget);
        actionWidgets.put(JournalLayoutKey.actionId("quest", entry.instanceKey(), control.name()), widget);
    }

    @Override
    public void tick() {
        super.tick();
        if (searchBox != null) {
            searchBox.widget().tick();
        }
        JournalLayoutKey currentKey = computeLayoutKey();
        if (currentKey.equals(renderedLayoutKey)) {
            dev.otectus.mcaquests.debug.PerfTelemetry.recordJournalLayoutHit();
            return;
        }
        boolean splitPane = journalLayout != null && journalLayout.splitPane();
        List<JournalLayoutKey.RowBand> bands = splitPane ? splitRowBands() : classicRowBands;
        JournalLayoutKey.ScrollAnchor anchor = JournalLayoutKey.ScrollAnchor.capture(
                bands, splitPane ? listView.scroll() : view.scroll());
        int priorDetailScroll = view.scroll();
        String focusedAction = focusedActionId();
        ControlKey focused = focusedControl();
        boolean searchFocused = searchBox != null && searchBox.widget().isFocused();
        dev.otectus.mcaquests.debug.PerfTelemetry.recordJournalRebuild();
        rebuildWidgets();
        boolean newSplitPane = journalLayout != null && journalLayout.splitPane();
        if (newSplitPane) {
            listView.setScroll(anchor.resolve(splitRowBands(), listView.maxScroll()));
            view.setScroll(priorDetailScroll);
        } else {
            view.setScroll(anchor.resolve(classicRowBands, view.maxScroll()));
        }
        if (searchFocused && searchBox != null) {
            setFocused(searchBox.widget());
        } else if (focusedAction != null && actionWidgets.containsKey(focusedAction)) {
            setFocused(actionWidgets.get(focusedAction));
        } else {
            restoreFocus(focused);
        }
    }

    private List<JournalLayoutKey.RowBand> splitRowBands() {
        List<JournalLayoutKey.RowBand> out = new ArrayList<>(listHitboxes.size());
        for (ListHitbox hb : listHitboxes) {
            out.add(new JournalLayoutKey.RowBand(hb.instanceKey(), hb.contentY(), hb.height()));
        }
        return out;
    }

    private JournalLayoutKey computeLayoutKey() {
        List<QuestLogEntry> liveQuests = ClientQuestData.active();
        List<String> keys = new ArrayList<>(liveQuests.size());
        int noticeAndDestHash = 1;
        for (Component notice : ClientGuidanceData.notices()) {
            noticeAndDestHash = 31 * noticeAndDestHash + notice.getString().hashCode();
        }
        for (QuestLogEntry entry : liveQuests) {
            keys.add(entry.instanceKey());
            noticeAndDestHash = 31 * noticeAndDestHash + (drawableDestination(entry).isPresent() ? 1 : 0);
        }
        String languageCode = this.minecraft != null && this.minecraft.getLanguageManager() != null
                ? this.minecraft.getLanguageManager().getSelected() : "";
        return new JournalLayoutKey(
                ClientRevision.number(),
                ClientWorldAffairsData.affairsRevision(),
                languageCode,
                (int) Math.round(GuiTheme.scaleFactor() * 100.0),
                this.width,
                this.height,
                GuiTheme.isCinematic(),
                filterMode.name(),
                sortMode.name(),
                searchQuery,
                selectedInstanceKey == null ? "" : selectedInstanceKey,
                ClientGuidanceData.mode().name(),
                ClientGuidanceData.primaryTask().map(task -> task.instanceKey()).orElse(""),
                String.valueOf(ClientMapWaypointRegistry.bestPinSupport()),
                showContext(),
                noticeAndDestHash,
                ClientWorldAffairsData.choicesHashFor(keys));
    }

    @Nullable
    private String focusedActionId() {
        GuiEventListener focused = getFocused();
        for (Map.Entry<String, AbstractWidget> entry : actionWidgets.entrySet()) {
            if (entry.getValue() == focused) {
                return entry.getKey();
            }
        }
        return null;
    }

    @Nullable
    private ControlKey focusedControl() {
        GuiEventListener focused = getFocused();
        for (Map.Entry<ControlKey, AbstractWidget> control : controls.entrySet()) {
            if (control.getValue() == focused) {
                return control.getKey();
            }
        }
        return null;
    }

    private void restoreFocus(@Nullable ControlKey key) {
        if (key == null) {
            return;
        }
        AbstractWidget widget = controls.get(key);
        if (widget != null) {
            setFocused(widget);
        }
    }

    private void confirmAbandon(QuestLogEntry entry) {
        if (this.minecraft == null) {
            return;
        }
        Component modalTitle = Component.translatable("mcaquests.screen.log.abandon_title", entry.title());
        Component modalBody = Component.translatable("mcaquests.screen.log.abandon_confirm");
        if (GuiTheme.isCinematic()) {
            this.minecraft.setScreen(new CinematicConfirmScreen(confirmed -> {
                if (confirmed) {
                    QuestNetwork.CHANNEL.sendToServer(
                            new QuestAbandonFromLogC2SPacket(entry.villagerUuid(), entry.questId()));
                }
                this.minecraft.setScreen(this);
            }, modalTitle, modalBody,
                    Component.translatable("mcaquests.button.abandon"),
                    Component.translatable("mcaquests.button.back")));
            return;
        }
        this.minecraft.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                QuestNetwork.CHANNEL.sendToServer(
                        new QuestAbandonFromLogC2SPacket(entry.villagerUuid(), entry.questId()));
            }
            this.minecraft.setScreen(this);
        }, modalTitle, modalBody));
    }

    private static boolean showContext() {
        return McaQuestsConfig.CLIENT.showTownsteadQuestContext.get();
    }

    private static Component objectiveText(CardObjective objective) {
        if (objective.unavailable() || objective.required() <= 0) {
            return objective.text();
        }
        return objective.text().copy()
                .append(Component.literal("  (" + objective.current() + "/" + objective.required() + ")"));
    }

    private static Optional<ActiveGuidance> destination(QuestLogEntry entry) {
        if (!McaQuestsConfig.CLIENT.showQuestLogDestination.get() || entry.suspended()) {
            return Optional.empty();
        }
        return ClientGuidanceData.forQuest(entry.questId(), entry.villagerUuid());
    }

    private static Optional<Component> destinationLine(QuestLogEntry entry) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return Optional.empty();
        }
        Optional<Component> line = destination(entry)
                .map(g -> g.target().kind() == GuidanceKind.INSTRUCTION
                        ? GuidanceText.line(g.target(), minecraft.player, minecraft.level)
                        : GuidanceText.withRole(g.role(),
                        GuidanceText.line(g.target(), minecraft.player, minecraft.level)));
        if (line.isPresent() || !entry.ready() || entry.suspended()
                || !McaQuestsConfig.CLIENT.showQuestLogDestination.get()) {
            return line;
        }
        return Optional.of(GuidanceText.awaitingGiver(entry.giverName()));
    }

    private void copyCoordinates(dev.otectus.mcaquests.quest.guidance.GuidanceTarget target) {
        String plain = GuidanceText.plain(target);
        this.minecraft.keyboardHandler.setClipboard(plain);
        if (this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(
                    Component.translatable("mcaquests.message.coords_copied", plain), true);
        }
    }

    private void addWaypoint(ActiveGuidance guidance) {
        dev.otectus.mcaquests.client.map.MapActionScreen.open(this, guidance);
    }

    private static boolean showsBar(CardObjective objective) {
        return !objective.unavailable() && objective.required() > 1;
    }

    private static Component titleLine(QuestLogEntry entry) {
        boolean cinematic = GuiTheme.isCinematic();
        Component dash = cinematic
                ? Component.literal(" - ").withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : Component.literal(" - ").withStyle(ChatFormatting.GRAY);
        Component giver = cinematic
                ? entry.giverName().copy().withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : entry.giverName().copy().withStyle(ChatFormatting.GRAY);
        return entry.title().copy().append(dash).append(giver);
    }

    private int entryHeight(QuestLogEntry entry) {
        int height = CARD_PAD * 2;
        height += CardText.height(this.font, titleLine(entry), titleWidth(entry)) + 1;
        height += entry.chainLabel().getString().isEmpty() ? 0 : 10;
        for (CardObjective objective : entry.objectives()) {
            height += CardText.heightBulleted(this.font, BULLET, objectiveText(objective), wrapWidth());
            height += showsBar(objective) ? Panel.barHeight() + 2 : 0;
        }
        height += entry.ready() ? 10 : 0;
        for (Component line : nextLine(entry).stream().toList()) {
            height += CardText.height(this.font, line, wrapWidth());
        }
        for (Component line : destinationLine(entry).stream().toList()) {
            height += CardText.height(this.font, line, wrapWidth());
        }
        for (Component note : entry.notes()) {
            height += CardText.height(this.font, note, wrapWidth() - 6);
        }
        if (showContext()) {
            for (Component context : entry.townsteadContext()) {
                height += CardText.height(this.font, context, wrapWidth() - 6);
            }
        }
        height += entry.suspended() ? 10 : 0;
        if (!ClientWorldAffairsData.choicesFor(entry.instanceKey()).isEmpty()) {
            height += CardText.height(this.font, Component.translatable("mcaquests.ui.choice.available_in_details"),
                    wrapWidth() - 6);
        }
        return height;
    }

    private int projectsHeight(List<ProjectLogEntry> projects) {
        if (projects.isEmpty()) {
            return 0;
        }
        int height = 12 + 5;
        for (ProjectLogEntry project : projects) {
            height += projectHeight(project);
        }
        return height;
    }

    private static Component projectTitleLine(ProjectLogEntry project) {
        boolean cinematic = GuiTheme.isCinematic();
        Component dash = cinematic
                ? Component.literal(" - ").withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : Component.literal(" - ").withStyle(ChatFormatting.GRAY);
        Component sponsor = cinematic
                ? project.sponsorLabel().copy().withStyle(s -> s.withColor(CinematicPalette.PARCHMENT_INK_MUTED))
                : project.sponsorLabel().copy().withStyle(ChatFormatting.GRAY);
        return project.title().copy().append(dash).append(sponsor);
    }

    private static Component projectObjectiveLabel(ProjectObjectiveLine line) {
        MutableComponent label = Component.empty().append(line.label())
                .append(Component.literal("  "))
                .append(Component.translatable("mcaquests.label.project.shared",
                        line.sharedCurrent(), line.required()));
        var status = line.status();
        if (status == dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus.BLOCKED
                || status == dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus.UNAVAILABLE
                || status == dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus.UNOBSERVED) {
            label.append(Component.literal("  " + status.glyph() + " ")).append(status.label());
        }
        return label;
    }

    private static Component pausedLine(ProjectLogEntry project) {
        return Component.literal("\u23F8 ").append(project.pausedReason().orElse(Component.empty()));
    }

    private static Component joinRewards(List<Component> rewards) {
        MutableComponent joined = Component.empty();
        for (int i = 0; i < rewards.size(); i++) {
            if (i > 0) {
                joined.append(Component.literal(", "));
            }
            joined.append(rewards.get(i));
        }
        return joined;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (journalLayout != null && journalLayout.splitPane()
                && journalLayout.listPane().contains(mouseX, mouseY)) {
            listView.scrollBy(-(int) (delta * 12));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (journalLayout != null) {
            if (button == 0 && journalLayout.splitPane()) {
                if (listScrollbar.mouseClicked(mouseX, mouseY, journalLayout.listScrollbar(), listView)) {
                    return true;
                }
                if (detailScrollbar.mouseClicked(mouseX, mouseY, journalLayout.detailScrollbar(), view)) {
                    return true;
                }
                if (journalLayout.listViewport().contains(mouseX, mouseY)) {
                    for (ListHitbox hb : listHitboxes) {
                        int top = listView.screenY(hb.contentY());
                        if (mouseY >= top && mouseY < top + hb.height()) {
                            selectedInstanceKey = hb.instanceKey();
                            rebuildWidgets();
                            return true;
                        }
                    }
                }
            } else if (button == 0 && !journalLayout.splitPane()) {
                if (detailScrollbar.mouseClicked(mouseX, mouseY, journalLayout.detailScrollbar(), view)) {
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (journalLayout != null && button == 0) {
            if (journalLayout.splitPane() && listScrollbar.mouseDragged(mouseY, journalLayout.listScrollbar(), listView)) {
                return true;
            }
            if (detailScrollbar.mouseDragged(mouseY, journalLayout.detailScrollbar(), view)) {
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (journalLayout != null && button == 0) {
            boolean released = listScrollbar.mouseReleased();
            released |= detailScrollbar.mouseReleased();
            if (released) {
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (journalLayout != null && searchBox != null && keyCode == GLFW.GLFW_KEY_SLASH && !hasFocusedTextInput()) {
            setFocused(searchBox.widget());
            return true;
        }
        if (journalLayout != null && hasFocusedTextInput() && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            setFocused(null);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        if (journalLayout != null) {
            renderCinematicJournal(graphics, mouseX, mouseY, partialTick);
            return;
        }

        renderPanel(graphics);
        List<QuestLogEntry> entries = rendered;
        List<ProjectLogEntry> projects = renderedProjects;
        if (entries.isEmpty() && projects.isEmpty() && renderedNotices.isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.status.no_active_quests"));
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }

        applyScrolledVisibility();
        beginContentClip(graphics);
        int y = renderNotices(graphics, contentLeft() + CARD_PAD, wrapWidth(), view);
        for (QuestLogEntry entry : entries) {
            y = renderEntry(graphics, entry, y, mouseX, mouseY) + CARD_GAP;
        }
        if (!projects.isEmpty()) {
            renderProjects(graphics, projects, y);
        }
        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderCinematicJournal(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        CinematicGeometry.JournalLayout layout = journalLayout;
        float alpha = cinematicAlpha(partialTick);
        CinematicPrimitives.drawWindowFrame(graphics, this.font, layout.window(), layout.titlePlaque(),
                this.title, CinematicTextures.Icon.TAB_QUESTS, alpha);
        if (searchBox != null) {
            searchBox.renderChrome(graphics, alpha);
        }
        if (GuiTheme.showKeyHints()) {
            CinematicPrimitives.drawKeyHintBar(graphics, this.font, layout.hintBar(), keyHints(), alpha);
        }

        if (layout.splitPane()) {
            renderSplitPanes(graphics, layout, mouseX, mouseY, alpha);
        } else {
            renderSinglePaneCinematic(graphics, layout, mouseX, mouseY, alpha);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderSplitPanes(GuiGraphics graphics, CinematicGeometry.JournalLayout layout,
                                  int mouseX, int mouseY, float alpha) {
        CinematicGeometry.Rect listPane = layout.listPane();
        CinematicGeometry.Rect listVp = layout.listViewport();
        CinematicGeometry.Rect detailPane = layout.detailPane();
        CinematicGeometry.Rect detailVp = layout.detailViewport();

        CinematicPrimitives.drawParchmentSheet(graphics, listPane.x(), listPane.y(), listPane.width(), listPane.height(), alpha);
        CinematicPrimitives.drawParchmentSheet(graphics, detailPane.x(), detailPane.y(), detailPane.width(), detailPane.height(), alpha);

        graphics.enableScissor(listVp.x(), listVp.y(), listVp.right(), listVp.bottom());
        if (filteredEntries.isEmpty() && filteredProjects.isEmpty() && renderedNotices.isEmpty()) {
            Component emptyMsg = rendered.isEmpty() && renderedProjects.isEmpty()
                    ? Component.translatable("mcaquests.status.no_active_quests")
                    : Component.translatable("mcaquests.gui.journal.no_matches");
            CardText.draw(graphics, this.font, emptyMsg, listVp.x() + 6, listVp.y() + 12,
                    Math.max(30, listVp.width() - 12), CinematicPalette.PARCHMENT_INK_MUTED);
        } else {
            renderNotices(graphics, listVp.x() + 2, listVp.width() - 4, listView);
            int cardTextW = Math.max(24, listVp.width() - 22);
            long now = this.minecraft != null && this.minecraft.level != null
                    ? this.minecraft.level.getGameTime() : 0L;
            int idx = 0;
            for (QuestLogEntry entry : filteredEntries) {
                ListHitbox hb = listHitboxes.get(idx++);
                int top = listView.screenY(hb.contentY());
                boolean sel = entry.instanceKey().equals(selectedInstanceKey);
                CinematicPrimitives.drawParchmentCard(graphics, listVp.x() + 1, top, listVp.width() - 2,
                        hb.height(), sel, entry.ready(), alpha);
                CinematicTextures.Icon icon = entry.ready() ? CinematicTextures.Icon.READY_STAR
                        : entry.suspended() ? CinematicTextures.Icon.PAUSED
                        : entry.tracked() ? CinematicTextures.Icon.COMPASS : CinematicTextures.Icon.SCROLL_CREST;
                CinematicNineSlice.blitIcon(graphics, icon, listVp.x() + 5, top + 6, 12, alpha);
                int ty = CardText.draw(graphics, this.font, entry.title(), listVp.x() + 20, top + 5, cardTextW,
                        entry.ready() ? CinematicPalette.PARCHMENT_READY : CinematicPalette.PARCHMENT_INK);
                ty = CardText.draw(graphics, this.font, entry.giverName(), listVp.x() + 20, ty, cardTextW,
                        CinematicPalette.PARCHMENT_INK_MUTED);
                if (entry.ready()) {
                    graphics.drawString(this.font, Component.translatable("mcaquests.status.ready"),
                            listVp.x() + 20, ty, CinematicPalette.PARCHMENT_READY, false);
                } else if (entry.suspended()) {
                    graphics.drawString(this.font, Component.translatable("mcaquests.status.suspended"),
                            listVp.x() + 20, ty, CinematicPalette.PARCHMENT_WARNING, false);
                } else if (entry.deadlineGameTime().isPresent()) {
                    long rem = Math.max(0L, entry.deadlineGameTime().getAsLong() - now);
                    long secs = rem / 20L;
                    Component dl = Component.translatable("mcaquests.hud.deadline",
                            String.format("%d:%02d", secs / 60L, secs % 60L));
                    graphics.drawString(this.font, dl, listVp.x() + 20, ty,
                            rem <= 1200L ? CinematicPalette.PARCHMENT_URGENT : CinematicPalette.PARCHMENT_WARNING, false);
                }
            }
            if (!filteredProjects.isEmpty()) {
                int headerY = listHitboxes.get(idx).contentY() - 12;
                graphics.drawString(this.font, Component.translatable("mcaquests.screen.log.projects"),
                        listVp.x() + 4, listView.screenY(headerY), CinematicPalette.PARCHMENT_DIALOGUE, false);
                for (ProjectLogEntry p : filteredProjects) {
                    ListHitbox hb = listHitboxes.get(idx++);
                    int top = listView.screenY(hb.contentY());
                    boolean sel = p.instanceKey().equals(selectedInstanceKey);
                    CinematicPrimitives.drawParchmentCard(graphics, listVp.x() + 1, top, listVp.width() - 2,
                            hb.height(), sel, false, alpha);
                    CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.PROJECT, listVp.x() + 5, top + 6, 12, alpha);
                    int ty = CardText.draw(graphics, this.font, p.title(), listVp.x() + 20, top + 5, cardTextW,
                            CinematicPalette.PARCHMENT_INK);
                    CardText.draw(graphics, this.font, p.phaseLabel(), listVp.x() + 20, ty, cardTextW,
                            CinematicPalette.PARCHMENT_INK_MUTED);
                }
            }
        }
        graphics.disableScissor();
        listScrollbar.render(graphics, layout.listScrollbar(), listView, mouseX, mouseY, alpha);

        applyScrolledVisibility();
        graphics.enableScissor(detailVp.x(), detailVp.y(), detailVp.right(), detailVp.bottom());
        QuestLogEntry selectedQuest = findSelectedQuest();
        ProjectLogEntry selectedProject = selectedQuest == null ? findSelectedProject() : null;
        if (selectedQuest != null) {
            renderDetailQuestCinematic(graphics, selectedQuest, detailVp, alpha);
        } else if (selectedProject != null) {
            renderDetailProjectCinematic(graphics, selectedProject, detailVp, alpha);
        } else {
            CardText.draw(graphics, this.font, Component.translatable("mcaquests.gui.journal.select_prompt"),
                    detailVp.x() + 8, detailVp.y() + 14, Math.max(40, detailVp.width() - 16),
                    CinematicPalette.PARCHMENT_INK_MUTED);
        }
        graphics.disableScissor();
        detailScrollbar.render(graphics, layout.detailScrollbar(), view, mouseX, mouseY, alpha);
    }

    private void renderDetailQuestCinematic(GuiGraphics graphics, QuestLogEntry entry,
                                            CinematicGeometry.Rect vp, float alpha) {
        int left = vp.x() + 4;
        int w = Math.max(60, vp.width() - 8);
        int y = view.screenY(4);

        CinematicTextures.Icon mainIcon = entry.ready() ? CinematicTextures.Icon.READY_STAR
                : CinematicTextures.Icon.SCROLL_CREST;
        CinematicNineSlice.blitIcon(graphics, mainIcon, left, y, 16, alpha);
        y = Math.max(y + 16, CardText.draw(graphics, this.font, entry.title(), left + 20, y + 2,
                Math.max(40, w - 20), entry.ready() ? CinematicPalette.PARCHMENT_READY : CinematicPalette.PARCHMENT_INK)) + 2;
        y = CardText.draw(graphics, this.font, entry.giverName(), left, y, w, CinematicPalette.PARCHMENT_INK_MUTED) + 2;

        if (!entry.chainLabel().getString().isEmpty()) {
            CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.CHAIN, left, y, 10, alpha);
            CardText.draw(graphics, this.font, entry.chainLabel(), left + 13, y, Math.max(40, w - 13),
                    CinematicPalette.PARCHMENT_INK_MUTED);
            y += 12;
        }
        if (entry.ready()) {
            graphics.drawString(this.font, Component.translatable("mcaquests.status.ready"),
                    left, y, CinematicPalette.PARCHMENT_READY, false);
            y += 12;
        } else if (entry.suspended()) {
            graphics.drawString(this.font, Component.translatable("mcaquests.status.suspended"),
                    left, y, CinematicPalette.PARCHMENT_WARNING, false);
            y += 12;
        } else if (entry.deadlineGameTime().isPresent() && this.minecraft != null && this.minecraft.level != null) {
            long rem = Math.max(0L, entry.deadlineGameTime().getAsLong() - this.minecraft.level.getGameTime());
            long secs = rem / 20L;
            graphics.drawString(this.font,
                    Component.translatable("mcaquests.hud.deadline", String.format("%d:%02d", secs / 60L, secs % 60L)),
                    left, y, rem <= 1200L ? CinematicPalette.PARCHMENT_URGENT : CinematicPalette.PARCHMENT_WARNING, false);
            y += 12;
        }

        CinematicPrimitives.drawQuestDivider(graphics, left, y + 1, w, alpha);
        y += 8;

        if (!entry.description().getString().isEmpty()) {
            y = CardText.draw(graphics, this.font, entry.description(), left, y, w,
                    CinematicPalette.PARCHMENT_DIALOGUE) + 6;
        }

        if (!entry.objectives().isEmpty()) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, w,
                    CinematicTextures.Icon.OBJECTIVES, Component.translatable("mcaquests.status.objectives"), alpha);
            y += 18;
            for (CardObjective objective : entry.objectives()) {
                CinematicTextures.Icon stateIcon = switch (objective.state()) {
                    case DONE -> CinematicTextures.Icon.BOX_CHECKED;
                    case LOST -> CinematicTextures.Icon.BOX_FAILED;
                    case UNAVAILABLE -> CinematicTextures.Icon.PAUSED;
                    case PENDING -> CinematicTextures.Icon.BOX_EMPTY;
                };
                CinematicNineSlice.blitIcon(graphics, stateIcon, left + 1, y + 1, 10, alpha);
                CinematicPrimitives.drawItemOrIcon(graphics, objective.icon(),
                        QuestMenuScreen.inferObjectiveIcon(objective), left + 13, y, 11, alpha);
                int rowCol = switch (objective.state()) {
                    case DONE -> CinematicPalette.PARCHMENT_READY;
                    case LOST -> CinematicPalette.PARCHMENT_URGENT;
                    case UNAVAILABLE -> CinematicPalette.PARCHMENT_INK_MUTED;
                    case PENDING -> CinematicPalette.PARCHMENT_INK;
                };
                int below = CardText.draw(graphics, this.font, objectiveText(objective),
                        left + 26, y + 1, Math.max(40, w - 26), rowCol);
                y = Math.max(y + 12, below) + 2;
                if (showsBar(objective)) {
                    CinematicPrimitives.drawProgressBar(graphics, left + 26, y, Math.max(24, w - 34),
                            objective.current(), objective.required(), CinematicTextures.BAR_EMERALD, alpha);
                    y += 9;
                }
            }
            y += 4;
        }

        for (Component line : nextLine(entry).stream().toList()) {
            y = CardText.draw(graphics, this.font, line, left, y, w, CinematicPalette.PARCHMENT_INK) + 2;
        }
        for (Component line : destinationLine(entry).stream().toList()) {
            y = CardText.draw(graphics, this.font, line, left, y, w, CinematicPalette.PARCHMENT_INFO) + 2;
        }
        for (Component note : entry.notes()) {
            y = CardText.draw(graphics, this.font, note, left + 4, y, Math.max(40, w - 8),
                    CinematicPalette.PARCHMENT_INK_MUTED) + 2;
        }
        if (showContext()) {
            for (Component context : entry.townsteadContext()) {
                y = CardText.draw(graphics, this.font, context, left + 4, y, Math.max(40, w - 8),
                        CinematicPalette.PARCHMENT_INK_MUTED) + 2;
            }
        }
        if (!entry.rewards().isEmpty()) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, w,
                    CinematicTextures.Icon.REWARDS_GIFT, Component.translatable("mcaquests.status.rewards"), alpha);
            y += 18;
            y = CardText.draw(graphics, this.font, joinRewards(entry.rewards()), left, y, w,
                    CinematicPalette.PARCHMENT_REWARD) + 6;
        }
        if (!ClientWorldAffairsData.choicesFor(entry.instanceKey()).isEmpty()) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, w,
                    CinematicTextures.Icon.BRANCH_FORK,
                    Component.translatable("mcaquests.detail.section.decisions"), alpha);
        }
    }

    private void renderDetailProjectCinematic(GuiGraphics graphics, ProjectLogEntry project,
                                              CinematicGeometry.Rect vp, float alpha) {
        int left = vp.x() + 4;
        int w = Math.max(60, vp.width() - 8);
        int y = view.screenY(4);
        y = CardText.draw(graphics, this.font, projectTitleLine(project), left, y, w,
                CinematicPalette.PARCHMENT_INK) + 2;
        graphics.drawString(this.font, Component.empty().append(project.scopeLabel())
                .append(Component.literal("  ")).append(project.phaseLabel()), left, y,
                CinematicPalette.PARCHMENT_INK_MUTED, false);
        y += 10;
        if (project.pausedReason().isPresent()) {
            y = CardText.draw(graphics, this.font, pausedLine(project), left, y, w,
                    CinematicPalette.PARCHMENT_WARNING) + 2;
        }
        for (Component line : projectNext(project).stream().toList()) {
            y = CardText.draw(graphics, this.font, line, left, y, w, CinematicPalette.PARCHMENT_INK) + 2;
        }
        for (ProjectObjectiveLine line : project.objectives()) {
            boolean done = line.sharedCurrent() >= line.required();
            y = CardText.drawBulleted(graphics, this.font, BULLET, projectObjectiveLabel(line), left, y, w,
                    done ? CinematicPalette.PARCHMENT_READY : CinematicPalette.PARCHMENT_INK);
            CinematicPrimitives.drawContributionBar(graphics, left + 8, y, Math.max(24, w - 16),
                    line.sharedCurrent(), line.yourContribution(), line.required(), alpha);
            y += 9;
            if (line.yourContribution() > 0) {
                graphics.drawString(this.font,
                        Component.translatable("mcaquests.label.project.you", line.yourContribution()),
                        left + 10, y, CinematicPalette.PARCHMENT_INFO, false);
                y += 10;
            }
        }
    }

    private void renderSinglePaneCinematic(GuiGraphics graphics, CinematicGeometry.JournalLayout layout,
                                           int mouseX, int mouseY, float alpha) {
        CinematicGeometry.Rect pane = layout.detailPane();
        CinematicGeometry.Rect vp = layout.detailViewport();
        CinematicPrimitives.drawParchmentSheet(graphics, pane.x(), pane.y(), pane.width(), pane.height(), alpha);
        if (filteredEntries.isEmpty() && filteredProjects.isEmpty() && renderedNotices.isEmpty()) {
            Component emptyMsg = rendered.isEmpty() && renderedProjects.isEmpty()
                    ? Component.translatable("mcaquests.status.no_active_quests")
                    : Component.translatable("mcaquests.gui.journal.no_matches");
            renderEmptyState(graphics, emptyMsg);
            return;
        }
        applyScrolledVisibility();
        graphics.enableScissor(vp.x(), vp.y(), vp.right(), vp.bottom());
        int y = renderNotices(graphics, contentLeft() + CARD_PAD, wrapWidth(), view);
        for (QuestLogEntry entry : filteredEntries) {
            y = renderEntry(graphics, entry, y, mouseX, mouseY) + CARD_GAP;
        }
        if (!filteredProjects.isEmpty()) {
            renderProjects(graphics, filteredProjects, y);
        }
        graphics.disableScissor();
        detailScrollbar.render(graphics, layout.detailScrollbar(), view, mouseX, mouseY, alpha);
    }

    private int renderEntry(GuiGraphics graphics, QuestLogEntry entry, int contentY, int mouseX, int mouseY) {
        boolean cinematic = GuiTheme.isCinematic();
        int height = entryHeight(entry);
        int top = view.screenY(contentY);
        boolean hovered = hoveringInWell(contentLeft(), top, contentWidth(), height, mouseX, mouseY);
        if (cinematic) {
            CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), height,
                    hovered, entry.ready(), cinematicAlpha());
        } else {
            Panel.card(graphics, contentLeft(), top, contentWidth(), height,
                    entry.ready() ? Panel.CardStyle.READY
                            : hovered ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);
        }

        int left = contentLeft() + CARD_PAD;
        int lineY = top + CARD_PAD;
        lineY = CardText.draw(graphics, this.font, titleLine(entry), left, lineY, titleWidth(entry),
                entry.ready() ? uiReadyColor() : uiTitleColor()) + 1;
        if (!entry.chainLabel().getString().isEmpty()) {
            Panel.icon(graphics, GuiTextures.ICON_CHAIN, left - 1, lineY - 4);
            graphics.drawString(this.font, entry.chainLabel(), left + 14, lineY, uiSubtitleColor(), false);
            lineY += 10;
        }
        for (CardObjective objective : entry.objectives()) {
            Panel.iconScaled(graphics, ObjectiveGlyphs.of(objective.state()),
                    left + ObjectiveGlyphs.GLYPH_X, lineY + ObjectiveGlyphs.GLYPH_Y,
                    ObjectiveGlyphs.GLYPH_SCALE);
            int rowCol = cinematic ? switch (objective.state()) {
                case DONE -> CinematicPalette.PARCHMENT_READY;
                case LOST -> CinematicPalette.PARCHMENT_URGENT;
                case UNAVAILABLE -> CinematicPalette.PARCHMENT_INK_MUTED;
                case PENDING -> CinematicPalette.PARCHMENT_INK;
            } : ObjectiveGlyphs.colour(objective.state());
            lineY = CardText.drawBulleted(graphics, this.font, BULLET, objectiveText(objective),
                    left, lineY, wrapWidth(), rowCol);
            if (showsBar(objective)) {
                if (cinematic) {
                    CinematicPrimitives.drawProgressBar(graphics, left + 10, lineY, wrapWidth() - 18,
                            objective.current(), objective.required(), CinematicTextures.BAR_EMERALD, cinematicAlpha());
                } else {
                    Panel.bar(graphics, left + 10, lineY, wrapWidth() - 18,
                            objective.current(), objective.required(), GuiTextures.BAR_GREEN);
                }
                lineY += Panel.barHeight() + 2;
            }
        }
        if (entry.ready()) {
            Panel.icon(graphics, GuiTextures.ICON_OBJ_DONE, left + 3, lineY - 4);
            graphics.drawString(this.font, Component.translatable("mcaquests.status.ready"),
                    left + 20, lineY, uiReadyColor(), false);
            lineY += 10;
        }
        for (Component line : nextLine(entry).stream().toList()) {
            lineY = CardText.draw(graphics, this.font, line, left, lineY, wrapWidth(), uiTextColor());
        }
        for (Component line : destinationLine(entry).stream().toList()) {
            lineY = CardText.draw(graphics, this.font, line, left, lineY, wrapWidth(),
                    cinematic ? CinematicPalette.PARCHMENT_INFO : Palette.DIRECTION);
        }
        for (Component note : entry.notes()) {
            lineY = CardText.draw(graphics, this.font, note, left + 6, lineY, wrapWidth() - 6, uiContextColor());
        }
        for (Component context : showContext() ? entry.townsteadContext() : List.<Component>of()) {
            lineY = CardText.draw(graphics, this.font, context, left + 6, lineY,
                    wrapWidth() - 6, uiContextColor());
        }
        if (entry.suspended()) {
            Panel.icon(graphics, GuiTextures.ICON_OBJ_SUSPENDED, left + 3, lineY - 4);
            graphics.drawString(this.font, Component.translatable("mcaquests.status.suspended"),
                    left + 20, lineY, cinematic ? CinematicPalette.PARCHMENT_WARNING : Palette.WARNING, false);
            lineY += 10;
        }
        if (!ClientWorldAffairsData.choicesFor(entry.instanceKey()).isEmpty()) {
            CardText.draw(graphics, this.font, Component.translatable("mcaquests.ui.choice.available_in_details"),
                    left + 6, lineY, wrapWidth() - 6, uiHeadingColor());
        }
        return contentY + height;
    }

    private void renderProjects(GuiGraphics graphics, List<ProjectLogEntry> projects, int contentY) {
        int left = contentLeft() + CARD_PAD;
        int y = view.screenY(contentY);
        Panel.divider(graphics, contentLeft(), y, contentWidth());
        y += 5;
        Panel.icon(graphics, GuiTextures.ICON_PROJECT, contentLeft(), y - 4);
        graphics.drawString(this.font, Component.translatable("mcaquests.screen.log.projects"),
                contentLeft() + 18, y, uiHeadingColor(), false);
        y += 12;
        for (ProjectLogEntry project : projects) {
            y = CardText.draw(graphics, this.font, projectTitleLine(project), left, y, projectTitleWidth(),
                    uiTitleColor()) + 1;
            graphics.drawString(this.font, Component.empty().append(project.scopeLabel())
                            .append(Component.literal("  ")).append(project.phaseLabel()), left + 2, y,
                    uiSubtitleColor(), false);
            y += 10;
            if (project.pausedReason().isPresent()) {
                y = CardText.draw(graphics, this.font, pausedLine(project), left + 2, y, wrapWidth(), uiSubtitleColor());
            }
            for (Component line : projectNext(project).stream().toList()) {
                y = CardText.draw(graphics, this.font, line, left + 2, y, wrapWidth() - 2, uiTextColor());
            }
            for (ProjectObjectiveLine line : project.objectives()) {
                boolean done = line.sharedCurrent() >= line.required();
                Panel.iconScaled(graphics,
                        done ? GuiTextures.ICON_OBJ_DONE : GuiTextures.ICON_OBJ_PENDING,
                        left + ObjectiveGlyphs.GLYPH_X, y + ObjectiveGlyphs.GLYPH_Y,
                        ObjectiveGlyphs.GLYPH_SCALE);
                y = CardText.drawBulleted(graphics, this.font, BULLET, projectObjectiveLabel(line),
                        left, y, wrapWidth(), done ? uiReadyColor()
                                : (GuiTheme.isCinematic() ? CinematicPalette.PARCHMENT_INK : Palette.OBJECTIVE));
                if (GuiTheme.isCinematic()) {
                    CinematicPrimitives.drawContributionBar(graphics, left + 8, y, wrapWidth() - 16,
                            line.sharedCurrent(), line.yourContribution(), line.required(), cinematicAlpha());
                } else {
                    Panel.contributionBar(graphics, left + 8, y, wrapWidth() - 16,
                            line.sharedCurrent(), line.yourContribution(), line.required());
                }
                y += Panel.barHeight() + 2;
                if (line.yourContribution() > 0) {
                    graphics.drawString(this.font,
                            Component.translatable("mcaquests.label.project.you", line.yourContribution()),
                            left + 10, y, GuiTheme.isCinematic() ? CinematicPalette.PARCHMENT_INFO : Palette.CONTRIBUTION, false);
                    y += 9;
                }
            }
            y += 6;
        }
    }
}
