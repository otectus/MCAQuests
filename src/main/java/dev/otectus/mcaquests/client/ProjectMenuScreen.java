package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicGeometry;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.ProjectCard;
import dev.otectus.mcaquests.network.ProjectContributeC2SPacket;
import dev.otectus.mcaquests.network.ProjectMenuStatus;
import dev.otectus.mcaquests.network.ProjectObjectiveLine;
import dev.otectus.mcaquests.network.ProjectScopeRequestC2SPacket;
import dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Community-project screen (spec 0.4.0). Reached from the villager menu's "View Project" button. Shows
 * the richer project-only display — scope, sponsor/village, phase, shared progress bars, per-player
 * contributions, and rewards — with a Contribute button per active project. Individual quest cards stay
 * simple on {@link QuestMenuScreen}.
 */
public class ProjectMenuScreen extends McaQuestsScreen {

    private static final String BULLET = ObjectiveGlyphs.GUTTER;
    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 6;
    private static final int BUTTON_STRIP = 24;

    private final UUID villagerUuid;
    private List<ProjectCard> cards;
    private final java.util.Set<ResourceLocation> expanded = new java.util.HashSet<>();
    private final List<Integer> cardTops = new ArrayList<>();

    @Nullable
    private final Screen parent;

    public ProjectMenuScreen(UUID villagerUuid, List<ProjectCard> cards, @Nullable Screen parent) {
        super(Component.translatable("mcaquests.screen.projects.title"));
        this.villagerUuid = villagerUuid;
        this.cards = cards;
        this.parent = parent;
    }

    public UUID villagerUuid() {
        return villagerUuid;
    }

    @Override
    protected boolean usesDefaultParchmentWell() {
        return !GuiTheme.isCinematic();
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.PROJECT;
    }

    void refresh(List<ProjectCard> updated) {
        this.cards = updated;
        rebuildWidgets();
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2);
    }

    private int titleWidth() {
        return Math.max(1, wrapWidth() - 18);
    }

    @Override
    protected void init() {
        super.init();
        cardTops.clear();
        boolean cinematic = GuiTheme.isCinematic();

        int y = 0;
        for (ProjectCard card : cards) {
            cardTops.add(y);
            int height = cardHeight(card);
            List<ButtonEntry> strip = buildCardStrip(card);
            if (!strip.isEmpty()) {
                int btnH = cinematic ? 22 : 20;
                CinematicGeometry.FlowLayout flow = layoutCardStrip(
                        strip, contentLeft() + CARD_PAD, 0, wrapWidth(), cinematic, btnH);
                int stripTop = y + height - CARD_PAD - flow.totalHeight();
                for (int i = 0; i < strip.size(); i++) {
                    ButtonEntry entry = strip.get(i);
                    CinematicGeometry.Rect r = flow.items()[i];
                    int contentY = stripTop + r.y();
                    AbstractWidget built = cinematic
                            ? CinematicButton.create(entry.label(), b -> entry.action().run())
                                    .variant(entry.variant())
                                    .icon(entry.icon())
                                    .tooltip(entry.tooltip())
                                    .bounds(r.x(), view.screenY(contentY), r.width(), r.height())
                                    .build()
                            : McaButton.create(entry.label(), b -> entry.action().run())
                                    .tooltip(entry.tooltip())
                                    .bounds(r.x(), view.screenY(contentY), r.width(), r.height())
                                    .build();
                    addScrolledWidget(built, contentY, r.height());
                }
            }
            y += height + CARD_GAP;
        }
        view.setContentHeight(Math.max(0, y - CARD_GAP));

        if (cinematic) {
            Component backLabel = Component.translatable("mcaquests.button.back");
            int backW = Math.max(104, CinematicButton.requiredWidth(this.font, backLabel, 22, true));
            addRenderableWidget(CinematicButton.create(backLabel, b -> onClose())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - backW / 2, footerButtonY(), backW, 22)
                    .build());
        } else {
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"), b -> onClose())
                    .bounds(centerX() - 50, footerButtonY(), 100, 20)
                    .build());
        }
    }

    private List<ButtonEntry> buildCardStrip(ProjectCard card) {
        List<ButtonEntry> strip = new ArrayList<>();
        if (card.status() != ProjectMenuStatus.COMPLETE) {
            strip.add(new ButtonEntry(
                    Component.translatable("mcaquests.button.project.contribute"),
                    Component.translatable("mcaquests.tooltip.project.contribute"),
                    CinematicButton.Variant.PRIMARY_CYAN,
                    CinematicTextures.Icon.CHECK,
                    () -> contribute(card.projectId())));
        }
        if (hasHelp(card)) {
            boolean open = expanded.contains(card.projectId());
            strip.add(new ButtonEntry(
                    Component.translatable(open
                            ? "mcaquests.button.project.hide_details" : "mcaquests.button.project.details"),
                    Component.translatable("mcaquests.tooltip.project.details"),
                    CinematicButton.Variant.SECONDARY_BRONZE,
                    CinematicTextures.Icon.ASK,
                    () -> toggleDetails(card.projectId())));
        }
        if (card.buildArea() && !card.instanceKey().isEmpty()) {
            strip.add(new ButtonEntry(
                    Component.translatable("mcaquests.button.project.build_area"),
                    Component.translatable("mcaquests.tooltip.project.build_area"),
                    CinematicButton.Variant.SECONDARY_BRONZE,
                    CinematicTextures.Icon.MAP_PIN,
                    () -> {
                        BuildAreaClient.expect(null);
                        PacketDistributor.sendToServer(
                                new ProjectScopeRequestC2SPacket(card.instanceKey()));
                    }));
        }
        return strip;
    }

    private CinematicGeometry.FlowLayout layoutCardStrip(
            List<ButtonEntry> strip, int originX, int originY, int maxWidth, boolean cinematic, int btnH) {
        int[] widths = new int[strip.size()];
        for (int i = 0; i < strip.size(); i++) {
            Component label = strip.get(i).label();
            int need = cinematic
                    ? CinematicButton.requiredWidth(this.font, label, btnH, true)
                    : ((this.font != null ? this.font.width(label) : 80) + 16);
            widths[i] = Math.min(maxWidth, Math.max(64, need));
        }
        return CinematicGeometry.layoutCenteredFlowRows(originX, originY, maxWidth, btnH, 5, 4, widths);
    }

    private record ButtonEntry(Component label, Component tooltip, CinematicButton.Variant variant,
                               CinematicTextures.Icon icon, Runnable action) {
    }

    @Override
    public void onClose() {
        ConversationsUiBridge.unregisterChildScreen(this);
        if (this.minecraft != null && parent != null) {
            if (parent instanceof QuestMenuScreen menu && menu.returnParent() != null) {
                ConversationsUiBridge.registerChildScreen(menu, menu.villagerUuid());
            }
            this.minecraft.setScreen(parent);
            if (McaScreenButtons.isMcaInteractScreen(parent)
                    || ConversationsUiBridge.isConversationsScreen(parent)) {
                ConversationsUiBridge.reclaimDialogueScreen(parent, villagerUuid);
            }
            return;
        }
        super.onClose();
    }

    private void toggleDetails(ResourceLocation projectId) {
        if (!expanded.remove(projectId)) {
            expanded.add(projectId);
        }
        rebuildWidgets();
    }

    private static boolean hasHelp(ProjectCard card) {
        return card.objectives().stream().anyMatch(line -> !line.details().isEmpty());
    }

    private boolean showsHelp(ProjectCard card) {
        return expanded.contains(card.projectId()) && hasHelp(card);
    }

    private List<FormattedCharSequence> helpLines(ProjectObjectiveLine line) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component detail : line.details()) {
            out.addAll(this.font.split(detail, Math.max(1, wrapWidth() - 12)));
        }
        return out;
    }

    private void contribute(ResourceLocation projectId) {
        PacketDistributor.sendToServer(new ProjectContributeC2SPacket(villagerUuid, projectId));
    }

    private int cardHeight(ProjectCard card) {
        boolean cinematic = GuiTheme.isCinematic();
        int height = CARD_PAD * 2;
        height += CardText.height(this.font, card.title(), titleWidth()) + 2;
        if (cinematic) {
            height += 6;
        }
        height += 10; // scope + sponsor
        height += 10; // phase
        height += this.font.split(card.dialogue(), wrapWidth()).size() * 10;
        if (cinematic) {
            height += 16; // Objectives ribbon
        }
        boolean help = showsHelp(card);
        for (ProjectObjectiveLine line : card.objectives()) {
            height += CardText.heightBulleted(this.font, BULLET, objectiveLabel(line), wrapWidth());
            height += Panel.barHeight() + 2;
            if (line.yourContribution() > 0) {
                height += 9;
            }
            if (help) {
                height += helpLines(line).size() * 9 + 2;
            }
        }
        if (cinematic) {
            height += 16; // Rewards ribbon
        }
        height += CardText.height(this.font, joinRewards(card.rewards()), wrapWidth()) + 2;
        List<ButtonEntry> strip = buildCardStrip(card);
        if (!strip.isEmpty()) {
            int btnH = cinematic ? 22 : 20;
            height += layoutCardStrip(strip, 0, 0, wrapWidth(), cinematic, btnH).totalHeight() + 4;
        }
        return height;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);

        if (cards.isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.status.no_quests"));
            return;
        }

        beginContentClip(graphics);
        for (int i = 0; i < cards.size(); i++) {
            renderCard(graphics, cards.get(i), view.screenY(cardTops.get(i)), mouseX, mouseY);
        }
        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!cards.isEmpty()) {
            applyScrolledVisibility();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderCard(GuiGraphics graphics, ProjectCard card, int top, int mouseX, int mouseY) {
        boolean cinematic = GuiTheme.isCinematic();
        boolean done = card.status() == ProjectMenuStatus.COMPLETE;
        int width = contentWidth();
        int height = cardHeight(card);
        boolean hovered = hoveringInWell(contentLeft(), top, width, height, mouseX, mouseY);
        float alpha = cinematicAlpha();

        if (cinematic) {
            CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, width, height,
                    false, done, alpha);
        } else {
            Panel.card(graphics, contentLeft(), top, width, height,
                    done ? Panel.CardStyle.READY
                            : hovered ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING);
        }

        int left = contentLeft() + CARD_PAD;
        int y = top + CARD_PAD;
        if (cinematic) {
            CinematicNineSlice.blitIcon(graphics,
                    done ? CinematicTextures.Icon.READY_STAR : CinematicTextures.Icon.PROJECT,
                    left, y - 2, 14, alpha);
        } else {
            Panel.icon(graphics, done ? GuiTextures.ICON_OBJ_DONE : GuiTextures.ICON_PROJECT, left - 1, y - 4);
        }
        y = CardText.draw(graphics, this.font, card.title(), left + 16, y, titleWidth(),
                done ? uiReadyColor() : uiTitleColor()) + 2;
        if (cinematic) {
            CinematicPrimitives.drawQuestDivider(graphics, left, y + 1, wrapWidth(), alpha);
            y += 6;
        }
        graphics.drawString(this.font, Component.empty().append(card.scopeLabel())
                .append(Component.literal("  ")).append(card.sponsorLabel()), left, y, uiSubtitleColor(), false);
        y += 10;
        graphics.drawString(this.font, card.phaseLabel(), left, y, uiSubtitleColor(), false);
        y += 10;
        for (FormattedCharSequence line : this.font.split(card.dialogue(), wrapWidth())) {
            graphics.drawString(this.font, line, left, y, uiDialogueColor(), false);
            y += 10;
        }
        if (cinematic) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, wrapWidth(),
                    CinematicTextures.Icon.OBJECTIVES,
                    Component.translatable("mcaquests.status.objectives"), alpha);
            y += 16;
        }
        for (ProjectObjectiveLine line : card.objectives()) {
            if (cinematic) {
                CinematicNineSlice.blitIcon(graphics,
                        line.sharedCurrent() >= line.required()
                                ? CinematicTextures.Icon.BOX_CHECKED : CinematicTextures.Icon.BOX_EMPTY,
                        left, y, 8, alpha);
            } else {
                Panel.iconScaled(graphics,
                        line.sharedCurrent() >= line.required()
                                ? GuiTextures.ICON_OBJ_DONE : GuiTextures.ICON_OBJ_PENDING,
                        left + ObjectiveGlyphs.GLYPH_X, y + ObjectiveGlyphs.GLYPH_Y,
                        ObjectiveGlyphs.GLYPH_SCALE);
            }
            y = CardText.drawBulleted(graphics, this.font, BULLET, objectiveLabel(line), left, y,
                    wrapWidth(), cinematic ? CinematicPalette.PARCHMENT_INK : Palette.OBJECTIVE);
            if (cinematic) {
                CinematicPrimitives.drawContributionBar(graphics, left + 4, y, wrapWidth() - 8,
                        line.sharedCurrent(), line.yourContribution(), line.required(), alpha);
            } else {
                Panel.contributionBar(graphics, left + 4, y, wrapWidth() - 8,
                        line.sharedCurrent(), line.yourContribution(), line.required());
            }
            y += Panel.barHeight() + 2;
            if (line.yourContribution() > 0) {
                graphics.drawString(this.font,
                        Component.translatable("mcaquests.label.project.you", line.yourContribution()),
                        left + 8, y, cinematic ? CinematicPalette.PARCHMENT_INFO : Palette.CONTRIBUTION, false);
                y += 9;
            }
            if (showsHelp(card)) {
                for (FormattedCharSequence help : helpLines(line)) {
                    graphics.drawString(this.font, help, left + 12, y, uiSubtitleColor(), false);
                    y += 9;
                }
                y += 2;
            }
        }
        if (cinematic) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, wrapWidth(),
                    CinematicTextures.Icon.REWARDS_GIFT,
                    Component.translatable("mcaquests.status.rewards"), alpha);
            y += 16;
        }
        CardText.draw(graphics, this.font, joinRewards(card.rewards()), left, y, wrapWidth(), uiRewardColor());
    }

    private static Component objectiveLabel(ProjectObjectiveLine line) {
        MutableComponent label = Component.empty().append(line.label()).append(Component.literal("  "))
                .append(Component.translatable("mcaquests.label.project.shared",
                        line.sharedCurrent(), line.required()));
        if (line.status() == ProjectObjectiveStatus.BLOCKED || line.status() == ProjectObjectiveStatus.UNAVAILABLE
                || line.status() == ProjectObjectiveStatus.UNOBSERVED) {
            label.append(Component.literal("  " + line.status().glyph() + " ")).append(line.status().label());
        }
        return label;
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
}
