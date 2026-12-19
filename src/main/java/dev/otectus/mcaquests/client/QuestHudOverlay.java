package dev.otectus.mcaquests.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.HudAnchor;
import dev.otectus.mcaquests.McaQuestsConfig.HudBackground;
import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.TrackerBackground;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicConfirmScreen;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.map.MapContextScreen;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.ProjectObjectiveLine;
import dev.otectus.mcaquests.project.ProjectLogEntry;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.LayeredDraw;

import java.util.ArrayList;
import java.util.Optional;
import java.util.List;

/**
 * HUD tracker for active MCA quests — each shows its title, giver, and first objective. Position is
 * fully configurable via {@code questTrackerAnchor} (corner) + {@code questTrackerX/Y} offsets (spec section 21).
 *
 * <p>The background is either the mod's nine-sliced panel or a soft, borderless gradient wash that
 * fades in from the top; {@code questTrackerStyle} picks between them, {@code questTrackerOpacity}
 * scales whichever one is drawn without touching the text on top of it, and {@code questTrackerBackground}
 * still decides whether there is one at all.
 *
 * <p>Right-anchored lines keep their indent. They used to lose it — every line was flushed to the
 * right edge, so heading, quest and objective all started in the same column and the hierarchy the
 * indents exist to show was visible in two corners out of four.
 */
public class QuestHudOverlay implements LayeredDraw.Layer {

    private static final int LINE_HEIGHT = 12;
    /** A section heading's row, which is taller because it carries a 16px glyph. */
    private static final int HEADING_HEIGHT = 15;
    /** Blank space above the first row of a quest or project, so the tracker reads as blocks. */
    private static final int GROUP_GAP = 4;
    private static final int PADDING = 2;
    /** The glyph gutter on a heading row. */
    private static final int ICON_GUTTER = 18;
    /** Below this many ticks remaining the countdown turns red ("expiring"); amber above it. */
    private static final long URGENT_TICKS = 1200L; // ~1 minute
    /** The widest a tracker row may get before it wraps, in scaled pixels. */
    private static final int MAX_LINE_WIDTH = 200;
    /** Half of a boss bar (and of the hotbar), which own the middle of the screen. */
    private static final int CENTRE_HALF_WIDTH = 91;
    private static final int MIN_LANE_WIDTH = 100;

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        Minecraft minecraft = Minecraft.getInstance();
        if (!ClientQuestData.isHudVisible()
                || minecraft.options.hideGui
                || minecraft.screen instanceof McaQuestsScreen
                || minecraft.screen instanceof CinematicConfirmScreen
                || minecraft.screen instanceof MapContextScreen) {
            return;
        }
        // The tracker's own text size, independent of the GUI scale and of the world marker's. The
        // whole block is laid out and wrapped in a screen that is 1/scale as large and drawn through
        // one pose scale, so every measurement inside stays in the units the rows were wrapped in.
        float scale = McaQuestsConfig.CLIENT.questTrackerScale.get() / 100.0F;
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1.0F);
        try {
            renderTracker(graphics, minecraft, Math.round(screenWidth / scale), Math.round(screenHeight / scale));
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void renderTracker(GuiGraphics graphics, Minecraft minecraft, int screenWidth, int screenHeight) {
        List<QuestLogEntry> entries = McaQuestsConfig.CLIENT.showQuestTrackerHud.get()
                ? ClientQuestData.active() : List.of();
        List<ProjectLogEntry> projects = McaQuestsConfig.CLIENT.showProjectTrackerHud.get()
                ? ClientProjectData.projects() : List.of();
        if (entries.isEmpty() && projects.isEmpty() && ProgressFeedback.current().isEmpty()
                && ClientGuidanceData.notices().isEmpty()) {
            return;
        }
        Font font = minecraft.font;
        long gameTime = minecraft.level != null ? minecraft.level.getGameTime() : 0L;

        List<Line> lines = new ArrayList<>();
        McaQuestsConfig.Client.TrackerPreset preset = McaQuestsConfig.CLIENT.trackerPreset.get();
        GuidanceMode mode = ClientGuidanceData.mode();
        String primaryKey = ClientGuidanceData.primaryTask().map(TaskGuide::instanceKey).orElse("");
        if (!entries.isEmpty()) {
            List<Integer> shown = HudRows.visible(entries.stream()
                            .map(entry -> entry.tracked() || entry.instanceKey().equals(primaryKey)).toList(),
                    McaQuestsConfig.CLIENT.questTrackerMaxEntries.get());
            // The heading says how guidance is set, in words: no lit pin used to mean both "pick for
            // me" and "show nothing", and the difference matters to what the player expects to see.
            addHeading(lines, font, screenWidth, Component.translatable(switch (mode) {
                        case AUTO -> "mcaquests.hud.title.auto";
                        case OFF -> "mcaquests.hud.title.off";
                        case FOCUS -> "mcaquests.hud.title";
                    }), Palette.Hud.TITLE, GuiTextures.ICON_QUEST);
            for (int row = 0; row < shown.size(); row++) {
                QuestLogEntry entry = entries.get(shown.get(row));
                // The guide is used only when it is about this accepted copy: a log from one revision
                // and a guide from another must not be stitched into one card.
                Optional<TaskGuide> task = ClientGuidanceData.task(entry.instanceKey());
                boolean primary = entry.instanceKey().equals(primaryKey);
                MutableComponent title = entry.title().copy()
                        .append(Component.literal(" - ").withStyle(style -> style.withColor(Palette.Hud.SUBTITLE & 0xFFFFFF)))
                        .append(entry.giverName().copy().withStyle(style -> style.withColor(Palette.Hud.SUBTITLE & 0xFFFFFF)));
                // "Ready" in words as well as in colour. The row was green and nothing else, which is
                // no information at all to a player who cannot tell it from the objective green above
                // it, and none whatsoever to one who is colour-blind.
                if (entry.ready()) {
                    title.append(Component.translatable("mcaquests.hud.ready_suffix")
                            .withStyle(style -> style.withColor(Palette.Hud.SUBTITLE & 0xFFFFFF)));
                }
                int color = entry.ready() ? Palette.Hud.READY : Palette.Hud.TEXT;
                // Every quest after the first opens with a gap, so its rows read as one block rather
                // than as more of the quest above.
                int gap = row == 0 ? 0 : GROUP_GAP;
                // A dot marks the task the marker and the outline are about. Drawn rather than
                // implied by position, because the tracker lists several and it is not always first.
                if (primary) {
                    addIcon(lines, font, screenWidth, title, color, 2, GuiTextures.ICON_DOT, gap);
                } else {
                    addText(lines, font, screenWidth, title, color, 2, gap);
                }
                if (task.isPresent()) {
                    taskRows(lines, font, screenWidth, task.get(), primary, preset, minecraft);
                } else if (!entry.objectives().isEmpty()) {
                    // No guide for this copy yet (the server's summary is capped, or has not arrived):
                    // the log's own first unfinished objective, as before 1.9.0.
                    CardObjective first = firstIncomplete(entry.objectives());
                    if (first.unavailable() || first.required() <= 0) {
                        addText(lines, font, screenWidth, first.text(), Palette.Hud.OBJECTIVE, 6, 0);
                    } else {
                        addBar(lines, font, screenWidth, first.text().copy().append(Component.literal(
                                        "  " + first.current() + "/" + first.required())),
                                first.satisfied() ? Palette.Hud.READY : Palette.Hud.OBJECTIVE, 6,
                                first.current(), first.required());
                    }
                    if (McaQuestsConfig.CLIENT.showQuestTargetDirection.get()) {
                        guidanceLine(entry, minecraft).ifPresent(line ->
                                addText(lines, font, screenWidth, line, Palette.Hud.DIRECTION, 6, 0));
                    }
                }
                // A live deadline countdown for quests with a time-based failure (none when ready to turn
                // in). A paused quest's clock is stopped on the server, so its countdown says so instead
                // of ticking down toward a deadline that is not approaching.
                if (entry.deadlineGameTime().isPresent() && !entry.ready()) {
                    if (entry.suspended()) {
                        addText(lines, font, screenWidth, Component.translatable("mcaquests.hud.deadline_paused"),
                                Palette.Hud.WARNING, 6, 0);
                    } else {
                        long remaining = Math.max(0L, entry.deadlineGameTime().getAsLong() - gameTime);
                        addText(lines, font, screenWidth,
                                Component.translatable("mcaquests.hud.deadline", formatCountdown(remaining)),
                                remaining <= URGENT_TICKS ? Palette.Hud.URGENT : Palette.Hud.WARNING, 6, 0);
                    }
                }
            }
            int unseen = entries.size() - shown.size();
            if (unseen > 0) {
                // Says the list goes on, rather than letting a quest silently fall off the tracker.
                addText(lines, font, screenWidth,
                        Component.translatable("mcaquests.hud.more", unseen),
                        Palette.Hud.OBJECTIVE, 2, GROUP_GAP);
            }
        }
        if (!projects.isEmpty()) {
            int pmax = Math.min(projects.size(), McaQuestsConfig.CLIENT.projectTrackerMaxEntries.get());
            addHeading(lines, font, screenWidth, Component.translatable("mcaquests.hud.projects"),
                    Palette.Hud.HEADING, GuiTextures.ICON_PROJECT);
            for (int i = 0; i < pmax; i++) {
                ProjectLogEntry project = projects.get(i);
                Optional<TaskGuide> task = ClientGuidanceData.task(project.instanceKey());
                boolean primary = !primaryKey.isEmpty() && project.instanceKey().equals(primaryKey);
                MutableComponent header = project.title().copy()
                        .append(Component.literal(" \u00B7 ").withStyle(style -> style.withColor(Palette.Hud.SUBTITLE & 0xFFFFFF)))
                        .append(project.phaseLabel().copy().withStyle(style -> style.withColor(Palette.Hud.SUBTITLE & 0xFFFFFF)));
                if (primary) {
                    addIcon(lines, font, screenWidth, header, Palette.Hud.TEXT, 2, GuiTextures.ICON_DOT,
                            i == 0 ? 0 : GROUP_GAP);
                } else {
                    addText(lines, font, screenWidth, header, Palette.Hud.TEXT, 2, i == 0 ? 0 : GROUP_GAP);
                }
                ProjectObjectiveLine first = firstIncomplete(project);
                if (project.pausedReason().isPresent()) {
                    // Paused because an optional mod it needs is missing: say so instead of a counter.
                    addText(lines, font, screenWidth, Component.literal("\u23F8 ").append(project.pausedReason().get()),
                            Palette.Hud.WARNING, 6, 0);
                } else if (task.isPresent()) {
                    taskRows(lines, font, screenWidth, task.get(), primary, preset, minecraft);
                } else if (first != null) {
                    // The counts were already here; the bar under them is what makes "nearly there"
                    // readable without stopping to do the division.
                    addBar(lines, font, screenWidth, first.label().copy()
                                    .append(Component.literal("  " + first.sharedCurrent() + "/" + first.required())),
                            Palette.Hud.OBJECTIVE, 6, first.sharedCurrent(), first.required());
                }
            }
        }
        // A reward waiting to be paid: said once, briefly, with the details in the quest log.
        if (!ClientGuidanceData.notices().isEmpty()) {
            addText(lines, font, screenWidth, Component.literal("\u26A0 ").append(
                            Component.translatable("mcaquests.hud.reward_pending")), Palette.Hud.WARNING, 2, GROUP_GAP);
        }
        // What just counted, for a few seconds: "The Fevered Word: 2 / 3 people".
        for (Component line : ProgressFeedback.current()) {
            addText(lines, font, screenWidth, Component.literal("\u2714 ").append(line), Palette.Hud.READY, 2, GROUP_GAP);
        }
        if (lines.isEmpty()) {
            return;
        }

        int blockWidth = 0;
        int blockHeight = 0;
        for (Line line : lines) {
            blockWidth = Math.max(blockWidth, line.leftGutter() + line.indent() + font.width(line.text()));
            blockHeight += line.height();
        }

        HudAnchor anchor = McaQuestsConfig.CLIENT.questTrackerAnchor.get();
        int offsetX = McaQuestsConfig.CLIENT.questTrackerX.get();
        int offsetY = McaQuestsConfig.CLIENT.questTrackerY.get();
        boolean right = anchor == HudAnchor.TOP_RIGHT || anchor == HudAnchor.BOTTOM_RIGHT;
        boolean bottom = anchor == HudAnchor.BOTTOM_LEFT || anchor == HudAnchor.BOTTOM_RIGHT;

        int originX = right ? screenWidth - offsetX - blockWidth : offsetX;
        int originY = bottom ? screenHeight - offsetY - blockHeight : offsetY;
        int rightEdge = originX + blockWidth;

        // Two distinct treatments, not two names for the same dark rectangle: PANEL is the nine-sliced
        // HUD plate, SHADED a soft wash that fades in from the top and leaves the world showing through.
        // questTrackerOpacity scales whichever one is drawn, and never the text on top of it.
        boolean cinematicHud = GuiTheme.useCinematicHud();
        if (McaQuestsConfig.CLIENT.questTrackerBackground.get()) {
            int padded = PADDING + (cinematicHud ? 4 : 2);
            int opacity = McaQuestsConfig.CLIENT.questTrackerOpacity.get();
            if (McaQuestsConfig.CLIENT.questTrackerStyle.get() == HudBackground.PANEL) {
                if (cinematicHud) {
                    // Keep the entire bevel visible at the default four-pixel HUD offset.
                    // Trim only the outer padding so configured text anchors stay fixed.
                    int left = Math.max(0, originX - padded);
                    int top = Math.max(0, originY - padded);
                    int endX = Math.min(screenWidth, rightEdge + padded);
                    int endY = Math.min(screenHeight, originY + blockHeight + padded);
                    CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.HUD_PLATE,
                            left, top, Math.max(0, endX - left), Math.max(0, endY - top),
                            TrackerBackground.panelAlpha(opacity));
                } else {
                    try {
                        if (opacity < 100) {
                            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, TrackerBackground.panelAlpha(opacity));
                        }
                        Panel.hud(graphics, originX - padded, originY - padded,
                                blockWidth + padded * 2, blockHeight + padded * 2);
                    } finally {
                        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                    }
                }
            } else {
                int[] wash = TrackerBackground.shadedGradient(opacity);
                graphics.fillGradient(originX - PADDING, originY - PADDING,
                        rightEdge + PADDING, originY + blockHeight + PADDING, wash[0], wash[1]);
            }
        }

        int y = originY;
        for (Line line : lines) {
            int textWidth = font.width(line.text());
            int rowY = y + line.gapAbove();
            int x = right
                    ? rightEdge - line.indent() - textWidth
                    : originX + line.leftGutter() + line.indent();
            if (line.icon() != null) {
                int iconX = right ? rightEdge - line.indent() - textWidth - ICON_GUTTER : originX;
                if (cinematicHud) {
                    CinematicTextures.Icon cinIcon = mapHudIcon(line.icon(), line.heading());
                    if (line.heading()) {
                        CinematicNineSlice.blitIcon(graphics, cinIcon, iconX + 1, rowY - 2, 12, 1.0F);
                    } else {
                        CinematicNineSlice.blitIcon(graphics, cinIcon, iconX + 3, rowY, 9, 1.0F);
                    }
                } else if (line.heading()) {
                    Panel.icon(graphics, line.icon(), iconX, rowY - 4);
                } else {
                    Panel.iconScaled(graphics, line.icon(), iconX + 4, rowY - 1, 0.5F);
                }
            }
            int drawCol = cinematicHud ? remapHudColor(line.color()) : line.color();
            graphics.drawString(font, line.text(), x, rowY, drawCol);
            if (line.heading() && cinematicHud) {
                graphics.fill(originX, rowY + 10, originX + blockWidth, rowY + 11,
                        CinematicPalette.DIVIDER_SUBTLE);
            }
            if (line.barMax() > 0) {
                if (cinematicHud) {
                    CinematicPrimitives.drawProgressBar(graphics, x, rowY + LINE_HEIGHT - 1,
                            Math.max(12, textWidth), line.barCurrent(), line.barMax(),
                            CinematicTextures.BAR_EMERALD, 1.0F);
                } else {
                    Panel.bar(graphics, x, rowY + LINE_HEIGHT - 1, Math.max(8, textWidth), line.barCurrent(), line.barMax(),
                            GuiTextures.BAR_GREEN);
                }
            }
            y += line.height();
        }
    }

    private static CinematicTextures.Icon mapHudIcon(GuiTextures.Sprite sprite, boolean heading) {
        if (sprite == GuiTextures.ICON_PROJECT) {
            return CinematicTextures.Icon.PROJECT;
        }
        if (sprite == GuiTextures.ICON_DOT) {
            return CinematicTextures.Icon.COMPASS;
        }
        return heading ? CinematicTextures.Icon.SCROLL_CREST : CinematicTextures.Icon.CHECK;
    }

    private static int remapHudColor(int color) {
        if (color == Palette.Hud.TITLE) {
            return CinematicPalette.SPEAKER_GOLD;
        }
        if (color == Palette.Hud.HEADING) {
            return CinematicPalette.GOLD_LIGHT;
        }
        if (color == Palette.Hud.DIRECTION) {
            return CinematicPalette.HUD_DIRECTION;
        }
        if (color == Palette.Hud.OBJECTIVE) {
            return CinematicPalette.TEXT_PRIMARY;
        }
        if (color == Palette.Hud.SUBTITLE) {
            return CinematicPalette.TEXT_MUTED;
        }
        if (color == Palette.Hud.READY) {
            return CinematicPalette.READY_LIGHT;
        }
        if (color == Palette.Hud.WARNING) {
            return CinematicPalette.WARNING_LIGHT;
        }
        if (color == Palette.Hud.URGENT) {
            return CinematicPalette.URGENT_LIGHT;
        }
        return color;
    }

    /** A plain row of text, wrapped if it is too wide or carries line breaks. */
    private static void addText(List<Line> lines, Font font, int screenWidth, Component text, int color,
                                int indent, int gapAbove) {
        addWrapped(lines, font, screenWidth, text, color, indent, null, false, 0, 0, gapAbove);
    }

    /** A section heading, wrapped like any other row. */
    private static void addHeading(List<Line> lines, Font font, int screenWidth, Component text, int color,
                                   GuiTextures.Sprite icon) {
        addWrapped(lines, font, screenWidth, text, color, 0, icon, true, 0, 0, 0);
    }

    /** A glyphed row that is not a section heading. */
    private static void addIcon(List<Line> lines, Font font, int screenWidth, Component text, int color,
                                int indent, GuiTextures.Sprite icon, int gapAbove) {
        addWrapped(lines, font, screenWidth, text, color, indent, icon, false, 0, 0, gapAbove);
    }

    /** A row with a progress bar beneath it; the bar goes under the last wrapped line. */
    private static void addBar(List<Line> lines, Font font, int screenWidth, Component text, int color,
                               int indent, int current, int max) {
        addWrapped(lines, font, screenWidth, text, color, indent, null, false, current, max, 0);
    }

    /** Room beside the boss bars and hotbar, in tracker units; only small or heavily scaled screens go below the cap. */
    static int laneWidth(int screenWidth, float scale, int offsetX) {
        int lane = screenWidth / 2 - Math.round(CENTRE_HALF_WIDTH / scale) - offsetX - 8;
        return Math.min(Math.min(MAX_LINE_WIDTH, screenWidth / 2), Math.max(MIN_LANE_WIDTH, lane));
    }

    /**
     * Splits one built component into as many rows as it needs and appends them.
     *
     * <p>Every row goes through here because the tracker does not own its text: an add-on can hand it
     * an objective component with newlines in it (a bounty poster, say), and drawn as a single string
     * that is a row of missing-glyph boxes running off the screen. The screens have always wrapped
     * their text through {@link CardText}; the HUD does the same, and caps its own width besides.
     *
     * <p>The glyph and the gap above belong to the first row, the bar to the last, so a wrapped row
     * still reads — and measures — as one block.
     */
    private static void addWrapped(List<Line> lines, Font font, int screenWidth, Component text, int color,
                                   int indent, GuiTextures.Sprite icon, boolean heading,
                                   int barCurrent, int barMax, int gapAbove) {
        int gutter = icon != null ? ICON_GUTTER : 0;
        int wrapWidth = Math.max(40, laneWidth(screenWidth, McaQuestsConfig.CLIENT.questTrackerScale.get() / 100.0F,
                McaQuestsConfig.CLIENT.questTrackerX.get()) - gutter - indent);
        List<FormattedCharSequence> parts = font.split(text, wrapWidth);
        for (int i = 0; i < parts.size(); i++) {
            FormattedCharSequence part = parts.get(i);
            boolean first = i == 0;
            boolean last = i == parts.size() - 1;
            int gap = first ? gapAbove : 0;
            if (first && heading) {
                lines.add(Line.heading(part, color, icon));
            } else if (first && icon != null) {
                lines.add(Line.icon(part, color, indent, icon, gap));
            } else if (last && barMax > 0) {
                lines.add(Line.withBar(part, color, indent, gap, barCurrent, barMax));
            } else {
                lines.add(Line.of(part, color, indent, gap));
            }
        }
    }

    /**
     * The rows under a task's title: the Next Action card for the primary task, one line for the rest.
     *
     * <p>The card says, in order: what to do; how far along it is and in what unit; where, or what the
     * place is to the task when it is not simply where to act; and one more line when something is in
     * the way or follows. {@code HELPFUL} shows that for the primary task and the action alone for the
     * others; {@code QUIET} shows the primary task's action and nothing else; {@code DETAILED} shows
     * the whole card for every task.
     */
    private static void taskRows(List<Line> lines, Font font, int screenWidth, TaskGuide task, boolean primary,
                                 McaQuestsConfig.Client.TrackerPreset preset, Minecraft minecraft) {
        boolean full = preset == McaQuestsConfig.Client.TrackerPreset.DETAILED
                || primary && preset == McaQuestsConfig.Client.TrackerPreset.HELPFUL;
        if (!primary && preset == McaQuestsConfig.Client.TrackerPreset.QUIET) {
            return;
        }
        int actionColour = switch (task.execution()) {
            case COMPLETE -> Palette.Hud.READY;
            case PAUSED, UNAVAILABLE, LOST, BLOCKED -> Palette.Hud.OBJECTIVE;
            default -> task.ready() ? Palette.Hud.READY : Palette.Hud.OBJECTIVE;
        };
        // Glyph and word for a state that is not simply "do this": a shape, never colour alone.
        String marker = switch (task.execution()) {
            case PAUSED, UNAVAILABLE -> "\u23F8 ";
            case WAITING -> "\u231B ";
            case LOST -> "\u2716 ";
            case BLOCKED -> "! ";
            default -> "";
        };
        Component action = marker.isEmpty() ? task.action() : Component.empty()
                .append(Component.literal(marker).withStyle(style -> style.withColor(Palette.Hud.WARNING)))
                .append(task.action());
        if (full && task.required() > 1) {
            addBar(lines, font, screenWidth, Component.empty().append(action).append(Component.literal("  "))
                            .append(Component.translatable("mcaquests.hud.progress", task.current(), task.required(),
                                    task.unit().label())),
                    actionColour, 6, task.current(), task.required());
        } else {
            addText(lines, font, screenWidth, action, actionColour, 6, 0);
        }
        if (!full) {
            return;
        }
        task.reason().ifPresent(reason ->
                addText(lines, font, screenWidth, reason, Palette.Hud.SUBTITLE, 6, 0));
        if (McaQuestsConfig.CLIENT.showQuestTargetDirection.get() && minecraft.player != null
                && task.target().isPresent()) {
            Component where = GuidanceText.line(task.target().get(), minecraft.player, minecraft.level);
            addText(lines, font, screenWidth,
                    task.drawable() ? GuidanceText.withRole(task.role(), where) : where,
                    Palette.Hud.DIRECTION, 6, 0);
        }
        task.detail().ifPresent(detail ->
                addText(lines, font, screenWidth, detail, Palette.Hud.SUBTITLE, 6, 0));
        if (preset == McaQuestsConfig.Client.TrackerPreset.DETAILED || task.target().isEmpty()) {
            task.after().ifPresent(after ->
                    addText(lines, font, screenWidth, after, Palette.Hud.SUBTITLE, 6, 0));
        }
        if (preset == McaQuestsConfig.Client.TrackerPreset.DETAILED && task.required() > 0) {
            addText(lines, font, screenWidth, task.progressKind().label(), Palette.Hud.SUBTITLE, 6, 0);
        }
    }

    /**
     * The one line that answers "where do I go next", for this row's quest.
     *
     * <p>Every active quest that can name a place gets one. It used to be the marked quest's line and
     * nothing else, so a player holding "enter an ancient city" and "kill eight blazes in a fortress"
     * was told where one of them was and left to guess at the other — both answers existed on the
     * server, and only one was ever sent.
     *
     * <p>Silent once the quest is ready to hand in, because at that point the guidance is the giver
     * and the row already names them.
     */
    private static Optional<Component> guidanceLine(QuestLogEntry entry, Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return Optional.empty();
        }
        Optional<Component> line = ClientGuidanceData.forQuest(entry.questId(), entry.villagerUuid())
                .map(guidance -> GuidanceText.line(guidance.target(), player, minecraft.level));
        if (line.isPresent() || !entry.ready() || entry.suspended()) {
            return line;
        }
        // Ready, and the server had nowhere to point: the giver is in no loaded chunk.
        return Optional.of(GuidanceText.awaitingGiver(entry.giverName()));
    }


    /**
     * The first not-yet-satisfied objective of a quest, or the first one when they are all done.
     *
     * <p>The tracker showed objective zero whatever its state, so a three-part quest reported the part
     * that was finished for as long as it was held — the projects below have always shown the next
     * thing to do, and this is the same rule.
     */
    private static CardObjective firstIncomplete(List<CardObjective> objectives) {
        for (CardObjective objective : objectives) {
            if (!objective.satisfied()) {
                return objective;
            }
        }
        return objectives.get(0);
    }

    /** The first not-yet-complete objective of a project (or the first objective if all are done). */
    private static ProjectObjectiveLine firstIncomplete(ProjectLogEntry project) {
        for (ProjectObjectiveLine line : project.objectives()) {
            if (line.sharedCurrent() < line.required()) {
                return line;
            }
        }
        return project.objectives().isEmpty() ? null : project.objectives().get(0);
    }

    /** Formats remaining ticks (20/sec) as {@code m:ss}, e.g. {@code 1:05}. */
    private static String formatCountdown(long remainingTicks) {
        long seconds = remainingTicks / 20L;
        return String.format("%d:%02d", seconds / 60L, seconds % 60L);
    }

    /**
     * One tracker row.
     *
     * @param icon    a glyph drawn in the gutter, or null
     * @param heading whether this row is a section heading. Separate from {@code icon} because a row
     *                can now carry a glyph without being one — the followed quest is marked with a dot
     *                beside its title, and it is a quest, not a section
     * @param barMax   a denominator to draw a progress bar under the row, or 0 for no bar
     * @param gapAbove blank space reserved above the row, used to separate one quest from the next
     */
    private record Line(FormattedCharSequence text, int color, int indent, GuiTextures.Sprite icon,
                        boolean heading, int barCurrent, int barMax, int gapAbove) {

        static Line of(FormattedCharSequence text, int color, int indent, int gapAbove) {
            return new Line(text, color, indent, null, false, 0, 0, gapAbove);
        }

        static Line heading(FormattedCharSequence text, int color, GuiTextures.Sprite icon) {
            return new Line(text, color, 0, icon, true, 0, 0, 0);
        }

        /** A row with a glyph in the gutter that is not a section heading. */
        static Line icon(FormattedCharSequence text, int color, int indent, GuiTextures.Sprite icon, int gapAbove) {
            return new Line(text, color, indent, icon, false, 0, 0, gapAbove);
        }

        static Line withBar(FormattedCharSequence text, int color, int indent, int gapAbove, int current, int max) {
            return new Line(text, color, indent, null, false, current, max, gapAbove);
        }

        /** Any row with a glyph reserves the gutter, so its text lines up with every other glyphed row. */
        int leftGutter() {
            return icon != null ? ICON_GUTTER : 0;
        }

        int height() {
            if (heading) {
                return gapAbove + HEADING_HEIGHT;
            }
            // A bar row reserves the bar's own height as well as the text's, so the bar sits inside
            // its row instead of running into the line below it.
            return gapAbove + (barMax > 0 ? LINE_HEIGHT + Panel.barHeight() + 2 : LINE_HEIGHT);
        }
    }
}
