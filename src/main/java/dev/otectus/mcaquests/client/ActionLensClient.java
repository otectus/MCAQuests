package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.network.InspectTargetC2SPacket;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.quest.guidance.ActionLens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.LayeredDraw;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The Action Lens (1.9.0): while it is on, what the villager, creature or block under the crosshair
 * is to the player's tasks. "Talk to Mira: counts toward Library Restoration." "This position already
 * counted." "Outside the build area by 4 blocks."
 *
 * <p>The answer is the server's, produced by the same tests that grant credit. The client only notices
 * that the thing under the crosshair has changed and asks once; it never asks per frame, and nothing
 * is drawn from a guess. A reply that arrives after the player has looked away carries the wrong
 * sequence number and is dropped.
 *
 * <p>On by holding the key or by toggling it, per {@code actionLensMode}; the journal's detail page
 * can also switch it on, for a player who would rather not use a key at all. It draws text beside the
 * crosshair with a shape for each kind of answer, so neither colour nor an outline is needed to read
 * it, and it never moves the camera.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID, value = Dist.CLIENT)
public final class ActionLensClient {

    /** How often an unchanged target is asked about again, since what counts can change under it. */
    private static final int REFRESH_TICKS = 40;
    private static final int MAX_WIDTH = 190;

    private static boolean toggled;
    private static boolean wasDown;
    private static Object lastSubject;
    private static int sequence;
    private static int ticksSinceAsk;
    private static volatile ActionLens.Result result;
    private static volatile int resultSequence = -1;

    private ActionLensClient() {
    }

    /** Whether the lens is showing right now. */
    public static boolean active() {
        if (McaQuestsConfig.CLIENT.actionLensMode.get() == McaQuestsConfig.Client.LensMode.TOGGLE) {
            return toggled;
        }
        return toggled || QuestClientSetup.INSPECT.isDown();
    }

    /** Switches the lens on or off without the key: the journal's button, and the client command. */
    public static void setToggled(boolean on) {
        toggled = on;
        if (!on) {
            reset();
        }
    }

    public static boolean toggled() {
        return toggled;
    }

    /** The server's answer to the most recent question, when it is still about what is being looked at. */
    static void accept(int answeredSequence, ActionLens.Result answer) {
        if (answeredSequence == sequence) {
            result = answer;
            resultSequence = answeredSequence;
        }
    }

    private static void reset() {
        lastSubject = null;
        result = null;
        resultSequence = -1;
        ticksSinceAsk = 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        boolean down = QuestClientSetup.INSPECT.isDown();
        if (McaQuestsConfig.CLIENT.actionLensMode.get() == McaQuestsConfig.Client.LensMode.TOGGLE
                && down && !wasDown && minecraft.screen == null) {
            setToggled(!toggled);
        }
        wasDown = down;
        // A screen, death or spectating ends an inspection: there is no crosshair to ask about.
        if (!active() || minecraft.screen != null || !minecraft.player.isAlive() || minecraft.player.isSpectator()) {
            if (lastSubject != null || result != null) {
                reset();
            }
            return;
        }
        HitResult hit = minecraft.hitResult;
        Object subject = null;
        InspectTargetC2SPacket question = null;
        if (hit instanceof EntityHitResult entityHit) {
            subject = entityHit.getEntity().getId();
            question = InspectTargetC2SPacket.entity(sequence + 1, entityHit.getEntity().getId());
        } else if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = blockHit.getBlockPos();
            Direction face = blockHit.getDirection();
            // The held item is part of the question: the same block face means something else with
            // a lantern in hand than with a sword.
            subject = List.of(pos.asLong(), face, minecraft.player.getMainHandItem().getItem());
            question = InspectTargetC2SPacket.block(sequence + 1, pos, face);
        }
        ticksSinceAsk++;
        boolean changed = !Objects.equals(subject, lastSubject);
        if (subject == null) {
            if (changed) {
                reset();
            }
            return;
        }
        if (changed || ticksSinceAsk >= REFRESH_TICKS) {
            if (changed) {
                result = null;
            }
            lastSubject = subject;
            ticksSinceAsk = 0;
            sequence++;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(question);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        toggled = false;
        reset();
    }

    /** A shape per kind of answer, so the verdict reads without colour. */
    static String glyph(ActionLens.Verdict verdict) {
        return switch (verdict) {
            case COUNTS -> "✔";      // check mark
            case EXPECTED -> "◆";    // filled diamond
            case ALREADY -> "○";     // hollow circle
            case NOT_YET -> "▶";     // triangle: something to do first
            case NO -> "✖";          // cross
            case SUBJECT -> "◇";     // hollow diamond
            default -> "–";
        };
    }

    static int colour(ActionLens.Verdict verdict) {
        return switch (verdict) {
            case COUNTS, EXPECTED -> Palette.Hud.READY;
            case NO -> Palette.Hud.URGENT;
            case NOT_YET, ALREADY -> Palette.Hud.WARNING;
            default -> Palette.Hud.TEXT;
        };
    }

    /** Draws the answer just below and to the right of the crosshair. */
    public static final class Overlay implements LayeredDraw.Layer {
        @Override
        public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
            int screenWidth = graphics.guiWidth();
            int screenHeight = graphics.guiHeight();
            Minecraft minecraft = Minecraft.getInstance();
            if (!active() || minecraft.options.hideGui || minecraft.screen != null) {
                return;
            }
            ActionLens.Result answer = result;
            Font font = minecraft.font;
            int x = screenWidth / 2 + 10;
            int y = screenHeight / 2 + 10;
            if (answer == null || resultSequence != sequence) {
                if (lastSubject == null) {
                    drawPlate(graphics, font, x, y, screenWidth, screenHeight,
                            List.of(Component.translatable("mcaquests.lens.idle")),
                            GuiTheme.useCinematicHud()
                                    ? dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette.TEXT_MUTED
                                    : Palette.Hud.OBJECTIVE);
                }
                return;
            }
            if (answer.verdict() == ActionLens.Verdict.UNRELATED
                    && !McaQuestsConfig.CLIENT.actionLensShowUnrelated.get()) {
                return;
            }
            List<Component> lines = new ArrayList<>(1 + answer.lines().size());
            lines.add(Component.literal(glyph(answer.verdict()) + " ").append(answer.headline()));
            lines.addAll(answer.lines());
            drawPlate(graphics, font, x, y, screenWidth, screenHeight, lines, colour(answer.verdict()));
        }

        private static void drawPlate(GuiGraphics graphics, Font font, int x, int y,
                                      int screenWidth, int screenHeight, List<Component> lines, int headColour) {
            List<FormattedCharSequence> rows = new ArrayList<>();
            List<Integer> colours = new ArrayList<>();
            boolean cinematic = GuiTheme.useCinematicHud();
            int bodyCol = cinematic
                    ? dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette.TEXT_PRIMARY
                    : Palette.Hud.OBJECTIVE;
            for (int i = 0; i < lines.size(); i++) {
                for (FormattedCharSequence row : font.split(lines.get(i), MAX_WIDTH)) {
                    rows.add(row);
                    colours.add(i == 0 ? headColour : bodyCol);
                }
            }
            int width = 0;
            for (FormattedCharSequence row : rows) {
                width = Math.max(width, font.width(row));
            }
            int pad = cinematic ? 5 : 3;
            int plateW = width + pad * 2;
            int plateH = rows.size() * 10 + pad * 2;
            int clampedX = Math.max(4, Math.min(x - pad, Math.max(4, screenWidth - plateW - 4)));
            int clampedY = Math.max(4, Math.min(y - pad, Math.max(4, screenHeight - plateH - 4)));
            if (cinematic) {
                dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice.blitNineSlice(
                        graphics, dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures.HUD_PLATE,
                        clampedX, clampedY, plateW, plateH, 1.0F);
            } else {
                graphics.fill(clampedX, clampedY, clampedX + plateW, clampedY + plateH, 0xA0101010);
            }
            int textX = clampedX + pad;
            int textY = clampedY + pad;
            for (int i = 0; i < rows.size(); i++) {
                graphics.drawString(font, rows.get(i), textX, textY + i * 10, colours.get(i));
            }
        }
    }
}