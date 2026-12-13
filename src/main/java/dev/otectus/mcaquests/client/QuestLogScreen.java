package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.ProjectObjectiveLine;
import dev.otectus.mcaquests.network.QuestAbandonFromLogC2SPacket;
import dev.otectus.mcaquests.client.gui.IconButton;
import dev.otectus.mcaquests.network.QuestTrackC2SPacket;
import net.minecraft.client.gui.components.Tooltip;
import dev.otectus.mcaquests.project.ProjectLogEntry;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import dev.otectus.mcaquests.client.map.ClientMapWaypointRegistry;
import dev.otectus.mcaquests.compat.MapMutationResult;
import dev.otectus.mcaquests.compat.MapWaypointBackend;
import dev.otectus.mcaquests.compat.PinSupport;
import dev.otectus.mcaquests.compat.WaypointSpec;
import dev.otectus.mcaquests.quest.guidance.ActiveGuidance;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Keybind-accessible list of the player's active MCA quests (spec section 21), with a per-quest
 * Abandon button.
 *
 * <p>Abandoning here needs no villager, unlike the button in the villager menu — that is the point:
 * it is the only way to drop a quest whose giver is dead, unloaded, or in another dimension.
 *
 * <p>It is the first page of the player's book; the journal is the second, reached by the tab strip
 * above the window rather than by the Back-then-Journal round trip it used to take.
 */
public class QuestLogScreen extends McaQuestsScreen {

    /**
     * The gutter every objective line is indented by, shared by the height calculation and the draw so
     * the indents match. It used to be the literal bullet {@code "  - "}; it is now blank space with a
     * state glyph drawn into it, which costs no layout because the text still starts where it did.
     */
    private static final String BULLET = ObjectiveGlyphs.GUTTER;
    /** Inset from an entry's frame to its text. Matches the card sprite's nine-slice border. */
    private static final int CARD_PAD = 5;
    private static final int CARD_GAP = 4;
    /** The Abandon button, and the room the title line must leave for it. */
    private static final int ABANDON_W = 60;
    private static final int ABANDON_H = 12;
    /** The follow toggle, square and the same height, sitting to the left of Abandon. */
    private static final int TRACK_W = 12;
    /** Space between the two controls, so a misclick does not abandon a quest you meant to follow. */
    private static final int TRACK_GAP = 3;
    /** The copy-coordinates and add-waypoint buttons share the pin's square footprint. */
    private static final int SIDE_W = TRACK_W;

    /**
     * The entry list the current buttons were built from. Held so {@link #render} draws exactly the
     * rows {@link #init} positioned buttons against, and so {@link #tick} can notice a server push.
     */
    private List<QuestLogEntry> rendered = List.of();
    private List<ProjectLogEntry> renderedProjects = List.of();
    /**
     * The layout the current buttons were built for, as {@link #layoutSignature} words it.
     *
     * <p>A destination line changes an entry's height, and the Abandon and follow buttons are placed
     * from that height at {@code init} time. The server pushes guidance about once a second and quite
     * independently of the quest log, so without watching it a quest that gained or lost a destination
     * while the screen was open would leave every button below it sitting off its row.
     */
    private List<String> renderedLayout = List.of();

    /**
     * Every row control, addressed by the quest it belongs to and what it does.
     *
     * <p>A rebuild replaces every widget on the screen, so focus cannot be held as a reference: it has
     * to be named before the rebuild and looked up again after it.
     */
    private final Map<ControlKey, AbstractWidget> controls = new LinkedHashMap<>();

    /** The controls one quest's row can carry. */
    private enum Control {
        ABANDON, TRACK, DETAIL, COPY, WAYPOINT, AREA
    }

    /** One control on one row, stable across a rebuild. */
    private record ControlKey(UUID villagerUuid, ResourceLocation questId, Control control) {
    }

    /** The screen to return to on close, when another mod's journal opened this one (1.8.2). */
    @javax.annotation.Nullable
    private final net.minecraft.client.gui.screens.Screen parent;

    /** Opened from the keybind, the book tabs or a menu. Kept public and argument-free: other mods reflect on it. */
    public QuestLogScreen() {
        this(null, null);
    }

    /**
     * Opened from elsewhere to show one quest (1.8.2): scrolls to and focuses the quest whose synced
     * {@code instanceKey} is given, and returns to {@code parent} when closed instead of to the world.
     */
    public QuestLogScreen(@javax.annotation.Nullable net.minecraft.client.gui.screens.Screen parent,
                          @javax.annotation.Nullable String focusInstanceKey) {
        super(Component.translatable("mcaquests.screen.log.title"));
        this.parent = parent;
        if (focusInstanceKey != null) {
            ClientQuestData.active().stream().filter(entry -> entry.instanceKey().equals(focusInstanceKey))
                    .findFirst().ifPresent(entry -> selectMapQuest(entry.instanceKey()));
            ClientProjectData.projects().stream().filter(project -> project.instanceKey().equals(focusInstanceKey))
                    .findFirst().ifPresent(project -> selectMapQuest(project.instanceKey()));
        }
    }

    /** Back to the screen that opened this one, when one did; to the world otherwise. */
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

    /** Text wraps to an entry's interior, inside its frame. */
    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2);
    }

    /**
     * The title line stops short of this row's controls rather than running under them.
     *
     * <p>Abandon and the follow pin are on every row; the copy-coordinates and add-waypoint buttons
     * are only on a row that has somewhere to go, and they were not counted — so exactly the quests
     * with a destination were the ones whose title ran under two more buttons.
     */
    private int titleWidth(QuestLogEntry entry) {
        int side = sideButtonCount(entry) * (SIDE_W + TRACK_GAP);
        return Math.max(1, wrapWidth() - ABANDON_W - TRACK_W - TRACK_GAP - side - 6);
    }

    /** How many optional coordinate buttons this row carries: none, copy, or copy and waypoint. */
    private static boolean hasMapActions() {
        return ClientMapWaypointRegistry.backends().stream().anyMatch(b -> b.isUsable() || b.supportsNavigation());
    }

    private String mapSelectedQuest;
    private final Map<String, AbstractWidget> projectFocusControls = new java.util.HashMap<>();
    public void selectMapQuest(String key) { mapSelectedQuest = key; }

    private static int sideButtonCount(QuestLogEntry entry) {
        int area = (entry.hasArea() ? 1 : 0) + 1; // + the details button every quest has (1.9.0)
        if (drawableDestination(entry).isEmpty()) {
            return area;
        }
        return (hasMapActions() ? 2 : 1) + area;
    }

    /**
     * The destination, when it is a place rather than a sentence.
     *
     * <p>Copying the coordinates of an instruction would put "0 0 0" on the clipboard and pinning it
     * would drop a waypoint on the world origin, so the two buttons that act on a position appear
     * only for a destination that has one. The line itself still shows: it is the instruction.
     */
    private static Optional<ActiveGuidance> drawableDestination(QuestLogEntry entry) {
        return destination(entry).filter(g -> g.target().kind() != GuidanceKind.INSTRUCTION);
    }

    @Override
    protected void init() {
        super.init();
        rendered = ClientQuestData.active();
        renderedNotices = ClientGuidanceData.notices();
        renderedProjects = ClientProjectData.projects();
        renderedLayout = layoutSignature();
        controls.clear();

        // Entries are laid out in their own space starting at 0 and clipped into the well, so a long
        // list scrolls instead of running off the bottom.
        int y = noticesHeight(); // a reward waiting to be paid comes first (1.9.0)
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

            // Follow this quest: the marker, the tracker's guidance line and the villager outline all
            // point at whichever one is followed. Clicking the quest already followed clears it, so
            // one button turns the marker on, moves it, and turns it off.
            boolean tracked = entry.tracked();
            IconButton track = new IconButton(
                    contentRight() - CARD_PAD - ABANDON_W - TRACK_GAP - TRACK_W, view.screenY(buttonY),
                    TRACK_W, ABANDON_H,
                    Component.translatable(tracked ? "mcaquests.button.untrack" : "mcaquests.button.track"),
                    tracked ? GuiTextures.ICON_DOT : GuiTextures.ICON_COMPASS,
                    IconButton.Look.BUTTON,
                    b -> PacketDistributor.sendToServer(tracked
                            ? QuestTrackC2SPacket.auto()
                            : QuestTrackC2SPacket.focus(entry.villagerUuid(), entry.questId())));
            track.setTooltip(Tooltip.create(Component.translatable(
                    tracked ? "mcaquests.tooltip.untrack" : "mcaquests.tooltip.track")));
            addControl(entry, Control.TRACK, track, buttonY);

            // Doing something with the coordinates, for the quests that have any. Real widgets rather
            // than a hand-rolled clickable rectangle: the journal's View Deeds link was drawn and
            // hit-tested by hand, which made it invisible to the keyboard and to the narrator, and that
            // is not a mistake worth making twice.
            int sideX = contentRight() - CARD_PAD - ABANDON_W - TRACK_GAP - TRACK_W;
            // The detail page: next action, what counts, people and places, supplies, hints (1.9.0).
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

                // Only where there is a map to add one to. A button that silently does nothing is
                // worse than no button.
                if (!hasMapActions()) {
                    continue;
                }
                sideX -= TRACK_GAP + SIDE_W;
                // Xaero's third-party store is rebuilt on every world load, so a pin dropped there is
                // honestly a pin for this session. The button says which one it is offering rather
                // than promising something that quietly disappears at the next login.
                Component pinTooltip = Component.translatable("mcaquests.atlas.actions");
                IconButton waypoint = new IconButton(sideX, view.screenY(buttonY), SIDE_W, ABANDON_H,
                        pinTooltip, GuiTextures.ICON_STAR, IconButton.Look.BUTTON,
                        b -> drawableDestination(entry).ifPresent(this::addWaypoint));
                waypoint.setTooltip(Tooltip.create(pinTooltip));
                addControl(entry, Control.WAYPOINT, waypoint, buttonY);
            }
            // Outline where this quest's work counts (1.8.1): the server's own area, the same outline and
            // inside/outside line a project's build area uses. A second click hides it again.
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
                                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.otectus.mcaquests.network
                                        .QuestAreaRequestC2SPacket(entry.villagerUuid(), entry.questId()));
                            }
                            rebuildWidgets();
                        });
                area.setTooltip(Tooltip.create(areaTooltip));
                addControl(entry, Control.AREA, area, buttonY);
            }
            y += entryHeight(entry) + CARD_GAP;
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
        // How guidance is set, and one press to change it: recommendations, or nothing. Following one
        // task is the pin on its card. Said in words, because "no pin lit" used to mean two things.
        GuidanceMode mode = ClientGuidanceData.mode();
        renderedMode = mode;
        Component modeLabel = Component.translatable(switch (mode) {
            case AUTO -> "mcaquests.guide.mode.button.auto";
            case FOCUS -> "mcaquests.guide.mode.button.focus";
            case OFF -> "mcaquests.guide.mode.button.off";
        });
        int modeWidth = Math.min(this.font.width(modeLabel) + 12, Math.max(40, centerX() - 56 - wellLeft()));
        addRenderableWidget(McaButton.create(modeLabel, b -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(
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

    private GuidanceMode renderedMode = GuidanceMode.AUTO;
    private List<Component> renderedNotices = List.of();

    /** The height of the notices block at the top of the log: a reward waiting to be paid. */
    private int noticesHeight() {
        if (renderedNotices.isEmpty()) {
            return 0;
        }
        int height = 12;
        for (Component notice : renderedNotices) {
            height += CardText.height(this.font, notice, wrapWidth());
        }
        return height + CARD_GAP;
    }

    /** Draws the notices block and returns the content y the quest cards start at. */
    private int renderNotices(GuiGraphics graphics) {
        if (renderedNotices.isEmpty()) {
            return 0;
        }
        int left = contentLeft() + CARD_PAD;
        int y = view.screenY(0);
        Panel.icon(graphics, GuiTextures.ICON_GIFT, contentLeft(), y - 4);
        graphics.drawString(this.font, Component.translatable("mcaquests.screen.log.rewards_pending"),
                contentLeft() + 18, y, Palette.WARNING, false);
        y += 12;
        for (Component notice : renderedNotices) {
            y = CardText.draw(graphics, this.font, notice, left, y, wrapWidth(), Palette.TEXT);
        }
        return noticesHeight();
    }

    /**
     * A details button and a follow button for each project, at the right of its title row. Their
     * positions come from the same arithmetic {@link #renderProjects} draws by.
     */
    private void projectButtons(int contentY) {
        projectFocusControls.clear();
        if (renderedProjects.isEmpty()) {
            return;
        }
        int y = contentY + 5 + 12;
        String focused = ClientGuidanceData.mode() == GuidanceMode.FOCUS
                ? ClientGuidanceData.primaryTask().map(task -> task.instanceKey()).orElse("") : "";
        for (ProjectLogEntry project : renderedProjects) {
            int x = contentRight() - CARD_PAD - SIDE_W;
            if (!project.instanceKey().isEmpty()) {
                boolean following = project.instanceKey().equals(focused);
                IconButton follow = new IconButton(x, view.screenY(y - 2), SIDE_W, ABANDON_H,
                        Component.translatable(following ? "mcaquests.button.untrack" : "mcaquests.button.track"),
                        following ? GuiTextures.ICON_DOT : GuiTextures.ICON_COMPASS, IconButton.Look.BUTTON,
                        b -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(following ? QuestTrackC2SPacket.auto()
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

    /** The height of one project's block, as {@link #renderProjects} draws it. */
    private int projectHeight(ProjectLogEntry project) {
        int height = CardText.height(this.font, projectTitleLine(project), projectTitleWidth()) + 1 + 10 + 6;
        if (project.pausedReason().isPresent()) {
            height += CardText.height(this.font, pausedLine(project), wrapWidth());
        }
        for (Component line : projectNext(project).stream().toList()) {
            height += CardText.height(this.font, line, wrapWidth() - 2);
        }
        for (ProjectObjectiveLine line : project.objectives()) {
            height += CardText.heightBulleted(this.font, BULLET, projectObjectiveLabel(line),
                    wrapWidth());
            height += Panel.barHeight() + 2;
            height += line.yourContribution() > 0 ? 9 : 0;
        }
        return height;
    }

    /** A project's next action, from the same guide the tracker shows. */
    private static Optional<Component> projectNext(ProjectLogEntry project) {
        return ClientGuidanceData.task(project.instanceKey())
                .map(task -> Component.translatable("mcaquests.log.next", task.action()));
    }

    /** A quest's next action, from the same guide the tracker shows, when it is about this copy. */
    private static Optional<Component> nextLine(QuestLogEntry entry) {
        return ClientGuidanceData.task(entry.instanceKey())
                .map(task -> Component.translatable("mcaquests.log.next", task.action()));
    }


    /** Adds a row control and remembers what it is, so a rebuild can give focus back to it. */
    private void addControl(QuestLogEntry entry, Control control, AbstractWidget widget, int contentY) {
        addScrolledWidget(widget, contentY, ABANDON_H);
        controls.put(new ControlKey(entry.villagerUuid(), entry.questId(), control), widget);
    }

    @Override
    public void tick() {
        // The server pushes a fresh log on every quest change (including the abandon we just sent) and on a
        // regular heartbeat, and both caches swap their list reference on every update even when nothing in
        // it changed. So the lists are compared by content (1.7.0): a rebuild used to follow every
        // heartbeat, re-announcing an unchanged screen to the narrator and resetting hover state. The
        // entries are records, so equality is structural. Guidance is compared by what the layout actually
        // depends on instead -- see layoutSignature.
        List<String> layout = layoutSignature();
        if (!java.util.Objects.equals(rendered, ClientQuestData.active())
                || !java.util.Objects.equals(renderedProjects, ClientProjectData.projects())
                || renderedMode != ClientGuidanceData.mode()
                || !renderedLayout.equals(layout)) {
            ControlKey focused = focusedControl();
            rebuildWidgets();
            restoreFocus(focused);
        }
    }

    /**
     * What the layout depends on outside the quest list: destination controls, rendered row heights
     * and whether there is a map to pin one to. A moving target can change the wrapped line count.
     *
     * <p>The guidance snapshot itself changes about once a second, because the distance in it is
     * different every time the player takes a step. Rebuilding on that took keyboard focus away from
     * whatever the player had just tabbed to, at that same rate.
     */
    private List<String> layoutSignature() {
        List<String> signature = new ArrayList<>(rendered.size() + 5);
        signature.add("mode=" + ClientGuidanceData.mode());
        signature.add("primary=" + ClientGuidanceData.primaryTask().map(task -> task.instanceKey()).orElse(""));
        signature.add("map=" + ClientMapWaypointRegistry.bestPinSupport());
        signature.add("projects=" + projectsHeight(renderedProjects));
        signature.add("notices=" + ClientGuidanceData.notices().stream().map(Component::getString).toList());
        for (QuestLogEntry entry : rendered) {
            signature.add(entry.villagerUuid() + "/" + entry.questId() + "="
                    + drawableDestination(entry).isPresent()
                    + "/choices=" + ClientWorldAffairsData.choicesFor(entry.instanceKey()).size()
                    + "/height=" + entryHeight(entry));
        }
        return signature;
    }

    /** Which row control has focus right now, or null when focus is elsewhere. */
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

    /** Hands focus back to the same control on the same quest, if it still exists. */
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
        // Abandoning destroys progress irreversibly, so make the player name the quest they mean.
        this.minecraft.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                PacketDistributor.sendToServer(
                        new QuestAbandonFromLogC2SPacket(entry.villagerUuid(), entry.questId()));
            }
            this.minecraft.setScreen(this);
        }, Component.translatable("mcaquests.screen.log.abandon_title", entry.title()),
                Component.translatable("mcaquests.screen.log.abandon_confirm")));
    }

    /**
     * Whether this player wants the Townstead context panel. Read here rather than on the server: a
     * CLIENT config spec is not loaded on a dedicated server, and a display preference should be the
     * viewer's own rather than server-wide. Used by both {@link #entryHeight} and the render pass, so
     * the two cannot disagree about how tall an entry is.
     */
    private static boolean showContext() {
        return McaQuestsConfig.CLIENT.showTownsteadQuestContext.get();
    }

    /**
     * An objective's line with its counts appended.
     *
     * <p>The server used to append these itself; sending them as numbers is what lets the bar below
     * exist, and the text has to put them back for the many players who would rather read "3/24" than
     * estimate it off a bar.
     */
    private static Component objectiveText(CardObjective objective) {
        if (objective.unavailable() || objective.required() <= 0) {
            return objective.text();
        }
        return objective.text().copy()
                .append(Component.literal("  (" + objective.current() + "/" + objective.required() + ")"));
    }

    /**
     * Where this quest is sending the player, if anywhere.
     *
     * <p>Read from the client's guidance snapshot rather than from the log entry, because the log
     * entry no longer carries one: {@code QuestLogEntry.TargetHint} named a villager, dropped the
     * dimension and had nothing to say about a quest that was about an ancient city. Both surfaces
     * that answer *where* now read the same source.
     */
    private static Optional<ActiveGuidance> destination(QuestLogEntry entry) {
        if (!McaQuestsConfig.CLIENT.showQuestLogDestination.get() || entry.suspended()) {
            return Optional.empty();
        }
        return ClientGuidanceData.forQuest(entry.questId(), entry.villagerUuid());
    }

    /** The destination as one line, wrapped like everything else on the card. */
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
        // Ready, and the server had nowhere to point: the giver is in no loaded chunk.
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

    /**
     * Drops a waypoint the player owns.
     *
     * <p>Deliberately separate from the automatic ones the tracker publishes: those belong to the
     * quest and are taken away when it ends, which is right for a marker and wrong for a place
     * somebody has decided is worth remembering.
     *
     * <p>The pin goes only to the backends that offer the <em>best</em> durability installed: with
     * JourneyMap present it is saved, and sending it to Xaero as well would put a second marker on the
     * same spot that disappears when the player logs out.
     */
    private void addWaypoint(ActiveGuidance guidance) {
        dev.otectus.mcaquests.client.map.MapActionScreen.open(this, guidance);
    }
    /** A bar is worth drawing only for an objective that is counted and can actually advance. */
    private static boolean showsBar(CardObjective objective) {
        return !objective.unavailable() && objective.required() > 1;
    }

    /** Built once so the height calculation and the draw wrap identical text. */
    private static Component titleLine(QuestLogEntry entry) {
        return entry.title().copy()
                .append(Component.literal(" - ").withStyle(ChatFormatting.GRAY))
                .append(entry.giverName().copy().withStyle(ChatFormatting.GRAY));
    }

    /**
     * Total vertical space one quest occupies, excluding the gap after it. Shared by {@link #init}
     * (button placement) and {@link #render} (drawing) so the two can never drift apart: a line that
     * wraps to three rows and is counted as one puts the Abandon button on top of the text.
     */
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

    /** Height of the whole "Village Projects" section, including its heading; 0 when there are none. */
    private int projectsHeight(List<ProjectLogEntry> projects) {
        if (projects.isEmpty()) {
            return 0;
        }
        int height = 12 + 5; // section heading + divider
        for (ProjectLogEntry project : projects) {
            height += projectHeight(project);
        }
        return height;
    }

    private static Component projectTitleLine(ProjectLogEntry project) {
        return project.title().copy()
                .append(Component.literal(" - ").withStyle(ChatFormatting.GRAY))
                .append(project.sponsorLabel().copy().withStyle(ChatFormatting.GRAY));
    }

    /** Built once so the height calculation and the draw wrap identical text. */
    private static Component projectObjectiveLabel(ProjectObjectiveLine line) {
        net.minecraft.network.chat.MutableComponent label = Component.empty().append(line.label())
                .append(Component.literal("  "))
                .append(Component.translatable("mcaquests.label.project.shared",
                        line.sharedCurrent(), line.required()));
        // Paused, blocked and not-yet-observed rows say so in words and a glyph, not colour alone.
        var status = line.status();
        if (status == dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus.BLOCKED
                || status == dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus.UNAVAILABLE
                || status == dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus.UNOBSERVED) {
            label.append(Component.literal("  " + status.glyph() + " ")).append(status.label());
        }
        return label;
    }

    /** A project kept in the log while an optional mod it needs is missing. */
    private static Component pausedLine(ProjectLogEntry project) {
        return Component.literal("\u23F8 ").append(project.pausedReason().orElse(Component.empty()));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Vanilla's own pattern since 1.21, the one AbstractContainerScreen uses: the background
        // pass runs the full-screen blur and the menu dim, and then everything this screen draws
        // behind its widgets. Screen.render calls it before it draws the widgets, so the z-order is
        // 1.20.1's again -- background, panel, content, widgets, tooltips -- with exactly one
        // background pass a frame.
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);

        List<QuestLogEntry> entries = rendered;
        List<ProjectLogEntry> projects = renderedProjects;
        if (entries.isEmpty() && projects.isEmpty() && renderedNotices.isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.status.no_active_quests"));
            return;
        }

        beginContentClip(graphics);
        int y = renderNotices(graphics);
        for (QuestLogEntry entry : entries) {
            y = renderEntry(graphics, entry, y, mouseX, mouseY) + CARD_GAP;
        }
        if (!projects.isEmpty()) {
            renderProjects(graphics, projects, y);
        }
        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Scrolled widgets must be moved onto their rows before super.render draws them; the panel
        // and the content go in renderBackground above, which super.render calls first.
        applyScrolledVisibility();
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** @return the content-space y of the entry's bottom edge */
    private int renderEntry(GuiGraphics graphics, QuestLogEntry entry, int contentY,
                            int mouseX, int mouseY) {
        int height = entryHeight(entry);
        int top = view.screenY(contentY);
        boolean hovered = hoveringInWell(contentLeft(), top, contentWidth(), height, mouseX, mouseY);
        Panel.card(graphics, contentLeft(), top, contentWidth(), height,
                entry.ready() ? Panel.CardStyle.READY
                        : hovered ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);

        int left = contentLeft() + CARD_PAD;
        int lineY = top + CARD_PAD;
        lineY = CardText.draw(graphics, this.font, titleLine(entry), left, lineY, titleWidth(entry),
                entry.ready() ? Palette.READY : Palette.TITLE) + 1;
        if (!entry.chainLabel().getString().isEmpty()) {
            Panel.icon(graphics, GuiTextures.ICON_CHAIN, left - 1, lineY - 4);
            graphics.drawString(this.font, entry.chainLabel(), left + 14, lineY, Palette.SUBTITLE, false);
            lineY += 10;
        }
        for (CardObjective objective : entry.objectives()) {
            Panel.iconScaled(graphics, ObjectiveGlyphs.of(objective.state()),
                    left + ObjectiveGlyphs.GLYPH_X, lineY + ObjectiveGlyphs.GLYPH_Y,
                    ObjectiveGlyphs.GLYPH_SCALE);
            lineY = CardText.drawBulleted(graphics, this.font, BULLET, objectiveText(objective),
                    left, lineY, wrapWidth(), ObjectiveGlyphs.colour(objective.state()));
            if (showsBar(objective)) {
                Panel.bar(graphics, left + 10, lineY, wrapWidth() - 18,
                        objective.current(), objective.required(), GuiTextures.BAR_GREEN);
                lineY += Panel.barHeight() + 2;
            }
        }
        if (entry.ready()) {
            Panel.icon(graphics, GuiTextures.ICON_OBJ_DONE, left + 3, lineY - 4);
            graphics.drawString(this.font, Component.translatable("mcaquests.status.ready"),
                    left + 20, lineY, Palette.READY, false);
            lineY += 10;
        }
        for (Component line : nextLine(entry).stream().toList()) {
            // The next action, from the same guide the tracker shows (1.9.0). In lockstep with entryHeight.
            lineY = CardText.draw(graphics, this.font, line, left, lineY, wrapWidth(), Palette.TEXT);
        }
        for (Component line : destinationLine(entry).stream().toList()) {
            // Must stay in lockstep with entryHeight, or every button below drifts off its row.
            // Palette.DIRECTION, not Palette.Hud.DIRECTION: this is the light container panel, and the
            // HUD's light-on-dark blue is the one colour in the mod that would be invisible on it.
            lineY = CardText.draw(graphics, this.font, line, left, lineY, wrapWidth(),
                    Palette.DIRECTION);
        }
        for (Component note : entry.notes()) {
            // The rule the server applies (1.8.1). Must stay in lockstep with entryHeight.
            lineY = CardText.draw(graphics, this.font, note, left + 6, lineY, wrapWidth() - 6, Palette.CONTEXT);
        }
        for (Component context : showContext() ? entry.townsteadContext() : List.<Component>of()) {
            // Dimmer than the objectives: this is background about the villager, not a task.
            lineY = CardText.draw(graphics, this.font, context, left + 6, lineY,
                    wrapWidth() - 6, Palette.CONTEXT);
        }
        if (entry.suspended()) {
            // Amber, not red: the quest is on hold, not lost. Progress and frozen baselines are
            // intact and it resumes untouched once whatever it reads is back. Must stay in
            // lockstep with entryHeight, or the Abandon buttons drift off their rows.
            Panel.icon(graphics, GuiTextures.ICON_OBJ_SUSPENDED, left + 3, lineY - 4);
            graphics.drawString(this.font, Component.translatable("mcaquests.status.suspended"),
                    left + 20, lineY, Palette.WARNING, false);
            lineY += 10;
        }
        if (!ClientWorldAffairsData.choicesFor(entry.instanceKey()).isEmpty()) {
            CardText.draw(graphics, this.font, Component.translatable("mcaquests.ui.choice.available_in_details"),
                    left + 6, lineY, wrapWidth() - 6, Palette.HEADING);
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
                contentLeft() + 18, y, Palette.HEADING, false);
        y += 12;
        for (ProjectLogEntry project : projects) {
            y = CardText.draw(graphics, this.font, projectTitleLine(project), left, y, projectTitleWidth(),
                    Palette.TITLE) + 1;
            graphics.drawString(this.font, Component.empty().append(project.scopeLabel())
                    .append(Component.literal("  ")).append(project.phaseLabel()), left + 2, y,
                    Palette.SUBTITLE, false);
            y += 10;
            if (project.pausedReason().isPresent()) {
                y = CardText.draw(graphics, this.font, pausedLine(project), left + 2, y, wrapWidth(), Palette.SUBTITLE);
            }
            for (Component line : projectNext(project).stream().toList()) {
                y = CardText.draw(graphics, this.font, line, left + 2, y, wrapWidth() - 2, Palette.TEXT);
            }
            for (ProjectObjectiveLine line : project.objectives()) {
                boolean done = line.sharedCurrent() >= line.required();
                Panel.iconScaled(graphics,
                        done ? GuiTextures.ICON_OBJ_DONE : GuiTextures.ICON_OBJ_PENDING,
                        left + ObjectiveGlyphs.GLYPH_X, y + ObjectiveGlyphs.GLYPH_Y,
                        ObjectiveGlyphs.GLYPH_SCALE);
                y = CardText.drawBulleted(graphics, this.font, BULLET, projectObjectiveLabel(line),
                        left, y, wrapWidth(), done ? Palette.READY : Palette.OBJECTIVE);
                // Everybody's progress in green, your own share over it in blue -- the numbers were
                // already on the line, but a bar is what makes "nearly there" legible at a glance.
                Panel.contributionBar(graphics, left + 8, y, wrapWidth() - 16,
                        line.sharedCurrent(), line.yourContribution(), line.required());
                y += Panel.barHeight() + 2;
                if (line.yourContribution() > 0) {
                    graphics.drawString(this.font,
                            Component.translatable("mcaquests.label.project.you", line.yourContribution()),
                            left + 10, y, Palette.CONTRIBUTION, false);
                    y += 9;
                }
            }
            y += 6;
        }
    }
}
