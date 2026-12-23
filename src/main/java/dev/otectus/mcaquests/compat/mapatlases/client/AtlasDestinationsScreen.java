package dev.otectus.mcaquests.compat.mapatlases.client;

import dev.otectus.mcaquests.client.ClientGuidanceData;
import dev.otectus.mcaquests.client.GuiTheme;
import dev.otectus.mcaquests.client.QuestWaypointSync;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.client.map.MapActionScreen;
import dev.otectus.mcaquests.client.map.MapContextScreen;
import dev.otectus.mcaquests.compat.WaypointSpec;
import dev.otectus.mcaquests.compat.mapatlases.AtlasMarkerStore;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.*;

/** Paged native widgets keep every destination reachable with Tab, narrator and a small window. */
final class AtlasDestinationsScreen extends Screen implements MapContextScreen {
    private final Screen parent;
    private final Set<String> filter;
    private int page;
    private long revision;
    @Nullable
    private CinematicGeometry.ModalLayout modalLayout;

    AtlasDestinationsScreen(Screen parent, Set<String> filter) {
        super(Component.translatable("mcaquests.atlas.destinations"));
        this.parent = parent;
        this.filter = Set.copyOf(filter);
    }

    @Override
    public Screen mapParent() {
        return parent;
    }

    @Override
    protected void init() {
        revision = ClientGuidanceData.revision();
        if (GuiTheme.isCinematic()) {
            modalLayout = CinematicGeometry.computeModal(width, height, GuiTheme.scaleFactor(),
                    GuiTheme.showKeyHints(), font.width(title), 4, 180);
        } else {
            modalLayout = null;
        }
        List<WaypointSpec> all = ClientGuidanceData.all().stream()
                .map(g -> QuestWaypointSync.specification(g, WaypointSpec.Ownership.AUTOMATIC))
                .filter(s -> filter.isEmpty() || filter.contains(s.key())).sorted(AtlasMarkerStore.ORDER).toList();
        int bodyH = modalLayout != null ? modalLayout.bodyArea().height() : Math.max(48, height - 108);
        int rows = Math.max(1, (bodyH - 28) / 23);
        int pages = Math.max(1, (all.size() + rows - 1) / rows);
        page = Math.min(page, pages - 1);

        int w = modalLayout != null
                ? Math.max(120, modalLayout.bodyArea().width() + modalLayout.scrollbarWidth() - 4)
                : Math.min(360, width - 24);
        int x = modalLayout != null ? modalLayout.window().centerX() - w / 2 : (width - w) / 2;
        int startY = modalLayout != null ? modalLayout.bodyArea().y() + 4 : 30;

        addAtlasBtn(x, startY, w, Component.translatable("mcaquests.atlas.focus_primary"), null,
                ClientGuidanceData.primary().isPresent(), true, CinematicTextures.Icon.COMPASS,
                () -> ClientGuidanceData.primary().ifPresent(g -> AtlasRuntime.get().navigate(
                        QuestWaypointSync.specification(g, WaypointSpec.Ownership.AUTOMATIC))));

        for (int i = page * rows; i < Math.min(all.size(), (page + 1) * rows); i++) {
            WaypointSpec spec = all.get(i);
            Component label = Component.literal((spec.presentation().primary() ? "* " : "") + spec.label());
            var availability = AtlasRuntime.get().availability(spec, false);
            Component tip = Component.literal(spec.presentation().questTitle()).append("\n")
                    .append(Component.translatable("mcaquests.atlas.reason." + availability.reason()));
            addAtlasBtn(x, startY + 26 + (i - page * rows) * 23, w, label, tip, true, false,
                    CinematicTextures.Icon.MAP_PIN, () -> minecraft.setScreen(new MapActionScreen(this, spec.key())));
        }

        int footY = modalLayout != null ? modalLayout.footerBar().y() + 1 : height - 46;
        int footLeft = modalLayout != null ? modalLayout.footerBar().x() : x;
        int footRight = modalLayout != null ? modalLayout.footerBar().right() : x + w;
        addAtlasBtn(footLeft, footY, 36, Component.literal("<"), null, page > 0, false, null, () -> {
            page--;
            rebuildWidgets();
        });
        addAtlasBtn(footRight - 36, footY, 36, Component.literal(">"), null, page + 1 < pages, false, null, () -> {
            page++;
            rebuildWidgets();
        });
        Component backLabel = Component.translatable("gui.back");
        int maxMidW = Math.max(60, (footRight - footLeft) - 36 * 2 - 8);
        int backW = Math.min(maxMidW, Math.max(104,
                modalLayout != null ? CinematicButton.requiredWidth(this.font, backLabel, 20, true)
                        : (this.font.width(backLabel) + 16)));
        addAtlasBtn((footLeft + footRight) / 2 - backW / 2, footY, backW, backLabel,
                null, true, false, CinematicTextures.Icon.CROSS, this::onClose);
    }

    private void addAtlasBtn(int x, int y, int w, Component label, @Nullable Component tooltip,
                             boolean active, boolean primary, @Nullable CinematicTextures.Icon icon, Runnable action) {
        if (modalLayout != null) {
            CinematicButton btn = CinematicButton.create(label, b -> action.run())
                    .variant(primary ? CinematicButton.Variant.PRIMARY_CYAN : CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(icon)
                    .active(active)
                    .tooltip(tooltip)
                    .bounds(x, y, w, 20)
                    .build();
            addRenderableWidget(btn);
            return;
        }
        Button btn = addRenderableWidget(Button.builder(label, b -> action.run()).bounds(x, y, w, 20).build());
        btn.active = active;
        if (tooltip != null) {
            btn.setTooltip(Tooltip.create(tooltip));
        }
    }

    @Override
    public void tick() {
        if (minecraft.level == null) {
            minecraft.setScreen(null);
            return;
        }
        if (revision != ClientGuidanceData.revision()) {
            Component focused = getFocused() instanceof Button b ? b.getMessage() : null;
            rebuildWidgets();
            if (focused != null) {
                children().stream().filter(c -> c instanceof Button b && b.getMessage().equals(focused))
                        .findFirst().ifPresent(this::setFocused);
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int x, int y, float partial) {
        if (modalLayout != null) {
            CinematicPrimitives.drawBackdrop(graphics, width, height, GuiTheme.backdropOpacity(), 1.0F);
            CinematicPrimitives.drawWindowFrame(graphics, font, modalLayout.window(), modalLayout.titlePlaque(),
                    title, CinematicTextures.Icon.MAP_PIN, 1.0F);
            CinematicPrimitives.drawParchmentSheet(graphics,
                    modalLayout.bodyArea().x() - 4, modalLayout.bodyArea().y() - 3,
                    modalLayout.bodyArea().width() + 8 + modalLayout.scrollbarWidth(),
                    modalLayout.bodyArea().height() + 6, 1.0F);
            if (GuiTheme.showKeyHints()) {
                CinematicPrimitives.drawKeyHintBar(graphics, font, modalLayout.hintBar(),
                        List.of(new CinematicPrimitives.KeyHint(
                                Component.translatable("mcaquests.gui.cinematic.hint.key.esc").getString(),
                                Component.translatable("mcaquests.gui.cinematic.hint.back"))), 1.0F);
            }
                return;
        }
        graphics.fill(0, 0, width, height, 0xE0101018);
        graphics.drawCenteredString(font, title, width / 2, 12, -1);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partial) {
        super.render(graphics, x, y, partial);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
