package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.map.ClientMapWaypointRegistry;
import dev.otectus.mcaquests.network.C2SRequestWorldAffairsPacket;
import dev.otectus.mcaquests.network.C2SSelectQuestChoicePacket;
import dev.otectus.mcaquests.network.GuideDetailRequestC2SPacket;
import dev.otectus.mcaquests.network.ProjectScopeRequestC2SPacket;
import dev.otectus.mcaquests.network.QuestAreaRequestC2SPacket;
import dev.otectus.mcaquests.network.QuestTrackC2SPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.quest.guidance.GuideDetail;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * One task's detail page (1.9.0): the next action and why, every objective with what counts for it,
 * the people and places it concerns, supplies, the pack's hints, what recently counted or was refused,
 * and why there may be no marker.
 *
 * <p>Opened from a quest or project in the log, or with the Open Task Details key for the followed
 * task. It is a page of the journal and not a new place to manage quests: nothing here hands over
 * goods or claims a reward, which stay with the villager they belong to.
 *
 * <p>The page shows the server's own guide for the task. Opening it tells the server which task is
 * open; the server then sends that task's detail on its ordinary guidance pass, and stops when the
 * page closes or stops asking. Until the first detail arrives the page shows the summary it already
 * has, so it is never blank.
 *
 * <p>Every action is a button reachable by Tab, each objective can be followed on its own, and the
 * whole page is read out as one block of narration, so it works without a mouse and without sight of
 * the colours.
 */
public class QuestDetailScreen extends McaQuestsScreen {

    private static final int PAD = 5;
    private static final int BUTTON_H = 14;
    /** How often the open page renews its request. The server lets one lapse after five seconds. */
    private static final int RENEW_TICKS = 40;

    @Nullable
    private final Screen parent;
    private final String instanceKey;

    /** One drawn line of the page. */
    private record Row(Component text, int indent, int colour, int contentY, int height,
                       @Nullable GuiTextures.Sprite icon, @Nullable CinematicTextures.Icon cinematicIcon,
                       int barCurrent, int barMax, boolean sectionRibbon) {
    }

    private final List<Row> rows = new ArrayList<>();
    @Nullable
    private GuideDetail shownDetail;
    @Nullable
    private TaskGuide shownTask;
    private boolean shownFocused;
    private GuidanceMode shownMode = GuidanceMode.AUTO;
    private String shownPrimaryKey = "";
    @Nullable
    private dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices shownPendingChoices;
    private String shownChoiceNodeId = "";
    private List<ChoiceEntry> shownChoices = List.of();
    private final java.util.Map<String, net.minecraft.client.gui.components.AbstractWidget> actionWidgets = new java.util.LinkedHashMap<>();
    private int cursor;
    private int ticks;

    public QuestDetailScreen(@Nullable Screen parent, String instanceKey) {
        super(Component.translatable("mcaquests.screen.detail.title"));
        this.parent = parent;
        this.instanceKey = instanceKey;
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new GuideDetailRequestC2SPacket(""));
        if (parent != null && this.minecraft != null) {
            this.minecraft.setScreen(parent);
            return;
        }
        super.onClose();
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - PAD * 2);
    }

    private Optional<TaskGuide> task() {
        Optional<GuideDetail> detail = ClientGuidanceData.detail(instanceKey);
        return detail.isPresent() ? detail.map(GuideDetail::task) : ClientGuidanceData.task(instanceKey);
    }

    @Override
    protected void init() {
        super.init();
        if (ticks == 0) {
            PacketDistributor.sendToServer(new GuideDetailRequestC2SPacket(instanceKey));
            PacketDistributor.sendToServer(new C2SRequestWorldAffairsPacket());
        }
        shownDetail = ClientGuidanceData.detail(instanceKey).orElse(null);
        shownTask = task().orElse(null);
        shownMode = ClientGuidanceData.mode();
        shownPrimaryKey = ClientGuidanceData.primaryTask().map(TaskGuide::instanceKey).orElse("");
        shownFocused = shownMode == GuidanceMode.FOCUS && shownPrimaryKey.equals(instanceKey);
        var pendingOpt = ClientWorldAffairsData.pendingChoicesFor(instanceKey);
        shownPendingChoices = pendingOpt.orElse(null);
        shownChoiceNodeId = pendingOpt.map(dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices::currentNodeId).orElse("");
        shownChoices = pendingOpt.map(dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices::choices).orElse(List.of());
        actionWidgets.clear();
        rows.clear();
        cursor = 0;
        if (shownTask != null) {
            build(shownTask, shownDetail);
        }
        view.setContentHeight(cursor + PAD);
        if (GuiTheme.isCinematic()) {
            Component backLabel = Component.translatable("mcaquests.button.back");
            int backW = Math.max(104, CinematicButton.requiredWidth(this.font, backLabel, 20, true));
            addRenderableWidget(CinematicButton.create(backLabel, b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - backW / 2, footerButtonY(), backW, 20)
                    .build());
        } else {
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .bounds(centerX() - 50, footerButtonY(), 100, 20)
                    .build());
        }
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.SCROLL_CREST;
    }

    // ------------------------------------------------------------------------------- page content

    private void build(TaskGuide task, @Nullable GuideDetail detail) {
        boolean cinematic = GuiTheme.isCinematic();
        text(task.title(), 0, uiTitleColor());
        text(Component.translatable("mcaquests.detail.status", task.verb().label(), task.execution().label()),
                0, statusColour(task.execution()));
        gap(3);
        actionButtons(task);
        gap(4);

        heading("mcaquests.detail.section.next");
        text(task.action(), 4, uiTextColor());
        task.reason().ifPresent(reason -> text(reason, 4, uiContextColor()));
        if (task.required() > 0) {
            bar(progressText(task.current(), task.required(), task.unit().label(), task.progressKind().label()),
                    4, task.current(), task.required());
        }
        int warnCol = cinematic ? CinematicPalette.PARCHMENT_WARNING : Palette.WARNING;
        int dirCol = cinematic ? CinematicPalette.PARCHMENT_INFO : Palette.DIRECTION;
        int objCol = cinematic ? CinematicPalette.PARCHMENT_INK : Palette.OBJECTIVE;
        task.detail().ifPresent(line -> text(line, 4, warnCol));
        destination(task).ifPresent(line -> text(line, 4, dirCol));
        text(Component.translatable("mcaquests.detail.location", task.location().label()), 4, uiSubtitleColor());
        task.after().ifPresent(line -> text(line, 4, uiContextColor()));

        if (detail == null) {
            gap(4);
            text(Component.translatable("mcaquests.detail.loading"), 0, uiEmptyColor());
        } else {
            if (!detail.notes().isEmpty()) {
                gap(4);
                heading("mcaquests.detail.section.notes");
                detail.notes().forEach(note -> text(note, 4, warnCol));
            }
            if (!detail.objectives().isEmpty()) {
                gap(4);
                heading("mcaquests.detail.section.objectives");
                for (ObjectiveGuide guide : detail.objectives()) {
                    objective(task, guide);
                }
            }
            if (!detail.recent().isEmpty()) {
                gap(4);
                heading("mcaquests.detail.section.recent");
                detail.recent().forEach(line -> text(line, 4, objCol));
            }
        }
        if (!shownChoices.isEmpty() && !shownChoiceNodeId.isBlank()) {
            final String nodeIdForChoice = shownChoiceNodeId;
            gap(4);
            heading("mcaquests.detail.section.decisions");
            for (ChoiceEntry choice : shownChoices) {
                int bw = Math.max(80, wrapWidth() - 12);
                int bh = cinematic ? 18 : BUTTON_H;
                if (cinematic) {
                    CinematicButton choiceBtn = CinematicButton.create(choice.label(),
                                    b -> PacketDistributor.sendToServer(
                                            new C2SSelectQuestChoicePacket(instanceKey, nodeIdForChoice, choice.choiceId())))
                            .variant(CinematicButton.Variant.PRIMARY_CYAN)
                            .icon(CinematicTextures.Icon.BRANCH_FORK)
                            .active(choice.available())
                            .bounds(contentLeft() + PAD + 4, view.screenY(cursor), bw, bh)
                            .tooltip(!choice.available() && !choice.unavailableReason().getString().isEmpty()
                                    ? choice.unavailableReason() : choice.tooltip())
                            .build();
                    addScrolledWidget(choiceBtn, cursor, bh);
                    actionWidgets.put(JournalLayoutKey.actionId("choice", nodeIdForChoice, choice.choiceId()), choiceBtn);
                } else {
                    McaButton choiceBtn = McaButton.create(choice.label(),
                                    b -> PacketDistributor.sendToServer(
                                            new C2SSelectQuestChoicePacket(instanceKey, nodeIdForChoice, choice.choiceId())))
                            .style(McaButton.Style.COMPACT)
                            .bounds(contentLeft() + PAD + 4, view.screenY(cursor), bw, bh)
                            .tooltip(!choice.available() && !choice.unavailableReason().getString().isEmpty()
                                    ? choice.unavailableReason() : choice.tooltip())
                            .build();
                    choiceBtn.active = choice.available();
                    addScrolledWidget(choiceBtn, cursor, bh);
                    actionWidgets.put(JournalLayoutKey.actionId("choice", nodeIdForChoice, choice.choiceId()), choiceBtn);
                }
                cursor += bh + 3;
                if (!choice.tooltip().getString().isEmpty()) {
                    text(choice.tooltip(), 8, uiContextColor());
                }
                if (!choice.available() && !choice.unavailableReason().getString().isEmpty()) {
                    text(choice.unavailableReason(), 8, warnCol);
                }
            }
        }
        gap(4);
        heading("mcaquests.detail.section.trouble");
        troubleshooting(task).forEach(line -> text(line, 4, objCol));
        gap(4);
        heading("mcaquests.detail.section.help");
        text(Component.translatable("mcaquests.detail.help.ask"), 4, objCol);
    }

    private void actionButtons(TaskGuide task) {
        int x = contentLeft() + PAD;
        int y = cursor;
        boolean primary = ClientGuidanceData.primaryTask()
                .map(current -> current.instanceKey().equals(instanceKey)).orElse(false);
        boolean focused = primary && ClientGuidanceData.mode() == GuidanceMode.FOCUS;
        x = button(x, y, Component.translatable(focused ? "mcaquests.detail.button.unfollow"
                        : "mcaquests.detail.button.follow"),
                Component.translatable(focused ? "mcaquests.detail.tooltip.unfollow"
                        : "mcaquests.detail.tooltip.follow"),
                () -> {
                    if (focused) {
                        PacketDistributor.sendToServer(QuestTrackC2SPacket.auto());
                    } else {
                        follow(task, "");
                    }
                });
        if (task.verb() == dev.otectus.mcaquests.api.guide.GuideVerb.BUILD
                || task.verb() == dev.otectus.mcaquests.api.guide.GuideVerb.DEFEND) {
            x = button(x, y, Component.translatable("mcaquests.detail.button.area"),
                    Component.translatable("mcaquests.tooltip.show_area"), () -> showArea(task));
        }
        if (task.drawable()) {
            x = button(x, y, Component.translatable("mcaquests.detail.button.copy"),
                    Component.translatable("mcaquests.tooltip.copy_coords"), () -> {
                        String plain = GuidanceText.plain(task.target().get());
                        this.minecraft.keyboardHandler.setClipboard(plain);
                        this.minecraft.player.displayClientMessage(
                                Component.translatable("mcaquests.message.coords_copied", plain), true);
                    });
            if (ClientMapWaypointRegistry.backends().stream().anyMatch(b -> b.isUsable() || b.supportsNavigation())) {
                x = button(x, y, Component.translatable("mcaquests.detail.button.map"),
                        Component.translatable("mcaquests.atlas.actions"),
                        () -> task.spatial().ifPresent(guidance ->
                                dev.otectus.mcaquests.client.map.MapActionScreen.open(this, guidance)));
            }
        }
        button(x, y, Component.translatable(ActionLensClient.toggled() ? "mcaquests.detail.button.lens_off"
                        : "mcaquests.detail.button.lens"),
                Component.translatable("mcaquests.detail.tooltip.lens"), () -> {
                    ActionLensClient.setToggled(!ActionLensClient.toggled());
                    if (ActionLensClient.toggled()) {
                        // Straight back to the world, where there is something to look at.
                        this.minecraft.setScreen(null);
                        PacketDistributor.sendToServer(new GuideDetailRequestC2SPacket(""));
                    } else {
                        rebuildWidgets();
                    }
                });
        cursor += (GuiTheme.isCinematic() ? 16 : BUTTON_H) + 2;
    }

    /** Adds one button of the action row, wrapping to a new row when the page is too narrow for it. */
    private int button(int x, int y, Component label, Component tooltip, Runnable action) {
        boolean cinematic = GuiTheme.isCinematic();
        int bh = cinematic ? 16 : BUTTON_H;
        int width = Math.min(wrapWidth(), cinematic
                ? CinematicButton.requiredWidth(this.font, label, bh, false) + 2
                : this.font.width(label) + 14);
        if (x + width > contentRight() - PAD && x > contentLeft() + PAD) {
            cursor += bh + 3;
            x = contentLeft() + PAD;
        }
        if (cinematic) {
            CinematicButton widget = CinematicButton.create(label, b -> action.run())
                    .variant(CinematicButton.Variant.COMPACT_CHIP)
                    .bounds(x, view.screenY(cursor), width, bh)
                    .tooltip(tooltip)
                    .build();
            addScrolledWidget(widget, cursor, bh);
        } else {
            McaButton widget = McaButton.create(label, b -> action.run())
                    .style(McaButton.Style.COMPACT)
                    .bounds(x, view.screenY(cursor), width, bh)
                    .tooltip(tooltip)
                    .build();
            addScrolledWidget(widget, cursor, bh);
        }
        return x + width + 3;
    }

    private void objective(TaskGuide task, ObjectiveGuide guide) {
        boolean cinematic = GuiTheme.isCinematic();
        gap(2);
        GuiTextures.Sprite icon = switch (guide.execution()) {
            case COMPLETE -> GuiTextures.ICON_OBJ_DONE;
            case UNAVAILABLE, PAUSED -> GuiTextures.ICON_OBJ_SUSPENDED;
            case LOST -> GuiTextures.ICON_OBJ_FAILED;
            default -> GuiTextures.ICON_OBJ_PENDING;
        };
        CinematicTextures.Icon cinIcon = switch (guide.execution()) {
            case COMPLETE -> CinematicTextures.Icon.BOX_CHECKED;
            case UNAVAILABLE, PAUSED -> CinematicTextures.Icon.PAUSED;
            case LOST -> CinematicTextures.Icon.BOX_FAILED;
            default -> CinematicTextures.Icon.BOX_EMPTY;
        };
        boolean current = guide.key().equals(task.objectiveKey());
        MutableComponent summary = Component.empty().append(guide.summary());
        if (current) {
            summary.append(Component.literal("  ")).append(Component.translatable("mcaquests.detail.current"));
        }
        int rowY = cursor;
        int doneCol = cinematic ? CinematicPalette.PARCHMENT_READY : Palette.READY;
        row(summary, 14, guide.complete() ? doneCol : uiTextColor(), icon, cinIcon, 0, 0, false);
        if (!guide.complete() && !guide.key().isEmpty()) {
            Component label = Component.translatable("mcaquests.detail.button.follow_objective");
            int bh = cinematic ? 16 : BUTTON_H;
            int width = Math.min(wrapWidth(), cinematic
                    ? CinematicButton.requiredWidth(this.font, label, bh, false) + 2
                    : this.font.width(label) + 12);
            int bx = Math.max(contentLeft() + PAD, contentRight() - PAD - width);
            if (cinematic) {
                CinematicButton follow = CinematicButton.create(label, b -> follow(task, guide.key()))
                        .variant(CinematicButton.Variant.PRIMARY_CYAN)
                        .bounds(bx, view.screenY(cursor), width, bh)
                        .tooltip(Component.translatable("mcaquests.detail.tooltip.follow_objective"))
                        .build();
                addScrolledWidget(follow, cursor, bh);
            } else {
                McaButton follow = McaButton.create(label, b -> follow(task, guide.key()))
                        .style(McaButton.Style.COMPACT)
                        .bounds(bx, view.screenY(cursor), width, bh)
                        .tooltip(Component.translatable("mcaquests.detail.tooltip.follow_objective"))
                        .build();
                addScrolledWidget(follow, cursor, bh);
            }
            cursor += bh + 2;
        }
        if (guide.counted()) {
            bar(progressText(guide.current(), guide.required(), guide.unit().label(), guide.kind().label()),
                    14, guide.current(), guide.required());
        }
        if (guide.complete()) {
            return;
        }
        int objCol = cinematic ? CinematicPalette.PARCHMENT_INK : Palette.OBJECTIVE;
        int warnCol = cinematic ? CinematicPalette.PARCHMENT_WARNING : Palette.WARNING;
        text(guide.instruction(), 14, objCol);
        guide.blockers().forEach(line -> text(line, 14, warnCol));
        labelled("mcaquests.detail.label.supplies", guide.supplies());
        labelled("mcaquests.detail.label.people", guide.people());
        labelled("mcaquests.detail.label.counts", guide.counts());
        labelled("mcaquests.detail.label.hints", guide.hints());
        guide.after().ifPresent(line -> text(line, 14, uiContextColor()));
        if (rowY == cursor) {
            gap(1);
        }
    }

    private void labelled(String key, List<Component> lines) {
        if (lines.isEmpty()) {
            return;
        }
        int objCol = GuiTheme.isCinematic() ? CinematicPalette.PARCHMENT_INK : Palette.OBJECTIVE;
        text(Component.translatable(key), 14, uiSubtitleColor());
        lines.forEach(line -> text(line, 20, objCol));
    }

    private static Component progressText(int current, int required, Component unit, Component kind) {
        return Component.translatable("mcaquests.detail.progress", current, required, unit, kind);
    }

    private Optional<Component> destination(TaskGuide task) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || task.target().isEmpty()) {
            return Optional.empty();
        }
        if (task.target().get().kind() == GuidanceKind.INSTRUCTION) {
            return Optional.of(task.target().get().label());
        }
        return Optional.of(GuidanceText.withRole(task.role(),
                GuidanceText.line(task.target().get(), minecraft.player, minecraft.level)));
    }

    /**
     * Why there may be no marker for this task, told apart: the player's own display choices, a map
     * mod that is not there, a place that is not known, and a quest that is paused. Each of these
     * used to look the same from the outside.
     */
    private List<Component> troubleshooting(TaskGuide task) {
        List<Component> lines = new ArrayList<>();
        GuidanceMode mode = ClientGuidanceData.mode();
        boolean primary = ClientGuidanceData.primaryTask()
                .map(current -> current.instanceKey().equals(instanceKey)).orElse(false);
        if (mode == GuidanceMode.OFF) {
            lines.add(Component.translatable("mcaquests.detail.trouble.off"));
        } else if (!primary) {
            lines.add(Component.translatable(mode == GuidanceMode.FOCUS
                    ? "mcaquests.detail.trouble.other_focus" : "mcaquests.detail.trouble.other_auto"));
        }
        if (task.execution() == ExecutionStatus.PAUSED || task.execution() == ExecutionStatus.UNAVAILABLE) {
            lines.add(Component.translatable("mcaquests.detail.trouble.paused"));
        } else if (!task.drawable()) {
            lines.add(Component.translatable(task.location() == LocationState.NONE
                    ? "mcaquests.detail.trouble.nonspatial" : "mcaquests.detail.trouble.no_place",
                    task.location().label()));
        }
        if (!McaQuestsConfig.CLIENT.showQuestMarker.get()) {
            lines.add(Component.translatable("mcaquests.detail.trouble.marker_hidden"));
        }
        if (!McaQuestsConfig.CLIENT.showQuestTrackerHud.get() || !ClientQuestData.isHudVisible()) {
            lines.add(Component.translatable("mcaquests.detail.trouble.tracker_hidden"));
        }
        if (ClientMapWaypointRegistry.isEmpty()) {
            lines.add(Component.translatable("mcaquests.detail.trouble.no_map"));
        } else if (!McaQuestsConfig.CLIENT.mapWaypoints.get()) {
            lines.add(Component.translatable("mcaquests.detail.trouble.map_off"));
        }
        if (lines.isEmpty()) {
            lines.add(Component.translatable("mcaquests.detail.trouble.none"));
        }
        return lines;
    }

    private static int statusColour(ExecutionStatus status) {
        if (GuiTheme.isCinematic()) {
            return switch (status) {
                case COMPLETE -> CinematicPalette.PARCHMENT_READY;
                case BLOCKED, WAITING, UNAVAILABLE, PAUSED -> CinematicPalette.PARCHMENT_WARNING;
                case LOST -> CinematicPalette.PARCHMENT_URGENT;
                default -> CinematicPalette.PARCHMENT_INK_MUTED;
            };
        }
        return switch (status) {
            case COMPLETE -> Palette.READY;
            case BLOCKED, WAITING, UNAVAILABLE, PAUSED -> Palette.WARNING;
            case LOST -> Palette.URGENT;
            default -> Palette.SUBTITLE;
        };
    }

    private void follow(TaskGuide task, String objectiveKey) {
        PacketDistributor.sendToServer(task.kind() == TaskGuide.Kind.PROJECT
                ? QuestTrackC2SPacket.project(task.instanceKey(), objectiveKey)
                : QuestTrackC2SPacket.objective(task.villagerUuid(), task.id(), objectiveKey));
    }

    private void showArea(TaskGuide task) {
        if (task.kind() == TaskGuide.Kind.PROJECT) {
            BuildAreaClient.expect(null);
            PacketDistributor.sendToServer(new ProjectScopeRequestC2SPacket(task.instanceKey()));
        } else {
            BuildAreaClient.expect(BuildAreaClient.questKey(task.villagerUuid(), task.id()));
            PacketDistributor.sendToServer(new QuestAreaRequestC2SPacket(task.villagerUuid(), task.id()));
        }
        this.minecraft.setScreen(null);
        PacketDistributor.sendToServer(new GuideDetailRequestC2SPacket(""));
    }

    // ------------------------------------------------------------------------------- row helpers

    private void heading(String key) {
        if (GuiTheme.isCinematic()) {
            rows.add(new Row(Component.translatable(key), 0, uiHeadingColor(), cursor, 16, null,
                    CinematicTextures.Icon.OBJECTIVES, 0, 0, true));
            cursor += 17;
            return;
        }
        row(Component.translatable(key), 0, Palette.HEADING, null, null, 0, 0, false);
    }

    private void text(Component line, int indent, int colour) {
        if (line.getString().isEmpty()) {
            return;
        }
        row(line, indent, colour, null, null, 0, 0, false);
    }

    private void bar(Component line, int indent, int current, int max) {
        row(line, indent, GuiTheme.isCinematic() ? CinematicPalette.PARCHMENT_INK : Palette.OBJECTIVE,
                null, null, current, Math.max(1, max), false);
    }

    private void row(Component line, int indent, int colour, @Nullable GuiTextures.Sprite icon,
                     @Nullable CinematicTextures.Icon cinIcon, int barCurrent, int barMax, boolean ribbon) {
        int height = CardText.height(this.font, line, Math.max(20, wrapWidth() - indent))
                + (barMax > 0 ? Panel.barHeight() + 2 : 0);
        rows.add(new Row(line, indent, colour, cursor, height, icon, cinIcon, barCurrent, barMax, ribbon));
        cursor += height;
    }

    private void gap(int pixels) {
        cursor += pixels;
    }

    // ------------------------------------------------------------------------------- lifecycle

    @Override
    public void tick() {
        super.tick();
        ticks++;
        if (ticks % RENEW_TICKS == 0) {
            PacketDistributor.sendToServer(new GuideDetailRequestC2SPacket(instanceKey));
        }
        GuideDetail detail = ClientGuidanceData.detail(instanceKey).orElse(null);
        TaskGuide current = task().orElse(null);
        GuidanceMode nowMode = ClientGuidanceData.mode();
        String nowPrimaryKey = ClientGuidanceData.primaryTask().map(TaskGuide::instanceKey).orElse("");
        boolean nowFocused = nowMode == GuidanceMode.FOCUS && nowPrimaryKey.equals(instanceKey);
        var nowPending = ClientWorldAffairsData.pendingChoicesFor(instanceKey).orElse(null);
        // Rebuilt when what the page says has changed, not every time a packet arrives: a moving
        // target resends the same page with a new position once a second, and rebuilding the widgets
        // on each would take the keyboard focus away from whoever is tabbing through them.
        if (!sameText(detail, shownDetail) || !sameSummary(current, shownTask)
                || nowFocused != shownFocused || nowMode != shownMode
                || !nowPrimaryKey.equals(shownPrimaryKey)
                || !ClientWorldAffairsData.samePendingChoices(shownPendingChoices, nowPending)) {
            int priorScroll = view.scroll();
            String focusedId = focusedActionId();
            rebuildWidgets();
            view.setScroll(priorScroll);
            if (focusedId != null) {
                var restored = actionWidgets.get(focusedId);
                if (restored != null) {
                    setFocused(restored);
                }
            }
        }
    }

    @Nullable
    private String focusedActionId() {
        var focused = getFocused();
        for (var entry : actionWidgets.entrySet()) {
            if (entry.getValue() == focused) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static boolean sameSummary(@Nullable TaskGuide a, @Nullable TaskGuide b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.action().getString().equals(b.action().getString()) && a.execution() == b.execution()
                && a.current() == b.current() && a.required() == b.required()
                && a.location() == b.location() && a.drawable() == b.drawable()
                && a.detail().map(Component::getString).equals(b.detail().map(Component::getString));
    }

    private static boolean sameText(@Nullable GuideDetail a, @Nullable GuideDetail b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a.objectives().size() != b.objectives().size() || a.recent().size() != b.recent().size()
                || a.notes().size() != b.notes().size()) {
            return false;
        }
        for (int i = 0; i < a.objectives().size(); i++) {
            ObjectiveGuide x = a.objectives().get(i);
            ObjectiveGuide y = b.objectives().get(i);
            if (x.execution() != y.execution() || x.current() != y.current() || x.required() != y.required()
                    || !x.instruction().getString().equals(y.instruction().getString())
                    || !strings(x.counts()).equals(strings(y.counts()))
                    || !strings(x.blockers()).equals(strings(y.blockers()))
                    || !strings(x.supplies()).equals(strings(y.supplies()))
                    || !strings(x.people()).equals(strings(y.people()))
                    || !strings(x.hints()).equals(strings(y.hints()))) {
                return false;
            }
        }
        return strings(a.recent()).equals(strings(b.recent())) && strings(a.notes()).equals(strings(b.notes()));
    }

    private static List<String> strings(List<Component> lines) {
        return lines.stream().map(Component::getString).toList();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);
        if (shownTask == null) {
            renderEmptyState(graphics, Component.translatable("mcaquests.detail.gone"));
            return;
        }
        boolean cinematic = GuiTheme.isCinematic();
        float alpha = cinematicAlpha(partialTick);
        beginContentClip(graphics);
        int left = contentLeft() + PAD;
        for (Row row : rows) {
            int y = view.screenY(row.contentY());
            if (y + row.height() < wellTop() || y > wellBottom()) {
                continue;
            }
            if (cinematic && row.sectionRibbon()) {
                CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, wrapWidth(),
                        row.cinematicIcon(), row.text(), alpha);
                continue;
            }
            if (cinematic && row.cinematicIcon() != null) {
                CinematicNineSlice.blitIcon(graphics, row.cinematicIcon(), left + 1, y, 10, alpha);
            } else if (row.icon() != null) {
                Panel.iconScaled(graphics, row.icon(), left + ObjectiveGlyphs.GLYPH_X, y + ObjectiveGlyphs.GLYPH_Y,
                        ObjectiveGlyphs.GLYPH_SCALE);
            }
            int below = CardText.draw(graphics, this.font, row.text(), left + row.indent(), y,
                    Math.max(20, wrapWidth() - row.indent()), row.colour());
            if (row.barMax() > 0) {
                if (cinematic) {
                    CinematicPrimitives.drawProgressBar(graphics, left + row.indent(), below,
                            Math.max(20, wrapWidth() - row.indent() - 8),
                            row.barCurrent(), row.barMax(), CinematicTextures.BAR_EMERALD, alpha);
                } else {
                    Panel.bar(graphics, left + row.indent(), below,
                            Math.max(20, wrapWidth() - row.indent() - 8),
                            row.barCurrent(), row.barMax(), GuiTextures.BAR_GREEN);
                }
            }
        }
        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (shownTask != null) {
            applyScrolledVisibility();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** The whole page as narration: the title, then every line in order. */
    @Override
    protected void updateNarratedWidget(NarrationElementOutput output) {
        super.updateNarratedWidget(output);
        if (rows.isEmpty()) {
            return;
        }
        MutableComponent all = Component.empty();
        for (Row row : rows) {
            all.append(row.text()).append(Component.literal(". "));
        }
        output.add(NarratedElementType.HINT, all);
    }
}
