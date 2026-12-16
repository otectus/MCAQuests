package dev.otectus.mcaquests.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.project.scope.ScopeGeometry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.LayeredDraw;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A project's build area, shown to the player who asked for it (1.7.0).
 *
 * <p>The geometry is the server's own: the same box or radius it tests every placement and kill
 * against, so what is drawn is what counts. It is outlined in the world for
 * {@code client.showBuildAreaSeconds}, and while it is shown a HUD line says whether the block the
 * player is looking at is inside — in words and a glyph, never colour alone. No map mod is needed.
 * An outline MCA could not supply exactly is labelled approximate rather than drawn with confidence.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID, value = Dist.CLIENT)
public final class BuildAreaClient {

    private record Shown(Component title, ScopeGeometry geometry, long until, @Nullable String key) {
    }

    @Nullable
    private static Shown shown;
    /** The quest whose area was last asked for (1.8.1), so the answer can be told apart from a project's. */
    @Nullable
    private static String expected;

    /** The key a personal quest's area is shown under. */
    public static String questKey(java.util.UUID villager, net.minecraft.resources.ResourceLocation questId) {
        return villager + "/" + questId;
    }

    /** Remembers that the next area to arrive answers this quest's request (or clears for a project). */
    public static void expect(@Nullable String key) {
        expected = key;
    }

    /** Whether the area currently outlined is this quest's. */
    static boolean isShowing(String key) {
        Shown current = active();
        return current != null && key.equals(current.key());
    }

    private BuildAreaClient() {
    }

    /** Called with the server's answer to Show build area. */
    static void show(Component title, Component summary, ScopeGeometry geometry, List<Component> materials) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        minecraft.player.displayClientMessage(Component.empty().append(title).append(Component.literal(": "))
                .append(summary), false);
        if (!materials.isEmpty()) {
            MutableComponent counts = Component.empty();
            for (int i = 0; i < materials.size(); i++) {
                if (i > 0) {
                    counts.append(Component.literal(", "));
                }
                counts.append(materials.get(i));
            }
            minecraft.player.displayClientMessage(Component.translatable("mcaquests.project.buildarea.counts", counts), false);
        }
        int seconds = McaQuestsConfig.CLIENT.showBuildAreaSeconds.get();
        String key = expected;
        expected = null;
        shown = seconds <= 0 ? null : new Shown(title, geometry, minecraft.level.getGameTime() + seconds * 20L, key);
    }

    /** The area currently shown, if it has not expired and the player is still in its dimension. */
    @Nullable
    private static Shown active() {
        Minecraft minecraft = Minecraft.getInstance();
        if (shown == null || minecraft.level == null) {
            return null;
        }
        if (minecraft.level.getGameTime() > shown.until()) {
            shown = null;
            return null;
        }
        return minecraft.level.dimension().location().equals(shown.geometry().dimension()) ? shown : null;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Shown current = active();
        if (current == null) {
            return;
        }
        Camera camera = event.getCamera();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-camera.getPosition().x, -camera.getPosition().y, -camera.getPosition().z);
        ScopeGeometry geometry = current.geometry();
        if (geometry.effectiveBox().isPresent()) {
            BoundingBox box = geometry.effectiveBox().get();
            LevelRenderer.renderLineBox(pose, lines, new AABB(box.minX(), box.minY(), box.minZ(),
                    box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1), 0.25F, 0.85F, 0.35F, 1.0F);
        } else if (geometry.shape() == ScopeGeometry.Shape.ANCHOR_RADIUS) {
            // A sphere counts in three dimensions (1.9.0). Drawn as what counts at the player's own
            // height -- the sphere's slice there, which shrinks as the player climbs or digs away from
            // the centre -- plus the two upright great circles, so a roof or a cellar outside the
            // sphere is visibly outside rather than inside a flat ring that hid the third dimension.
            double cy = geometry.anchor().getY() + 0.5D;
            double feet = camera.getPosition().y - 1.5D;
            double dy = feet - cy;
            int radius = geometry.radius();
            if (Math.abs(dy) < radius) {
                ring(pose, lines, geometry.anchor(), Math.sqrt((double) radius * radius - dy * dy), (float) feet,
                        true, Plane.HORIZONTAL);
            }
            ring(pose, lines, geometry.anchor(), radius, (float) cy, true, Plane.VERTICAL_X);
            ring(pose, lines, geometry.anchor(), radius, (float) cy, true, Plane.VERTICAL_Z);
        } else {
            int radius = geometry.radius() + (geometry.shape() == ScopeGeometry.Shape.VILLAGE_APPROXIMATE
                    ? geometry.margin() : 0);
            // At the camera's feet for every horizontal area: it counts at any height (1.8.1), so the
            // ring follows the player up and down the hill rather than sitting at the centre's Y. Posts
            // above and below say the same thing in the picture: this is a column, not a disc.
            float y = (float) camera.getPosition().y - 1.5F;
            ring(pose, lines, geometry.anchor(), radius, y, geometry.exact(), Plane.HORIZONTAL);
            posts(pose, lines, geometry.anchor(), radius, y);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** Which plane a circle is drawn in. */
    private enum Plane {
        HORIZONTAL, VERTICAL_X, VERTICAL_Z
    }

    /** A circle around {@code centre}; dashed when it is only an approximation. */
    private static void ring(PoseStack pose, VertexConsumer lines, BlockPos centre, double radius, float y,
                             boolean exact, Plane plane) {
        int segments = Math.max(32, Math.min(256, (int) radius));
        double cx = centre.getX() + 0.5D;
        double cz = centre.getZ() + 0.5D;
        for (int i = 0; i < segments; i++) {
            if (!exact && (i & 1) == 1) {
                continue;
            }
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            float[] p0 = point(plane, cx, y, cz, radius, a0);
            float[] p1 = point(plane, cx, y, cz, radius, a1);
            float nx = p1[0] - p0[0];
            float ny = p1[1] - p0[1];
            float nz = p1[2] - p0[2];
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length > 0) {
                nx /= length;
                ny /= length;
                nz /= length;
            }
            lines.addVertex(pose.last(), p0[0], p0[1], p0[2]).setColor(0.25F, 0.85F, 0.35F, 1.0F)
                    .setNormal(pose.last(), nx, ny, nz);
            lines.addVertex(pose.last(), p1[0], p1[1], p1[2]).setColor(0.25F, 0.85F, 0.35F, 1.0F)
                    .setNormal(pose.last(), nx, ny, nz);
        }
    }

    private static float[] point(Plane plane, double cx, double cy, double cz, double radius, double angle) {
        double c = Math.cos(angle) * radius;
        double s = Math.sin(angle) * radius;
        return switch (plane) {
            case HORIZONTAL -> new float[]{(float) (cx + c), (float) cy, (float) (cz + s)};
            case VERTICAL_X -> new float[]{(float) (cx + c), (float) (cy + s), (float) cz};
            case VERTICAL_Z -> new float[]{(float) cx, (float) (cy + s), (float) (cz + c)};
        };
    }

    /** Eight short upright posts on a horizontal area's edge, from below the player's feet to above their head. */
    private static void posts(PoseStack pose, VertexConsumer lines, BlockPos centre, int radius, float y) {
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * 2 * i / 8;
            float x = (float) (centre.getX() + 0.5D + Math.cos(angle) * radius);
            float z = (float) (centre.getZ() + 0.5D + Math.sin(angle) * radius);
            lines.addVertex(pose.last(), x, y - 4.0F, z).setColor(0.25F, 0.85F, 0.35F, 0.6F)
                    .setNormal(pose.last(), 0, 1, 0);
            lines.addVertex(pose.last(), x, y + 6.0F, z).setColor(0.25F, 0.85F, 0.35F, 0.6F)
                    .setNormal(pose.last(), 0, 1, 0);
        }
    }

    /** One HUD line while an area is shown: which project, and whether the looked-at block is inside. */
    public static final class Overlay implements LayeredDraw.Layer {
        @Override
        public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
            int width = graphics.guiWidth();
            int height = graphics.guiHeight();
            Shown current = active();
            Minecraft minecraft = Minecraft.getInstance();
            if (current == null || minecraft.options.hideGui || minecraft.level == null) {
                return;
            }
            Component line;
            HitResult hit = minecraft.hitResult;
            if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
                // Where a held block would land: in the clicked block when it can be replaced (tall
                // grass, snow), against the face otherwise. The server judges the real placement.
                BlockPos clicked = block.getBlockPos();
                BlockPos pos = minecraft.level.getBlockState(clicked).canBeReplaced()
                        ? clicked : clicked.relative(block.getDirection());
                ScopeGeometry geometry = current.geometry();
                boolean inside = geometry.contains(minecraft.level.dimension().location(), pos);
                // A glyph as well as the words, so inside and outside never differ by colour alone.
                line = inside
                        ? Component.literal("\u2714 ").append(Component.translatable(geometry.exact()
                                ? "mcaquests.project.buildarea.inside"
                                : "mcaquests.project.buildarea.inside_approximate", current.title()))
                        : Component.literal("\u2716 ").append(Component.translatable(
                                "mcaquests.project.buildarea.outside", current.title(),
                                Math.max(1, geometry.blocksOutside(pos))));
            } else {
                line = Component.translatable("mcaquests.project.buildarea.look", current.title());
            }
            int textW = minecraft.font.width(line);
            int x = Math.max(6, (width - textW) / 2);
            int y = height - 72;
            if (GuiTheme.useCinematicHud()) {
                int pad = 5;
                dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice.blitNineSlice(
                        graphics, dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures.HUD_PLATE,
                        x - pad, y - 4, textW + pad * 2, 16, 1.0F);
                graphics.drawString(minecraft.font, line, x, y,
                        dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette.TEXT_PRIMARY, true);
            } else {
                graphics.fill(x - 3, y - 2, x + textW + 3, y + 10, 0x90000000);
                graphics.drawString(minecraft.font, line, x, y, 0xFFFFFF, false);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        shown = null;
        expected = null;
    }

    static void clear() {
        shown = null;
        expected = null;
    }
}
