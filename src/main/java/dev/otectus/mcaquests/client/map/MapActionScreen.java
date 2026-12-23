package dev.otectus.mcaquests.client.map;

import dev.otectus.mcaquests.client.*;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.compat.*;
import dev.otectus.mcaquests.quest.guidance.ActiveGuidance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.*;

/** Focusable contextual choices. Every pin click names its destination and rechecks current guidance. */
public final class MapActionScreen extends Screen implements MapContextScreen {
    private final Screen parent;
    private final String key;
    private long revision;
    private boolean committed;
    @Nullable
    private CinematicGeometry.ModalLayout modalLayout;

    public MapActionScreen(Screen parent, String key) {
        super(Component.translatable("mcaquests.atlas.actions"));
        this.parent = parent;
        this.key = key;
    }

    @Override
    public Screen mapParent() {
        return parent;
    }

    public static Optional<ActiveGuidance> current(String key) {
        return QuestWaypointSync.byKey(key);
    }

    public static Component backendName(MapWaypointBackend backend) {
        return Component.translatable("mcaquests.atlas.backend." + backend.id());
    }

    public static void open(Screen parent, ActiveGuidance guidance) {
        Minecraft mc = Minecraft.getInstance();
        WaypointSpec spec = QuestWaypointSync.specification(guidance, WaypointSpec.Ownership.PIN);
        var eligible = MapPinRouting.eligible(ClientMapWaypointRegistry.backends(), spec,
                mc.level == null ? null : mc.level.dimension());
        boolean navigation = ClientMapWaypointRegistry.backends().stream().anyMatch(MapWaypointBackend::supportsNavigation);
        if (eligible.size() == 1 && !navigation) {
            report(MapPinRouting.save(eligible, Set.of(eligible.get(0).id()), spec, mc.level.dimension()));
        } else {
            mc.setScreen(new MapActionScreen(parent, spec.key()));
        }
    }

    @Override
    protected void init() {
        revision = ClientGuidanceData.revision();
        var guidance = current(key);
        int actionCount = 0;
        int maxNeededW = 200;
        if (guidance.isPresent()) {
            WaypointSpec specPreview = QuestWaypointSync.specification(guidance.get(), WaypointSpec.Ownership.PIN);
            for (MapWaypointBackend backend : ClientMapWaypointRegistry.backends().stream()
                    .sorted(Comparator.comparing(MapWaypointBackend::id)).toList()) {
                if (backend.supportsNavigation()) {
                    actionCount++;
                    maxNeededW = Math.max(maxNeededW, CinematicButton.requiredWidth(
                            this.font, Component.translatable("mcaquests.atlas.show"), 20, true));
                }
                if (backend.capabilities().pins() != PinSupport.NONE || backend.id().equals("map_atlases")) {
                    actionCount++;
                    String lbl = backend.capabilities().pins() == PinSupport.SESSION ? "save_session" : "save";
                    maxNeededW = Math.max(maxNeededW, CinematicButton.requiredWidth(
                            this.font, Component.translatable("mcaquests.atlas." + lbl, backendName(backend)), 20, true));
                }
            }
            var eligiblePreview = MapPinRouting.eligible(ClientMapWaypointRegistry.backends(), specPreview,
                    minecraft.level == null ? null : minecraft.level.dimension());
            if (eligiblePreview.size() > 1) {
                actionCount++;
                maxNeededW = Math.max(maxNeededW, CinematicButton.requiredWidth(
                        this.font, Component.translatable("mcaquests.atlas.save_all"), 20, true));
            }
            maxNeededW = Math.max(maxNeededW, CinematicButton.requiredWidth(
                    this.font, Component.translatable("mcaquests.atlas.follow"), 20, true));
            maxNeededW = Math.max(maxNeededW, CinematicButton.requiredWidth(
                    this.font, Component.translatable("mcaquests.atlas.view_quest"), 20, true));
            actionCount += 2;
        }
        int preferredBodyH = Math.max(96, actionCount * 23 + 12);
        boolean cinematic = GuiTheme.isCinematic();
        if (cinematic) {
            modalLayout = CinematicGeometry.computeModal(this.width, this.height, GuiTheme.scaleFactor(),
                    GuiTheme.showKeyHints(), this.font.width(this.title), 22, preferredBodyH);
        } else {
            modalLayout = null;
        }
        int maxBodyW = modalLayout != null
                ? (modalLayout.bodyArea().width() + modalLayout.scrollbarWidth() - 4)
                : Math.max(120, width - 24);
        int w = Math.min(maxBodyW, Math.max(200, maxNeededW));
        int x = modalLayout != null ? modalLayout.window().centerX() - w / 2 : (width - w) / 2;
        int y = modalLayout != null ? modalLayout.bodyArea().y() + 6 : 48;
        int step = 23;
        int btnH = 20;
        if (modalLayout != null && actionCount > 0) {
            int availH = Math.max(48, modalLayout.bodyArea().height() - 10);
            step = Math.min(23, Math.max(15, availH / actionCount));
            btnH = Math.min(20, Math.max(13, step - 2));
        }

        if (guidance.isPresent()) {
            WaypointSpec spec = QuestWaypointSync.specification(guidance.get(), WaypointSpec.Ownership.PIN);
            for (MapWaypointBackend backend : ClientMapWaypointRegistry.backends().stream()
                    .sorted(Comparator.comparing(MapWaypointBackend::id)).toList()) {
                if (backend.supportsNavigation()) {
                    var availability = backend.navigationAvailability(spec);
                    addActionButton(x, y, w, btnH, Component.translatable("mcaquests.atlas.show"),
                            Component.translatable("mcaquests.atlas.reason." + availability.reason()),
                            availability.available(), true, CinematicTextures.Icon.COMPASS,
                            () -> current(key).ifPresent(g -> {
                                MapMutationResult result = backend.navigate(
                                        QuestWaypointSync.specification(g, WaypointSpec.Ownership.AUTOMATIC));
                                if (result != MapMutationResult.APPLIED) {
                                    message("mcaquests.atlas.navigation_failed");
                                }
                            }));
                    y += step;
                }
                if (backend.capabilities().pins() == PinSupport.NONE && !backend.id().equals("map_atlases")) {
                    continue;
                }
                var availability = backend.pinAvailability(spec, minecraft.level == null ? null : minecraft.level.dimension());
                String label = backend.capabilities().pins() == PinSupport.SESSION ? "save_session" : "save";
                addActionButton(x, y, w, btnH, Component.translatable("mcaquests.atlas." + label, backendName(backend)),
                        Component.translatable("mcaquests.atlas.reason." + availability.reason()),
                        !committed && availability.available(), false, CinematicTextures.Icon.MAP_PIN,
                        () -> save(Set.of(backend.id())));
                y += step;
            }
            var eligible = MapPinRouting.eligible(ClientMapWaypointRegistry.backends(), spec,
                    minecraft.level == null ? null : minecraft.level.dimension());
            if (eligible.size() > 1) {
                Set<String> selected = new LinkedHashSet<>();
                eligible.forEach(b -> selected.add(b.id()));
                addActionButton(x, y, w, btnH, Component.translatable("mcaquests.atlas.save_all"), null,
                        !committed, true, CinematicTextures.Icon.MAP_PIN, () -> save(selected));
                y += step;
            }
            addActionButton(x, y, w, btnH, Component.translatable("mcaquests.atlas.follow"), null,
                    true, true, CinematicTextures.Icon.COMPASS, () -> current(key).ifPresent(g -> {
                        QuestWaypointSync.follow(g);
                        onClose();
                    }));
            y += step;
            addActionButton(x, y, w, btnH, Component.translatable("mcaquests.atlas.view_quest"), null,
                    true, false, CinematicTextures.Icon.TAB_QUESTS, () -> {
                        QuestLogScreen log = new QuestLogScreen(this.parent, key);
                        log.selectMapQuest(key);
                        minecraft.setScreen(log);
                    });
            y += step;
        }
        Component backLabel = Component.translatable("gui.back");
        int backY = modalLayout != null ? modalLayout.footerBar().y() + 1 : y + 4;
        int backNeed = modalLayout != null
                ? Math.max(104, CinematicButton.requiredWidth(this.font, backLabel, 20, true))
                : Math.max(100, this.font.width(backLabel) + 16);
        int backW = modalLayout != null ? Math.min(modalLayout.footerBar().width(), backNeed) : Math.min(w, backNeed);
        int backX = modalLayout != null ? modalLayout.window().centerX() - backW / 2 : (width - backW) / 2;
        addActionButton(backX, backY, backW, 20, backLabel, null,
                true, false, CinematicTextures.Icon.CROSS, this::onClose);

        if (modalLayout == null && y + 28 > height) {
            int fitStep = Math.max(14, (height - 48) / children().size());
            int row = 0;
            for (var child : children()) {
                if (child instanceof Button button) {
                    button.setY(44 + row++ * fitStep);
                    button.setHeight(fitStep - 2);
                }
            }
        }
    }

    private void addActionButton(int x, int y, int w, int h, Component label, @Nullable Component tooltip,
                                 boolean active, boolean primary, CinematicTextures.Icon icon, Runnable action) {
        if (modalLayout != null) {
            CinematicButton btn = CinematicButton.create(label, b -> action.run())
                    .variant(primary ? CinematicButton.Variant.PRIMARY_CYAN
                            : CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(icon)
                    .active(active)
                    .tooltip(tooltip)
                    .bounds(x, y, w, h)
                    .build();
            addRenderableWidget(btn);
            return;
        }
        Button btn = addRenderableWidget(Button.builder(label, b -> action.run()).bounds(x, y, w, h).build());
        btn.active = active;
        if (tooltip != null) {
            btn.setTooltip(Tooltip.create(tooltip));
        }
    }

    private void save(Set<String> selected) {
        if (committed || minecraft.level == null) {
            return;
        }
        current(key).ifPresent(g -> {
            committed = true;
            report(MapPinRouting.save(ClientMapWaypointRegistry.backends(), selected,
                    QuestWaypointSync.specification(g, WaypointSpec.Ownership.PIN), minecraft.level.dimension()));
            onClose();
        });
    }

    public static void report(Map<String, MapMutationResult> results) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        results.forEach((id, result) -> {
            var backend = ClientMapWaypointRegistry.backends().stream().filter(b -> b.id().equals(id)).findFirst();
            boolean session = backend.map(b -> b.capabilities().pins() == PinSupport.SESSION).orElse(false);
            String outcome = result == MapMutationResult.APPLIED ? (session ? "saved_session" : "saved") : "save_failed";
            mc.player.displayClientMessage(Component.translatable("mcaquests.atlas." + outcome,
                    Component.translatable("mcaquests.atlas.backend." + id)), false);
        });
    }

    private static void message(String key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable(key), true);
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
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (modalLayout != null) {
            CinematicPrimitives.drawBackdrop(graphics, width, height, GuiTheme.backdropOpacity(), 1.0F);
            CinematicPrimitives.drawWindowFrame(graphics, font, modalLayout.window(), modalLayout.titlePlaque(),
                    title, CinematicTextures.Icon.MAP_PIN, 1.0F);
            CinematicPrimitives.drawParchmentSheet(graphics,
                    modalLayout.bodyArea().x() - 4, modalLayout.bodyArea().y() - 3,
                    modalLayout.bodyArea().width() + 8 + modalLayout.scrollbarWidth(),
                    modalLayout.bodyArea().height() + 6, 1.0F);
            current(key).ifPresent(g -> {
                String targetLabel = font.plainSubstrByWidth(g.target().label().getString(),
                        Math.max(40, modalLayout.window().width() - 28));
                int labelW = font.width(targetLabel);
                graphics.drawString(font, targetLabel, modalLayout.window().centerX() - labelW / 2,
                        modalLayout.titlePlaque().bottom() + 4, CinematicPalette.GOLD_BRIGHT, true);
            });
            if (GuiTheme.showKeyHints()) {
                CinematicPrimitives.drawKeyHintBar(graphics, font, modalLayout.hintBar(),
                        List.of(new CinematicPrimitives.KeyHint(
                                Component.translatable("mcaquests.gui.cinematic.hint.key.esc").getString(),
                                Component.translatable("mcaquests.gui.cinematic.hint.back"))), 1.0F);
            }
                return;
        }
        graphics.fill(0, 0, width, height, 0xE017120E);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);
        current(key).ifPresent(g -> graphics.drawCenteredString(font,
                font.plainSubstrByWidth(g.target().label().getString(), width - 24), width / 2, 29, 0xFFFFFFAA));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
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
