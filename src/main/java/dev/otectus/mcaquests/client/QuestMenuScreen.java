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
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.QuestAbandonC2SPacket;
import dev.otectus.mcaquests.network.QuestCard;
import dev.otectus.mcaquests.network.QuestDecisionC2SPacket;
import dev.otectus.mcaquests.network.QuestDeliverC2SPacket;
import dev.otectus.mcaquests.network.QuestMenuDataS2CPacket;
import dev.otectus.mcaquests.network.QuestTurnInC2SPacket;
import dev.otectus.mcaquests.network.VillagerMenuContext;
import dev.otectus.mcaquests.quest.QuestMenuStatus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Villager quest interaction screen supporting the immersive CINEMATIC RPG layout (default) and the
 * legacy CLASSIC parchment/inventory layout fallback.
 */
public class QuestMenuScreen extends McaQuestsScreen {

    private static final String BULLET = ObjectiveGlyphs.GUTTER;
    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 5;
    private static final int BUTTON_STRIP = 24;
    private static final int GREETING_H = 11;
    private static final int SLOT_PITCH = 20;
    private static final int PORTRAIT_W = 34;
    private static final int PORTRAIT_H = 42;
    private static final int PORTRAIT_SCALE = 20;

    private static final int CINEMATIC_PORTRAIT_SIZE = 44;

    private QuestMenuDataS2CPacket data;
    @Nullable
    private final Screen returnParent;

    private final List<Integer> cardTops = new ArrayList<>();
    private List<Choice> chooser = List.of();
    private int chooserTop;

    private int selectedCardIndex;
    @Nullable
    private LivingEntity portrait;
    private boolean portraitResolved;

    public QuestMenuScreen(QuestMenuDataS2CPacket data) {
        this(data, null);
    }

    public QuestMenuScreen(QuestMenuDataS2CPacket data, @Nullable Screen returnParent) {
        super(Component.translatable("mcaquests.screen.quests.title"));
        this.data = data;
        this.returnParent = returnParent;
    }

    public UUID villagerUuid() {
        return data.villagerUuid();
    }

    @Nullable
    Screen returnParent() {
        return returnParent;
    }

    void refresh(QuestMenuDataS2CPacket updated) {
        this.data = updated;
        if (selectedCardIndex >= updated.cards().size()) {
            selectedCardIndex = Math.max(0, updated.cards().size() - 1);
        }
        rebuildWidgets();
    }

    @Override
    protected Component displayWindowTitle() {
        return Component.translatable("mcaquests.gui.cinematic.title");
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.SCROLL_CREST;
    }

    @Override
    protected List<CinematicPrimitives.KeyHint> keyHints() {
        List<CinematicPrimitives.KeyHint> hints = new ArrayList<>();
        hints.add(new CinematicPrimitives.KeyHint(
                Component.translatable("mcaquests.gui.cinematic.hint.key.esc").getString(),
                Component.translatable(canReturnToConversation()
                        ? "mcaquests.gui.cinematic.hint.conversation"
                        : "mcaquests.gui.cinematic.hint.back")));
        QuestCard active = selectedCinematicCard();
        if (active != null && (active.state() == QuestMenuStatus.OFFER || active.state() == QuestMenuStatus.READY)) {
            hints.add(new CinematicPrimitives.KeyHint(
                    Component.translatable("mcaquests.gui.cinematic.hint.key.enter").getString(),
                    Component.translatable(active.state() == QuestMenuStatus.OFFER
                            ? "mcaquests.gui.cinematic.hint.accept"
                            : "mcaquests.gui.cinematic.hint.complete")));
        }
        if (view.maxScroll() > 0) {
            hints.add(new CinematicPrimitives.KeyHint(
                    Component.translatable("mcaquests.gui.cinematic.hint.key.scroll").getString(),
                    Component.translatable("mcaquests.gui.cinematic.hint.scroll")));
        }
        return hints;
    }

    @Override
    protected int preferredModalBodyHeight() {
        if (!GuiTheme.isCinematic()) {
            return 0;
        }
        int bodyW = CinematicGeometry.estimateModalBodyWidth(this.width, this.height, GuiTheme.scaleFactor());
        int h = 16;
        if (!chooser.isEmpty()) {
            h += chooserHeightForWidth(Math.max(40, bodyW - 4)) + 8;
        }
        QuestCard active = selectedCinematicCard();
        if (active == null) {
            return 56;
        }
        if (data.cards().size() > 1) {
            h += offerTabsFlow(0, 0, Math.max(60, bodyW - 12)).totalHeight() + 6;
        }
        h += measureCinematicSheet(active, Math.max(120, bodyW - 16)) + 12;
        return h;
    }

    @Override
    protected int preferredFooterHeight(int footerWidth) {
        if (!GuiTheme.isCinematic()) {
            return CinematicGeometry.FOOTER_HEIGHT;
        }
        List<FooterSpec> actions = buildCinematicFooterSpecs(selectedCinematicCard());
        CinematicGeometry.FlowLayout flow = solveFooterFlow(0, 0, footerWidth, actions);
        return Math.max(CinematicGeometry.FOOTER_HEIGHT, flow.totalHeight() + 6);
    }

    @Override
    protected int extraHeaderHeight() {
        if (!GuiTheme.isCinematic()) {
            return PORTRAIT_H + 6 + (hasGreeting() ? GREETING_H : 0) + noticeHeight();
        }
        int headerH = cinematicHeaderBoxHeight();
        int speechH = cinematicSpeechHeight();
        int noticeH = hasNotice() ? noticeLines().size() * 10 + 6 : 0;
        return headerH + (speechH > 0 ? speechH + 7 : 4) + noticeH;
    }

    private int cinematicHeaderBoxHeight() {
        return hasContextPills() ? 66 : 54;
    }

    private boolean hasContextPills() {
        VillagerMenuContext ctx = data.context();
        return !ctx.relationship().getString().isEmpty()
                || !ctx.settlement().getString().isEmpty()
                || !ctx.standing().getString().isEmpty()
                || !ctx.badges().isEmpty();
    }

    private int cinematicSpeechHeight() {
        Component speech = cinematicSpeechText();
        if (speech.getString().isEmpty()) {
            return 0;
        }
        int ribbonW = Math.max(80, estimatedModalInnerWidth() - 12);
        return Math.max(18, this.font.split(speech, ribbonW).size() * 10 + 6);
    }

    private int estimatedModalInnerWidth() {
        CinematicGeometry.ModalLayout layout = cinematicLayout();
        if (layout != null) {
            return layout.window().width() - CinematicGeometry.FRAME_BORDER * 2;
        }
        return Math.max(180, Math.min(400, (int) (this.width * 0.68F)) - 20);
    }

    private Component cinematicSpeechText() {
        if (hasGreeting()) {
            return data.greeting();
        }
        QuestCard active = selectedCinematicCard();
        if (active != null && active.state() == QuestMenuStatus.NO_QUESTS && !active.dialogue().getString().isEmpty()) {
            return active.dialogue();
        }
        return Component.empty();
    }

    private int noticeHeight() {
        return hasNotice() ? noticeLines().size() * 10 + 2 : 0;
    }

    private boolean hasNotice() {
        return !data.notice().getString().isEmpty();
    }

    private List<FormattedCharSequence> noticeLines() {
        int avail = Math.max(40, contentWidth());
        return this.font.split(data.notice(), avail);
    }

    private boolean hasGreeting() {
        return !data.greeting().getString().isEmpty();
    }

    private int wrapWidth() {
        return Math.max(1, contentWidth() - CARD_PAD * 2);
    }

    private int titleWidth(QuestCard card) {
        return Math.max(1, wrapWidth() - (difficultyPips(card.difficulty()) != null ? 22 : 0) - 24);
    }

    @Nullable
    private QuestCard selectedCinematicCard() {
        if (data.cards().isEmpty()) {
            return null;
        }
        int idx = Math.max(0, Math.min(data.cards().size() - 1, selectedCardIndex));
        return data.cards().get(idx);
    }

    private boolean canReturnToConversation() {
        return returnParent != null
                && GuiTheme.returnToConversation()
                && ConversationsUiBridge.isVillagerLive(data.villagerUuid());
    }

    @Override
    protected void init() {
        chooser = buildChooser();
        super.init();
        cardTops.clear();

        if (GuiTheme.isCinematic()) {
            initCinematic();
            return;
        }
        initClassic();
    }

    private void initCinematic() {
        int y = 0;
        chooserTop = y;
        if (!chooser.isEmpty()) {
            addChooserButtonsCinematic(y);
            y += chooserHeight() + 6;
        }
        QuestCard active = selectedCinematicCard();
        if (active != null) {
            if (data.cards().size() > 1) {
                y += addOfferTabsCinematic(y) + 4;
            }
            int contentW = Math.max(40, contentWidth() - 16);
            y += layoutCinematicSheet(active, y, contentW, true);
        }
        view.setContentHeight(Math.max(0, y));
        buildCinematicFooter(active);
    }

    private CinematicGeometry.FlowLayout offerTabsFlow(int originX, int originY, int availW) {
        int count = data.cards().size();
        int[] widths = new int[count];
        for (int i = 0; i < count; i++) {
            Component label = Component.literal((i + 1) + ". ").append(data.cards().get(i).title());
            int need = this.font != null ? CinematicButton.requiredWidth(this.font, label, 18, true) : 96;
            widths[i] = Math.min(availW, Math.max(56, need));
        }
        return CinematicGeometry.layoutFlowRows(originX, originY, availW, 18, 4, 4, widths);
    }

    private int addOfferTabsCinematic(int contentY) {
        int availW = Math.max(60, contentWidth() - 8);
        CinematicGeometry.FlowLayout flow = offerTabsFlow(contentLeft() + 4, contentY, availW);
        for (int i = 0; i < data.cards().size(); i++) {
            final int idx = i;
            QuestCard card = data.cards().get(i);
            boolean selected = idx == selectedCardIndex;
            boolean ready = card.state() == QuestMenuStatus.READY;
            Component label = Component.literal((i + 1) + ". ").append(card.title());
            CinematicGeometry.Rect r = flow.items()[i];
            CinematicButton btn = CinematicButton.create(label, b -> {
                selectedCardIndex = idx;
                rebuildWidgets();
            }).variant(selected ? CinematicButton.Variant.PRIMARY_CYAN
                    : CinematicButton.Variant.COMPACT_CHIP)
                    .icon(ready ? CinematicTextures.Icon.READY_STAR : CinematicTextures.Icon.SCROLL_CREST)
                    .bounds(r.x(), view.screenY(r.y()), r.width(), r.height())
                    .tooltip(card.title())
                    .build();
            addScrolledWidget(btn, r.y(), r.height());
        }
        return flow.totalHeight();
    }

    private CinematicGeometry.FlowLayout chooserFlowCinematic(int originX, int originY, int maxTotal) {
        int[] widths = new int[chooser.size()];
        for (int i = 0; i < chooser.size(); i++) {
            Choice c = chooser.get(i);
            int need = this.font != null ? CinematicButton.requiredWidth(this.font, c.card().title(), 20, true) : 110;
            widths[i] = Math.min(maxTotal, Math.max(64, need));
        }
        return CinematicGeometry.layoutCenteredFlowRows(originX, originY, maxTotal, 20, 6, 4, widths);
    }

    private void addChooserButtonsCinematic(int top) {
        int firstRow = top + CARD_PAD + this.font.split(chooserTitle(), wrapWidth()).size() * 10;
        int maxTotal = Math.max(40, contentWidth() - 12);
        CinematicGeometry.FlowLayout flow = chooserFlowCinematic(contentLeft() + 6, firstRow, maxTotal);
        for (int i = 0; i < chooser.size(); i++) {
            Choice c = chooser.get(i);
            CinematicGeometry.Rect r = flow.items()[i];
            CinematicButton btn = CinematicButton.create(c.card().title(),
                            b -> sendDeliver(c.card(), c.objectiveIndex(), false))
                    .variant(CinematicButton.Variant.PRIMARY_CYAN)
                    .icon(c.objective().delivery().proof()
                            ? CinematicTextures.Icon.OBJ_SHOWN : CinematicTextures.Icon.OBJ_HELD)
                    .bounds(r.x(), view.screenY(r.y()), r.width(), r.height())
                    .tooltip(Component.translatable("mcaquests.tooltip.delivery_choose",
                            c.objective().deliverableNow(),
                            c.objective().icon().getHoverName(), c.card().title()))
                    .build();
            addScrolledWidget(btn, r.y(), r.height());
        }
    }

    private List<FooterSpec> buildCinematicFooterSpecs(@Nullable QuestCard card) {
        List<FooterSpec> actions = new ArrayList<>();
        if (card != null) {
            ResourceLocation questId = card.questId();
            switch (card.state()) {
                case OFFER -> {
                    actions.add(new FooterSpec(
                            Component.translatable("mcaquests.button.accept"),
                            Component.translatable("mcaquests.tooltip.accept"),
                            CinematicButton.Variant.PRIMARY_CYAN, CinematicTextures.Icon.CHECK, null,
                            () -> PacketDistributor.sendToServer(
                                    new QuestDecisionC2SPacket(data.villagerUuid(), questId, true))));
                    actions.add(new FooterSpec(
                            Component.translatable("mcaquests.gui.cinematic.decline"),
                            Component.translatable("mcaquests.tooltip.decline"),
                            CinematicButton.Variant.SECONDARY_BRONZE, CinematicTextures.Icon.CROSS, null,
                            () -> PacketDistributor.sendToServer(
                                    new QuestDecisionC2SPacket(data.villagerUuid(), questId, false))));
                }
                case READY -> {
                    if (card.instance().isPresent()) {
                        java.util.UUID instanceId = card.instance().get();
                        actions.add(new FooterSpec(
                                Component.translatable("mcaquests.button.complete"),
                                Component.translatable("mcaquests.tooltip.complete"),
                                CinematicButton.Variant.PRIMARY_CYAN, CinematicTextures.Icon.CHECK, null,
                                () -> PacketDistributor.sendToServer(
                                        new QuestTurnInC2SPacket(data.villagerUuid(), questId, instanceId))));
                    }
                    if (askable(card)) {
                        actions.add(new FooterSpec(
                                Component.translatable("mcaquests.button.ask"),
                                Component.translatable("mcaquests.tooltip.ask"),
                                CinematicButton.Variant.SECONDARY_BRONZE, CinematicTextures.Icon.ASK, null,
                                () -> openAskScreen(card)));
                    }
                    actions.add(abandonSpec(card));
                }
                case IN_PROGRESS -> {
                    List<Integer> deliveries = deliveryActions(card);
                    if (card.deliverCompletes() && !deliveries.isEmpty()) {
                        int objIdx = deliveries.get(0);
                        actions.add(new FooterSpec(
                                Component.translatable("mcaquests.button.deliver_complete"),
                                Component.translatable("mcaquests.tooltip.deliver_complete", data.villagerName()),
                                CinematicButton.Variant.PRIMARY_CYAN, CinematicTextures.Icon.CHECK, null,
                                () -> sendDeliver(card, objIdx, true)));
                    }
                    if (askable(card)) {
                        actions.add(new FooterSpec(
                                Component.translatable("mcaquests.button.ask"),
                                Component.translatable("mcaquests.tooltip.ask"),
                                CinematicButton.Variant.SECONDARY_BRONZE, CinematicTextures.Icon.ASK, null,
                                () -> openAskScreen(card)));
                    }
                    actions.add(abandonSpec(card));
                }
                default -> {
                }
            }
        }

        if (ClientProjectData.hasMenuFor(data.villagerUuid())) {
            actions.add(new FooterSpec(
                    Component.translatable("mcaquests.button.project.view"),
                    Component.translatable("mcaquests.tooltip.project.view"),
                    CinematicButton.Variant.SECONDARY_BRONZE, CinematicTextures.Icon.PROJECT, null,
                    () -> QuestClientHandlers.openProjectMenu(data.villagerUuid())));
        }

        Component backLabel = Component.translatable(canReturnToConversation()
                ? "mcaquests.gui.cinematic.back_to_talk" : "mcaquests.button.back");
        actions.add(new FooterSpec(backLabel, null,
                CinematicButton.Variant.SECONDARY_BRONZE, CinematicTextures.Icon.CROSS, null,
                this::onClose));
        return actions;
    }

    private CinematicGeometry.FlowLayout solveFooterFlow(int barX, int barY, int barW, List<FooterSpec> actions) {
        int btnH = 22;
        int[] widths = new int[actions.size()];
        for (int i = 0; i < actions.size(); i++) {
            FooterSpec spec = actions.get(i);
            boolean hasIcon = spec.icon() != null;
            int need = this.font != null
                    ? CinematicButton.requiredWidth(this.font, spec.label(), btnH, hasIcon) : 84;
            if (spec.armedConfirmLabel() != null && this.font != null) {
                need = Math.max(need, CinematicButton.requiredWidth(this.font, spec.armedConfirmLabel(), btnH, hasIcon));
            }
            widths[i] = Math.min(barW, Math.max(56, need));
        }
        return CinematicGeometry.layoutCenteredFlowRows(barX, barY, barW, btnH, 6, 4, widths);
    }

    private void buildCinematicFooter(@Nullable QuestCard card) {
        CinematicGeometry.ModalLayout layout = cinematicLayout();
        if (layout == null) {
            return;
        }
        List<FooterSpec> actions = buildCinematicFooterSpecs(card);
        CinematicGeometry.FlowLayout flow = solveFooterFlow(
                layout.footerBar().x(), layout.footerBar().y(), layout.footerBar().width(), actions);
        for (int i = 0; i < actions.size(); i++) {
            FooterSpec spec = actions.get(i);
            CinematicGeometry.Rect r = flow.items()[i];
            CinematicButton.Builder b = CinematicButton.create(spec.label(), btn -> spec.action().run())
                    .variant(spec.variant())
                    .icon(spec.icon())
                    .tooltip(spec.tooltip())
                    .bounds(r.x(), r.y(), r.width(), r.height());
            if (spec.armedConfirmLabel() != null) {
                b.requireConfirm(spec.armedConfirmLabel());
            }
            addRenderableWidget(b.build());
        }
    }

    private FooterSpec abandonSpec(QuestCard card) {
        ResourceLocation questId = card.questId();
        int deposited = depositedUnits(card);
        Component tooltip = deposited > 0
                ? Component.translatable("mcaquests.tooltip.abandon.deposited", deposited)
                : Component.translatable("mcaquests.tooltip.abandon");
        return new FooterSpec(
                Component.translatable("mcaquests.button.abandon"),
                tooltip,
                CinematicButton.Variant.SECONDARY_BRONZE,
                CinematicTextures.Icon.CROSS,
                Component.translatable("mcaquests.gui.cinematic.hint.confirm"),
                () -> PacketDistributor.sendToServer(new QuestAbandonC2SPacket(data.villagerUuid(), questId)));
    }

    private record FooterSpec(
            Component label,
            @Nullable Component tooltip,
            CinematicButton.Variant variant,
            @Nullable CinematicTextures.Icon icon,
            @Nullable Component armedConfirmLabel,
            Runnable action) {
    }

    private void openAskScreen(QuestCard card) {
        if (this.minecraft == null) {
            return;
        }
        String instanceKey = card.instance().map(UUID::toString)
                .or(() -> ClientQuestData.active().stream()
                        .filter(entry -> entry.questId().equals(card.questId())
                                && entry.villagerUuid().equals(data.villagerUuid()))
                        .map(dev.otectus.mcaquests.quest.QuestLogEntry::instanceKey)
                        .findFirst())
                .orElseGet(() -> card.questId() + "@" + data.villagerUuid());
        QuestAskScreen askScreen = new QuestAskScreen(this, data.villagerUuid(), instanceKey, card.title());
        if (returnParent != null) {
            ConversationsUiBridge.registerChildScreen(askScreen, data.villagerUuid());
        }
        this.minecraft.setScreen(askScreen);
        if (this.minecraft.screen != askScreen) {
            ConversationsUiBridge.unregisterChildScreen(askScreen);
        }
    }

    private void initClassic() {
        int y = 0;
        chooserTop = y;
        if (!chooser.isEmpty()) {
            addChooserButtons(y);
            y += chooserHeight() + CARD_GAP;
        }
        for (QuestCard card : data.cards()) {
            cardTops.add(y);
            int height = cardHeight(card);
            addCardButtons(card, y + height);
            y += height + CARD_GAP;
        }
        view.setContentHeight(Math.max(0, y - CARD_GAP));

        int centerX = centerX();
        boolean hasProject = ClientProjectData.hasMenuFor(data.villagerUuid());
        if (hasProject) {
            int footerW = Math.min(120, Math.max(40, (contentWidth() - 8) / 2));
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.project.view"),
                            b -> QuestClientHandlers.openProjectMenu(data.villagerUuid()))
                    .bounds(centerX - footerW - 4, footerButtonY(), footerW, 20)
                    .tooltip(Component.translatable("mcaquests.tooltip.project.view"))
                    .build());
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"),
                            b -> onClose())
                    .bounds(centerX + 4, footerButtonY(), footerW, 20)
                    .build());
        } else {
            int backW = Math.min(100, Math.max(40, contentWidth()));
            addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"),
                            b -> onClose())
                    .bounds(centerX - backW / 2, footerButtonY(), backW, 20)
                    .build());
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (GuiTheme.isCinematic()) {
            for (GuiEventListener child : this.children()) {
                if (child instanceof CinematicButton btn) {
                    btn.tickArmTimeout();
                }
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (GuiTheme.isCinematic()) {
            if (data.cards().size() > 1 && !hasFocusedTextInput()) {
                if (keyCode == GLFW.GLFW_KEY_LEFT) {
                    selectedCardIndex = (selectedCardIndex - 1 + data.cards().size()) % data.cards().size();
                    rebuildWidgets();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                    selectedCardIndex = (selectedCardIndex + 1) % data.cards().size();
                    rebuildWidgets();
                    return true;
                }
            }
            if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && getFocused() == null) {
                QuestCard active = selectedCinematicCard();
                if (active != null) {
                    if (active.state() == QuestMenuStatus.OFFER) {
                        PacketDistributor.sendToServer(
                                new QuestDecisionC2SPacket(data.villagerUuid(), active.questId(), true));
                        return true;
                    }
                    if (active.state() == QuestMenuStatus.READY && active.instance().isPresent()) {
                        PacketDistributor.sendToServer(
                                new QuestTurnInC2SPacket(data.villagerUuid(), active.questId(), active.instance().get()));
                        return true;
                    }
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        ConversationsUiBridge.unregisterChildScreen(this);
        if (this.minecraft != null && canReturnToConversation()) {
            Screen target = returnParent;
            this.minecraft.setScreen(target);
            ConversationsUiBridge.reclaimDialogueScreen(target, data.villagerUuid());
            return;
        }
        if (returnParent != null) {
            ConversationsUiBridge.closeParkedConversation(returnParent);
        }
        ConversationsUiBridge.clearReturnScreen();
        super.onClose();
    }

    private record Choice(int cardIndex, int objectiveIndex, QuestCard card, CardObjective objective) {
    }

    private List<Choice> buildChooser() {
        Map<net.minecraft.world.item.Item, List<Choice>> byItem = new LinkedHashMap<>();
        for (int c = 0; c < data.cards().size(); c++) {
            QuestCard card = data.cards().get(c);
            for (int i = 0; i < card.objectives().size(); i++) {
                CardObjective objective = card.objectives().get(i);
                if (!objective.delivery().actionable() || objective.icon().isEmpty()
                        || objective.deliverableNow() <= 0) {
                    continue;
                }
                byItem.computeIfAbsent(objective.icon().getItem(), key -> new ArrayList<>())
                        .add(new Choice(c, i, card, objective));
            }
        }
        for (List<Choice> competing : byItem.values()) {
            if (competing.size() > 1) {
                return competing;
            }
        }
        return List.of();
    }

    private int chooserHeight() {
        if (chooser.isEmpty()) {
            return 0;
        }
        if (GuiTheme.isCinematic()) {
            return chooserHeightForWidth(Math.max(40, contentWidth()));
        }
        return CARD_PAD * 2 + this.font.split(chooserTitle(), wrapWidth()).size() * 10
                + (chooser.size() + 1) / 2 * BUTTON_STRIP;
    }

    private int chooserHeightForWidth(int availContentW) {
        if (chooser.isEmpty()) {
            return 0;
        }
        int titleLines = this.font != null
                ? this.font.split(chooserTitle(), Math.max(40, availContentW - CARD_PAD * 2)).size() : 1;
        CinematicGeometry.FlowLayout flow = chooserFlowCinematic(0, 0, Math.max(40, availContentW - 12));
        return CARD_PAD * 2 + titleLines * 10 + flow.totalHeight() + 2;
    }

    private Component chooserTitle() {
        return Component.translatable("mcaquests.delivery.choose",
                chooser.get(0).objective().icon().getHoverName());
    }

    private void addChooserButtons(int top) {
        int firstRow = top + CARD_PAD + this.font.split(chooserTitle(), wrapWidth()).size() * 10;
        for (int i = 0; i < chooser.size(); i += 2) {
            List<McaButton.Builder> row = new ArrayList<>();
            row.add(choiceButton(chooser.get(i)));
            if (i + 1 < chooser.size()) {
                row.add(choiceButton(chooser.get(i + 1)));
            }
            addRow(firstRow + (i / 2) * BUTTON_STRIP, 110, row.toArray(new McaButton.Builder[0]));
        }
    }

    private McaButton.Builder choiceButton(Choice choice) {
        return McaButton.create(choice.card().title(), b -> sendDeliver(choice.card(),
                        choice.objectiveIndex(), false))
                .tooltip(Component.translatable("mcaquests.tooltip.delivery_choose",
                        choice.objective().deliverableNow(),
                        choice.objective().icon().getHoverName(), choice.card().title()));
    }

    private int measureCinematicSheet(QuestCard card, int width) {
        return layoutCinematicSheet(card, 0, width, false);
    }

    private int layoutCinematicSheet(QuestCard card, int startY, int width, boolean placeWidgets) {
        int y = startY + 6;
        int titleColW = cinematicTitleWidth(card, width);
        int titleH = CardText.height(this.font, card.title(), titleColW);
        y += Math.max(20, titleH) + 3;
        if (hasChainLabel(card)) {
            y += cinematicChainHeight(card, width);
        }
        y += 8; // gold divider
        if (!card.dialogue().getString().isEmpty()
                && (data.greeting().getString().isEmpty() || !card.dialogue().getString().equals(data.greeting().getString()))) {
            y += CardText.height(this.font, card.dialogue(), width) + 6;
        }
        if (!card.objectives().isEmpty()) {
            y += 18; // Objectives ribbon
            for (int i = 0; i < card.objectives().size(); i++) {
                CardObjective objective = card.objectives().get(i);
                int btnW = objective.delivery().hasAction() ? inlineDeliverButtonWidth(objective, width) : 0;
                int rowW = objective.delivery().hasAction()
                        ? Math.max(40, width - 30 - (btnW + 6))
                        : Math.max(40, width - 30);
                int textH = CardText.height(this.font, objectiveText(objective), rowW);
                int minRowH = objective.delivery().hasAction() ? 20 : 14;
                int rowH = Math.max(minRowH, textH) + 3;
                if (placeWidgets && objective.delivery().hasAction()) {
                    addInlineDeliverButton(card, i, startY, y, width, btnW);
                }
                y += rowH;
                if (showsBar(objective)) {
                    y += 10;
                }
                if (objective.delivery().isDelivery()) {
                    y += CardText.height(this.font, deliveryLine(objective), Math.max(40, width - 30)) + 2;
                }
                if (i + 1 < card.objectives().size()) {
                    y += 4;
                }
            }
            y += 4;
        }
        java.util.Optional<Component> hint = giftHint(card);
        if (hint.isPresent()) {
            y += CardText.height(this.font, hint.get(), width) + 4;
        }
        if (!card.rewards().isEmpty() || !card.rewardIcons().isEmpty()) {
            y += 18; // Rewards ribbon
            if (!card.rewardIcons().isEmpty()) {
                int perRow = Math.max(1, width / SLOT_PITCH);
                int rows = (card.rewardIcons().size() + perRow - 1) / perRow;
                y += rows * SLOT_PITCH + 2;
            }
            if (!card.rewards().isEmpty()) {
                y += rewardRows(null, card, 0, 0, width, true, 1.0F);
            }
        }
        return y - startY;
    }

    private Component inlineDeliverLabel(CardObjective objective) {
        return objective.delivery().proof()
                ? Component.translatable("mcaquests.button.show_items")
                : Component.translatable("mcaquests.button.deliver", objective.deliverableNow());
    }

    private int inlineDeliverButtonWidth(CardObjective objective, int sheetWidth) {
        int needed = CinematicButton.requiredWidth(this.font, inlineDeliverLabel(objective), 18, true);
        int maxW = Math.max(72, sheetWidth / 2);
        return Math.min(maxW, Math.max(72, needed));
    }

    private void addInlineDeliverButton(QuestCard card, int objectiveIndex, int sheetTop, int contentY, int width, int btnW) {
        CardObjective objective = card.objectives().get(objectiveIndex);
        boolean proof = objective.delivery().proof();
        int units = objective.deliverableNow();
        Component label = inlineDeliverLabel(objective);
        Component tooltip = (!objective.delivery().actionable() || units <= 0)
                ? (objective.hasReason() ? objective.reason() : Component.translatable("mcaquests.tooltip.deliver.nothing"))
                : (proof ? Component.translatable("mcaquests.tooltip.show_items", data.villagerName())
                : Component.translatable("mcaquests.tooltip.deliver", units,
                        objective.icon().isEmpty() ? objective.text() : objective.icon().getHoverName(),
                        data.villagerName()));
        int btnX = contentLeft() + 8 + Math.max(40, width - btnW);
        CinematicButton btn = CinematicButton.create(label, b -> sendDeliver(card, objectiveIndex, false))
                .variant(objective.delivery().actionable() && units > 0
                        ? CinematicButton.Variant.PRIMARY_CYAN : CinematicButton.Variant.SECONDARY_BRONZE)
                .icon(proof ? CinematicTextures.Icon.OBJ_SHOWN : CinematicTextures.Icon.OBJ_HELD)
                .active(objective.delivery().actionable() && units > 0)
                .tooltip(tooltip)
                .bounds(btnX, view.screenY(contentY - 1), btnW, 18)
                .build();
        addScrolledWidget(btn, contentY - 1, 18);
    }

    private int cardHeight(QuestCard card) {
        int height = CARD_PAD * 2;
        height += CardText.height(this.font, card.title(), titleWidth(card)) + 2;
        if (hasChainLabel(card)) {
            height += CardText.height(this.font, card.chainLabel(), Math.max(1, wrapWidth() - 18)) + 1;
        }
        height += dialogueLineCount(card) * 10;
        for (CardObjective objective : card.objectives()) {
            height += CardText.heightBulleted(this.font, BULLET, objectiveText(objective), wrapWidth());
            height += showsBar(objective) ? Panel.barHeight() + 2 : 0;
            height += objective.delivery().isDelivery()
                    ? CardText.height(this.font, deliveryLine(objective), Math.max(1, deliveryWidth() - 14)) : 0;
        }
        height += giftHint(card).map(hint -> CardText.height(this.font, hint, wrapWidth())).orElse(0);
        height += rewardRows(null, card, 0, 0, wrapWidth(), false, 1.0F) + 2;
        if (!card.rewardIcons().isEmpty()) {
            int columns = Math.max(1, wrapWidth() / SLOT_PITCH);
            height += ((card.rewardIcons().size() + columns - 1) / columns) * SLOT_PITCH;
        }
        height += buttonRowCount(card) * BUTTON_STRIP;
        return height;
    }

    private static int buttonRowCount(QuestCard card) {
        return switch (card.state()) {
            case OFFER -> 1;
            case READY -> askable(card) ? 2 : 1;
            case IN_PROGRESS -> (deliveryActions(card).size() + 1) / 2 + 1 + (askable(card) ? 1 : 0);
            case NO_QUESTS, BLOCKED -> 0;
        };
    }

    private static List<Integer> deliveryActions(QuestCard card) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < card.objectives().size(); i++) {
            if (card.objectives().get(i).delivery().hasAction()) {
                indices.add(i);
            }
        }
        return indices;
    }

    private java.util.Optional<Component> giftHint(QuestCard card) {
        for (CardObjective objective : card.objectives()) {
            if (objective.giftCapable() && objective.delivery().actionable()) {
                return java.util.Optional.of(Component.translatable("mcaquests.delivery.gift_hint",
                        objective.icon().isEmpty() ? objective.text() : objective.icon().getHoverName(),
                        data.villagerName()));
            }
        }
        return java.util.Optional.empty();
    }

    private void objectiveGlyph(GuiGraphics graphics, CardObjective objective, int left, int y) {
        int x = left + ObjectiveGlyphs.GLYPH_X;
        int top = y + ObjectiveGlyphs.GLYPH_Y;
        if (objective.state() == CardObjective.State.PENDING && !objective.icon().isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(x, top, 0.0F);
            graphics.pose().scale(ObjectiveGlyphs.GLYPH_SCALE, ObjectiveGlyphs.GLYPH_SCALE, 1.0F);
            graphics.renderItem(objective.icon(), 0, 0);
            graphics.pose().popPose();
            return;
        }
        CinematicTextures.Icon semantic = CinematicTextures.resolveObjectiveIcon(objective);
        if (objective.state() == CardObjective.State.PENDING || objective.delivery().answered()
                || semantic == CinematicTextures.Icon.OBJ_MISSING_ASSIGNMENT) {
            Panel.iconScaled(graphics, classicSemanticIcon(semantic), x, top, ObjectiveGlyphs.GLYPH_SCALE);
            return;
        }
        Panel.iconScaled(graphics, ObjectiveGlyphs.of(objective.state()), x, top,
                ObjectiveGlyphs.GLYPH_SCALE);
    }

    private static GuiTextures.Sprite classicSemanticIcon(CinematicTextures.Icon icon) {
        return switch (icon) {
            case OBJ_WORKPLACE -> GuiTextures.ICON_OBJ_WORKPLACE;
            case OBJ_SHIFT -> GuiTextures.ICON_OBJ_SHIFT;
            case OBJ_LEAD -> GuiTextures.ICON_OBJ_LEAD;
            case OBJ_FOLLOW -> GuiTextures.ICON_OBJ_FOLLOW;
            case OBJ_PROTECT, OBJ_DEFEND -> GuiTextures.ICON_OBJ_PROTECT;
            case OBJ_HELD -> GuiTextures.ICON_OBJ_HELD;
            case OBJ_DELIVERED -> GuiTextures.ICON_OBJ_DELIVERED;
            case OBJ_SHOWN -> GuiTextures.ICON_OBJ_SHOWN;
            case OBJ_MISSING_ASSIGNMENT -> GuiTextures.ICON_OBJ_MISSING_ASSIGNMENT;
            case OBJ_WAITING, PAUSED -> GuiTextures.ICON_OBJ_WAITING;
            case OBJ_LOST, WARNING -> GuiTextures.ICON_OBJ_LOST;
            case OBJ_BUILD -> GuiTextures.ICON_OBJ_BUILD;
            case OBJ_TRADE -> GuiTextures.ICON_OBJ_TRADE;
            case OBJ_HEAL -> GuiTextures.ICON_OBJ_HEAL;
            case OBJ_REST -> GuiTextures.ICON_OBJ_REST;
            default -> GuiTextures.ICON_OBJ_UNKNOWN;
        };
    }

    private static Component objectiveText(CardObjective objective) {
        if (objective.unavailable() || objective.required() <= 0 || objective.delivery().isDelivery()) {
            return objective.text();
        }
        return objective.text().copy()
                .append(Component.literal("  (" + objective.current() + "/" + objective.required() + ")"));
    }

    private int deliveryWidth() {
        return Math.max(1, wrapWidth() - 8);
    }

    private static Component deliveryLine(CardObjective objective) {
        return Component.translatable("mcaquests.delivery.line", objective.delivered(),
                objective.required(), objective.available());
    }

    private static boolean showsBar(CardObjective objective) {
        return !objective.unavailable() && objective.required() > 1;
    }

    private int dialogueLineCount(QuestCard card) {
        return this.font.split(card.dialogue(), wrapWidth()).size();
    }

    private static boolean hasChainLabel(QuestCard card) {
        return !card.chainLabel().getString().isEmpty();
    }

    private void addCardButtons(QuestCard card, int cardBottom) {
        ResourceLocation questId = card.questId();
        int rows = buttonRowCount(card);
        switch (card.state()) {
            case OFFER -> addRow(rowY(cardBottom, rows, 0),
                    button("mcaquests.button.accept", "mcaquests.tooltip.accept",
                            () -> PacketDistributor.sendToServer(new QuestDecisionC2SPacket(data.villagerUuid(), questId, true))),
                    button("mcaquests.button.decline", "mcaquests.tooltip.decline",
                            () -> PacketDistributor.sendToServer(new QuestDecisionC2SPacket(data.villagerUuid(), questId, false))));
            case READY -> {
                int first = 0;
                if (askable(card)) {
                    addRow(rowY(cardBottom, rows, 0), 150, askButton(card));
                    first = 1;
                }
                java.util.Optional<java.util.UUID> instanceOpt = card.instance();
                McaButton.Builder completeBtn = McaButton.create(Component.translatable("mcaquests.button.complete"),
                                b -> instanceOpt.ifPresent(id -> PacketDistributor.sendToServer(
                                        new QuestTurnInC2SPacket(data.villagerUuid(), questId, id))))
                        .tooltip(instanceOpt.isPresent()
                                ? Component.translatable("mcaquests.tooltip.complete")
                                : dev.otectus.mcaquests.quest.RecoveryReasons.translateBare(
                                        dev.otectus.mcaquests.quest.RecoveryReasons.CHANGED))
                        .active(instanceOpt.isPresent());
                addRow(rowY(cardBottom, rows, first),
                        completeBtn,
                        abandonButton(card));
            }
            case IN_PROGRESS -> {
                List<Integer> deliveries = deliveryActions(card);
                int offset = 0;
                if (askable(card)) {
                    addRow(rowY(cardBottom, rows, 0), 150, askButton(card));
                    offset = 1;
                }
                for (int i = 0; i < deliveries.size(); i += 2) {
                    List<McaButton.Builder> row = new ArrayList<>();
                    row.add(deliverButton(card, deliveries.get(i)));
                    if (i + 1 < deliveries.size()) {
                        row.add(deliverButton(card, deliveries.get(i + 1)));
                    }
                    addRow(rowY(cardBottom, rows, offset + i / 2), row.toArray(new McaButton.Builder[0]));
                }
                List<McaButton.Builder> last = new ArrayList<>();
                if (card.deliverCompletes() && !deliveries.isEmpty()) {
                    last.add(deliverAndCompleteButton(card, deliveries.get(0)));
                }
                last.add(abandonButton(card));
                addRow(rowY(cardBottom, rows, rows - 1),
                        card.deliverCompletes() && !deliveries.isEmpty() ? 110 : 90,
                        last.toArray(new McaButton.Builder[0]));
            }
            default -> {
            }
        }
    }

    private static int rowY(int cardBottom, int rows, int index) {
        return cardBottom - CARD_PAD - (rows - index) * BUTTON_STRIP + (BUTTON_STRIP - 20);
    }

    private McaButton.Builder deliverButton(QuestCard card, int objectiveIndex) {
        CardObjective objective = card.objectives().get(objectiveIndex);
        boolean proof = objective.delivery().proof();
        int units = objective.deliverableNow();
        Component label = proof
                ? Component.translatable("mcaquests.button.show_items")
                : Component.translatable("mcaquests.button.deliver", units);
        Component tooltip;
        if (!objective.delivery().actionable() || units <= 0) {
            tooltip = objective.hasReason() ? objective.reason()
                    : Component.translatable("mcaquests.tooltip.deliver.nothing");
        } else if (proof) {
            tooltip = Component.translatable("mcaquests.tooltip.show_items", data.villagerName());
        } else {
            tooltip = Component.translatable("mcaquests.tooltip.deliver", units,
                    objective.icon().isEmpty() ? objective.text() : objective.icon().getHoverName(),
                    data.villagerName());
        }
        McaButton.Builder builder = McaButton.create(label,
                        b -> sendDeliver(card, objectiveIndex, false))
                .tooltip(tooltip);
        return objective.delivery().actionable() && units > 0 ? builder : disabled(builder);
    }

    private McaButton.Builder deliverAndCompleteButton(QuestCard card, int objectiveIndex) {
        return McaButton.create(Component.translatable("mcaquests.button.deliver_complete"),
                        b -> sendDeliver(card, objectiveIndex, true))
                .tooltip(Component.translatable("mcaquests.tooltip.deliver_complete", data.villagerName()));
    }

    private void sendDeliver(QuestCard card, int objectiveIndex, boolean thenComplete) {
        CardObjective objective = card.objectives().get(objectiveIndex);
        PacketDistributor.sendToServer(QuestDeliverC2SPacket.all(data.villagerUuid(), card.instance(),
                card.questId(), objective.definitionIndex() >= 0 ? objective.definitionIndex() : objectiveIndex,
                objective.delivered(), thenComplete));
    }

    private static boolean askable(QuestCard card) {
        return card.state() == QuestMenuStatus.IN_PROGRESS || card.state() == QuestMenuStatus.READY;
    }

    private McaButton.Builder askButton(QuestCard card) {
        return McaButton.create(Component.translatable("mcaquests.button.ask"), b -> openAskScreen(card))
                .tooltip(Component.translatable("mcaquests.tooltip.ask"));
    }

    private McaButton.Builder abandonButton(QuestCard card) {
        ResourceLocation questId = card.questId();
        int deposited = depositedUnits(card);
        Component tooltip = deposited > 0
                ? Component.translatable("mcaquests.tooltip.abandon.deposited", deposited)
                : Component.translatable("mcaquests.tooltip.abandon");
        return McaButton.create(Component.translatable("mcaquests.button.abandon"),
                        b -> PacketDistributor.sendToServer(
                                new QuestAbandonC2SPacket(data.villagerUuid(), questId)))
                .tooltip(tooltip);
    }

    private static int depositedUnits(QuestCard card) {
        int total = 0;
        for (CardObjective objective : card.objectives()) {
            if (objective.delivery().isDelivery() && !objective.delivery().proof()) {
                total += objective.delivered();
            }
        }
        return total;
    }

    private McaButton.Builder button(String key, String tooltipKey, Runnable action) {
        return McaButton.create(Component.translatable(key), b -> action.run())
                .tooltip(Component.translatable(tooltipKey));
    }

    private static McaButton.Builder disabled(McaButton.Builder builder) {
        return builder.active(false);
    }

    private void addRow(int contentY, McaButton.Builder... builders) {
        addRow(contentY, 90, builders);
    }

    private void addRow(int contentY, int width, McaButton.Builder... builders) {
        if (builders.length == 0) {
            return;
        }
        int gap = 6;
        int maxTotal = Math.max(40, contentWidth());
        int each = Math.min(width, Math.max(20, (maxTotal - (builders.length - 1) * gap) / builders.length));
        int total = builders.length * each + (builders.length - 1) * gap;
        int x = centerX() - total / 2;
        for (McaButton.Builder builder : builders) {
            McaButton built = builder.bounds(x, view.screenY(contentY), each, 20).build();
            addScrolledWidget(built, contentY, 20);
            x += each + gap;
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);
        if (GuiTheme.isCinematic()) {
            renderCinematicHeader(graphics, mouseX, mouseY, partialTick);
            if (data.cards().isEmpty()) {
                renderEmptyState(graphics, Component.translatable("mcaquests.status.no_quests"));
            } else {
                beginContentClip(graphics);
                renderChooser(graphics);
                QuestCard active = selectedCinematicCard();
                if (active != null) {
                    int tabsH = data.cards().size() > 1
                            ? offerTabsFlow(0, 0, Math.max(60, contentWidth() - 8)).totalHeight() + 4 : 0;
                    int startY = (chooser.isEmpty() ? 0 : chooserHeight() + 6) + tabsH;
                    renderCinematicSheet(graphics, active, view.screenY(startY), mouseX, mouseY, partialTick);
                }
                endContentClip(graphics);
                renderScrollbar(graphics, mouseX, mouseY);
            }
            return;
        }

        renderVillagerHeader(graphics, mouseX, mouseY);
        if (data.cards().isEmpty()) {
            renderEmptyState(graphics, Component.translatable("mcaquests.status.no_quests"));
        } else {
            beginContentClip(graphics);
            renderChooser(graphics);
            for (int i = 0; i < data.cards().size(); i++) {
                QuestCard card = data.cards().get(i);
                renderCard(graphics, card, view.screenY(cardTops.get(i)),
                        card.state() == QuestMenuStatus.READY, mouseX, mouseY);
            }
            endContentClip(graphics);
            renderScrollbar(graphics, mouseX, mouseY);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!data.cards().isEmpty()) {
            applyScrolledVisibility();
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderCinematicHeader(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float alpha = cinematicAlpha(partialTick);
        int boxX = wellLeft();
        int boxY = headerBandBottom();
        int boxW = wellRight() - wellLeft();
        int boxH = cinematicHeaderBoxHeight();

        CinematicPrimitives.drawHeaderBox(graphics, boxX, boxY, boxW, boxH, alpha);
        int portraitX = boxX + 6;
        int portraitY = boxY + (boxH - CINEMATIC_PORTRAIT_SIZE) / 2;
        CinematicPrimitives.drawVillagerPortrait(graphics, portraitX, portraitY, CINEMATIC_PORTRAIT_SIZE,
                resolvePortrait(), mouseX, mouseY, alpha);

        boolean showCrest = boxW >= 260;
        if (showCrest) {
            CinematicPrimitives.drawCrest(graphics, data.context().crestKind(),
                    boxX + boxW - 58, boxY + (boxH - 34) / 2, alpha);
        }

        int textX = portraitX + CINEMATIC_PORTRAIT_SIZE + 9;
        int textMaxX = boxX + boxW - (showCrest ? 62 : 6);
        int textW = Math.max(40, textMaxX - textX);

        drawFirstLine(graphics, data.villagerName(), textX, boxY + 5, textW,
                CinematicPalette.withAlpha(CinematicPalette.SPEAKER_GOLD, alpha));

        CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.PROFESSION, textX, boxY + 16, 10, alpha);
        drawFirstLine(graphics, Component.translatable("mcaquests.label.profession", data.profession()),
                textX + 13, boxY + 17, Math.max(20, textW - 13),
                CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha));

        CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.HEART, textX, boxY + 27, 10, alpha);
        Component hearts = Component.translatable("mcaquests.label.hearts", data.hearts());
        drawFirstLine(graphics, hearts, textX + 13, boxY + 28, Math.max(20, textW - 13),
                CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha));
        if (inRect(textX, boxY + 26, Math.min(textW, 20 + this.font.width(hearts)), 12, mouseX, mouseY)) {
            tooltip(Component.translatable("mcaquests.tooltip.hearts"));
        }

        if (hasContextPills()) {
            renderContextPills(graphics, textX, boxY + 42, textW,
                    mouseX, mouseY, alpha);
        }

        int cursorY = boxY + boxH + 6;
        Component speech = cinematicSpeechText();
        if (!speech.getString().isEmpty()) {
            int speechW = boxW;
            int speechTextW = Math.max(40, speechW - 14);
            List<FormattedCharSequence> speechLines = this.font.split(
                    speech.copy().withStyle(ChatFormatting.ITALIC), speechTextW);
            int speechH = Math.max(18, speechLines.size() * 10 + 6);
            CinematicPrimitives.drawSpeechRibbon(graphics, boxX, cursorY, speechW, speechH,
                    portraitX + CINEMATIC_PORTRAIT_SIZE / 2 - 6, alpha);
            int sy = cursorY + 4;
            int ink = CinematicPalette.withAlpha(CinematicPalette.PARCHMENT_DIALOGUE, alpha);
            for (FormattedCharSequence line : speechLines) {
                graphics.drawString(this.font, line, boxX + 8, sy, ink, false);
                sy += 10;
            }
            cursorY += speechH + 3;
        }
        if (hasNotice()) {
            int col = CinematicPalette.withAlpha(CinematicPalette.GOLD_BRIGHT, alpha);
            for (FormattedCharSequence line : noticeLines()) {
                graphics.drawString(this.font, line, boxX + 4, cursorY, col, true);
                cursorY += 10;
            }
        }
    }

    private void renderContextPills(GuiGraphics graphics, int x, int y, int maxW,
                                    int mouseX, int mouseY, float alpha) {
        VillagerMenuContext ctx = data.context();
        List<Pill> pills = new ArrayList<>();
        if (!ctx.relationship().getString().isEmpty()) {
            pills.add(new Pill(ctx.relationship(), CinematicPalette.BADGE_GOLD_BG,
                    CinematicPalette.GOLD_MID, CinematicPalette.SPEAKER_GOLD));
        }
        if (!ctx.settlement().getString().isEmpty()) {
            pills.add(new Pill(ctx.settlement(), CinematicPalette.CYAN_BADGE_BG,
                    CinematicPalette.BRONZE_MID, CinematicPalette.TEXT_PRIMARY));
        }
        if (!ctx.standing().getString().isEmpty()) {
            pills.add(new Pill(ctx.standing(), CinematicPalette.BADGE_READY_BG,
                    CinematicPalette.GOLD_MID, CinematicPalette.GOLD_BRIGHT));
        }
        for (Component badge : ctx.badges()) {
            String lower = badge.getString().toLowerCase(Locale.ROOT);
            boolean warn = lower.contains("crisis") || lower.contains("wanted") || lower.contains("outlaw")
                    || lower.contains("buscad") || lower.contains("procurad") || lower.contains("通缉");
            pills.add(new Pill(badge,
                    warn ? CinematicPalette.BADGE_CRIMSON_BG : CinematicPalette.PANEL_INSET,
                    warn ? CinematicPalette.DANGER_CRIMSON : CinematicPalette.BRONZE_MID,
                    warn ? CinematicPalette.GOLD_BRIGHT : CinematicPalette.TEXT_PRIMARY));
        }
        int curX = x;
        int limit = x + maxW;
        List<Component> overflow = new ArrayList<>();
        for (Pill pill : pills) {
            Component text = capitalizeLeading(pill.text());
            int pw = this.font.width(text) + 8;
            if (curX + pw > limit) {
                overflow.add(text);
                continue;
            }
            CinematicPrimitives.drawBadgePill(graphics, this.font, curX, y, text,
                    pill.bg(), pill.border(), pill.fg(), alpha);
            curX += pw + 4;
        }
        if (!overflow.isEmpty() && inRect(x, y, maxW, 12, mouseX, mouseY)) {
            tooltip(overflow);
        }
    }

    private static Component capitalizeLeading(Component text) {
        String raw = text.getString();
        if (raw.isEmpty()) {
            return text;
        }
        int cp = raw.codePointAt(0);
        if (!Character.isLowerCase(cp)) {
            return text;
        }
        String updated = new StringBuilder(raw.length())
                .appendCodePoint(Character.toUpperCase(cp))
                .append(raw, Character.charCount(cp), raw.length())
                .toString();
        return Component.literal(updated).withStyle(text.getStyle());
    }

    private record Pill(Component text, int bg, int border, int fg) {
    }

    private void renderCinematicSheet(GuiGraphics graphics, QuestCard card, int top,
                                      int mouseX, int mouseY, float partialTick) {
        float alpha = cinematicAlpha(partialTick);
        int left = contentLeft() + 8;
        int width = Math.max(40, contentWidth() - 16);
        int y = top + 6;
        boolean ready = card.state() == QuestMenuStatus.READY;

        ItemStack titleIconStack = firstRelevantStack(card);
        CinematicTextures.Icon fallbackIcon = ready ? CinematicTextures.Icon.READY_STAR
                : CinematicTextures.Icon.SCROLL_CREST;
        CinematicPrimitives.drawItemOrIcon(graphics, titleIconStack, fallbackIcon, left, y - 1, 20, alpha);

        int titleX = left + 25;
        int titleColW = cinematicTitleWidth(card, width);
        int nextY = CardText.draw(graphics, this.font, card.title(), titleX, y + 3, titleColW,
                ready ? CinematicPalette.PARCHMENT_READY : CinematicPalette.PARCHMENT_INK);
        renderCinematicDifficulty(graphics, card, left + width - 16, y + 1, mouseX, mouseY, alpha);
        y = Math.max(y + 20, nextY) + 3;

        if (hasChainLabel(card)) {
            CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.CHAIN, left + 2, y - 1, 10, alpha);
            y = CardText.draw(graphics, this.font, card.chainLabel(), left + 15, y,
                    Math.max(40, width - 15), CinematicPalette.PARCHMENT_INK_MUTED) + 2;
        }

        CinematicPrimitives.drawQuestDivider(graphics, left, y + 1, width, alpha);
        y += 8;

        if (!card.dialogue().getString().isEmpty()
                && (data.greeting().getString().isEmpty() || !card.dialogue().getString().equals(data.greeting().getString()))) {
            y = CardText.draw(graphics, this.font, card.dialogue(), left, y, width,
                    CinematicPalette.PARCHMENT_DIALOGUE) + 6;
        }

        if (!card.objectives().isEmpty()) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, width,
                    CinematicTextures.Icon.OBJECTIVES, Component.translatable("mcaquests.status.objectives"), alpha);
            y += 18;

            for (int i = 0; i < card.objectives().size(); i++) {
                CardObjective objective = card.objectives().get(i);
                CinematicTextures.Icon boxIcon = switch (objective.state()) {
                    case DONE -> CinematicTextures.Icon.BOX_CHECKED;
                    case LOST -> CinematicTextures.Icon.OBJ_LOST;
                    case UNAVAILABLE -> inferObjectiveIcon(objective) == CinematicTextures.Icon.OBJ_MISSING_ASSIGNMENT
                            ? CinematicTextures.Icon.OBJ_MISSING_ASSIGNMENT : CinematicTextures.Icon.OBJ_WAITING;
                    case PENDING -> objective.delivery().proof() ? CinematicTextures.Icon.OBJ_SHOWN
                            : objective.readyToDeliver() ? CinematicTextures.Icon.OBJ_HELD
                            : CinematicTextures.Icon.BOX_EMPTY;
                };
                int textX = left + 30;
                boolean hasBtn = objective.delivery().hasAction();
                int btnW = hasBtn ? inlineDeliverButtonWidth(objective, width) : 0;
                int rowW = hasBtn ? Math.max(40, width - 30 - (btnW + 6)) : Math.max(40, width - 30);
                Component objLabel = objectiveText(objective);
                int textH = CardText.height(this.font, objLabel, rowW);
                int rowOffset = (hasBtn && textH <= 10) ? 4 : 1;

                CinematicNineSlice.blitIcon(graphics, boxIcon, left + 2, y + rowOffset, 10, alpha);

                CinematicTextures.Icon semantic = inferObjectiveIcon(objective);
                CinematicPrimitives.drawItemOrIcon(graphics, objective.icon(), semantic, left + 15, y + rowOffset - 1, 12, alpha);

                int rowColor = switch (objective.state()) {
                    case DONE -> CinematicPalette.PARCHMENT_READY;
                    case LOST -> CinematicPalette.PARCHMENT_URGENT;
                    case UNAVAILABLE -> CinematicPalette.PARCHMENT_INK_MUTED;
                    case PENDING -> CinematicPalette.PARCHMENT_INK;
                };
                CardText.draw(graphics, this.font, objLabel, textX, y + rowOffset, rowW, rowColor);
                int minRowH = hasBtn ? 20 : 14;
                y += Math.max(minRowH, textH) + 3;

                if (showsBar(objective)) {
                    CinematicPrimitives.drawProgressBar(graphics, textX, y, Math.max(24, width - 30),
                            objective.current(), objective.required(), CinematicTextures.BAR_EMERALD, alpha);
                    y += 10;
                }
                if (objective.delivery().isDelivery()) {
                    y = CardText.draw(graphics, this.font, deliveryLine(objective), textX, y,
                            Math.max(40, width - 30),
                            objective.state() == CardObjective.State.DONE
                                    ? CinematicPalette.PARCHMENT_READY : CinematicPalette.PARCHMENT_INK_MUTED) + 2;
                }
                if (i + 1 < card.objectives().size()) {
                    y += 4;
                }
            }
            y += 4;
        }

        java.util.Optional<Component> hint = giftHint(card);
        if (hint.isPresent()) {
            y = CardText.draw(graphics, this.font, hint.get(), left, y, width, CinematicPalette.PARCHMENT_INK_MUTED) + 4;
        }

        if (!card.rewards().isEmpty() || !card.rewardIcons().isEmpty()) {
            CinematicPrimitives.drawSectionRibbon(graphics, this.font, left, y, width,
                    CinematicTextures.Icon.REWARDS_GIFT,
                    Component.translatable("mcaquests.status.rewards"), alpha);
            y += 18;
            if (!card.rewardIcons().isEmpty()) {
                int perRow = Math.max(1, width / SLOT_PITCH);
                for (int i = 0; i < card.rewardIcons().size(); i++) {
                    int col = i % perRow;
                    int row = i / perRow;
                    int sx = left + 2 + col * SLOT_PITCH;
                    int sy = y + row * SLOT_PITCH;
                    ItemStack stack = card.rewardIcons().get(i);
                    CinematicPrimitives.drawItemSlot(graphics, stack, sx, sy, alpha);
                    if (hoveringInWell(sx, sy, 18, 18, mouseX, mouseY)) {
                        itemTooltip(stack);
                    }
                }
                int rows = (card.rewardIcons().size() + perRow - 1) / perRow;
                y += rows * SLOT_PITCH + 2;
            }
            if (!card.rewards().isEmpty()) {
                rewardRows(graphics, card, left, y, width, true, alpha);
            }
        }
    }

    private void renderCinematicDifficulty(GuiGraphics graphics, QuestCard card, int x, int y,
                                           int mouseX, int mouseY, float alpha) {
        if (card.difficulty() == null || card.difficulty().isBlank()) {
            return;
        }
        CinematicTextures.Icon icon = switch (card.difficulty()) {
            case "easy" -> CinematicTextures.Icon.DIFF_EASY;
            case "medium" -> CinematicTextures.Icon.DIFF_MEDIUM;
            case "hard" -> CinematicTextures.Icon.DIFF_HARD;
            default -> null;
        };
        if (icon == null) {
            return;
        }
        CinematicNineSlice.blitIcon(graphics, icon, x, y, 16, alpha);
        if (hoveringInWell(x, y, 16, 16, mouseX, mouseY)) {
            tooltip(Component.translatable("mcaquests.tooltip.difficulty." + card.difficulty()));
        }
    }

    private static ItemStack firstRelevantStack(QuestCard card) {
        for (CardObjective obj : card.objectives()) {
            if (!obj.icon().isEmpty()) {
                return obj.icon();
            }
        }
        if (!card.rewardIcons().isEmpty()) {
            return card.rewardIcons().get(0);
        }
        return ItemStack.EMPTY;
    }

    static CinematicTextures.Icon inferObjectiveIcon(CardObjective objective) {
        return CinematicTextures.resolveObjectiveIcon(objective);
    }

    private int cinematicTitleWidth(QuestCard card, int width) {
        return Math.max(40, width - 25 - (difficultyPips(card.difficulty()) != null ? 20 : 0));
    }

    private int cinematicChainHeight(QuestCard card, int width) {
        return CardText.height(this.font, card.chainLabel(), Math.max(40, width - 15)) + 2;
    }

    private void renderChooser(GuiGraphics graphics) {
        if (chooser.isEmpty()) {
            return;
        }
        int top = view.screenY(chooserTop);
        if (GuiTheme.isCinematic()) {
            CinematicPrimitives.drawParchmentCard(graphics, contentLeft(), top, contentWidth(), chooserHeight(),
                    false, true, cinematicAlpha());
            CardText.draw(graphics, this.font, chooserTitle(), contentLeft() + CARD_PAD, top + CARD_PAD,
                    wrapWidth(), CinematicPalette.PARCHMENT_READY);
            return;
        }
        Panel.card(graphics, contentLeft(), top, contentWidth(), chooserHeight(), Panel.CardStyle.READY);
        CardText.draw(graphics, this.font, chooserTitle(), contentLeft() + CARD_PAD, top + CARD_PAD,
                wrapWidth(), Palette.READY);
    }

    private void renderVillagerHeader(GuiGraphics graphics, int mouseX, int mouseY) {
        int top = headerBandBottom() + 3;
        int boxX = contentLeft();
        Panel.well(graphics, boxX, top, PORTRAIT_W, PORTRAIT_H);
        renderPortrait(graphics, boxX, top, mouseX, mouseY);

        int textLeft = boxX + PORTRAIT_W + 8;
        int textWidth = Math.max(1, contentRight() - textLeft);
        drawFirstLine(graphics, data.villagerName(), textLeft, top + 4, textWidth, Palette.TITLE);
        drawFirstLine(graphics, Component.translatable("mcaquests.label.profession", data.profession()),
                textLeft, top + 16, textWidth, Palette.SUBTITLE);

        Component hearts = Component.translatable("mcaquests.label.hearts", data.hearts());
        Panel.icon(graphics, GuiTextures.ICON_HEART_FULL, textLeft - 2, top + 26);
        graphics.drawString(this.font, hearts, textLeft + 15, top + 30, Palette.SUBTITLE, false);
        if (inRect(textLeft - 2, top + 26, 17 + this.font.width(hearts), 16, mouseX, mouseY)) {
            tooltip(Component.translatable("mcaquests.tooltip.hearts"));
        }

        int below = top + PORTRAIT_H + 2;
        if (hasGreeting()) {
            drawFirstLine(graphics, data.greeting().copy().withStyle(ChatFormatting.ITALIC),
                    contentLeft(), below, contentWidth(), Palette.DIALOGUE);
            below += GREETING_H;
        }
        if (hasNotice()) {
            for (FormattedCharSequence line : noticeLines()) {
                graphics.drawString(this.font, line, contentLeft(), below, Palette.HEADING, false);
                below += 10;
            }
        }
    }

    private void drawFirstLine(GuiGraphics graphics, Component text, int x, int y, int width, int colour) {
        List<FormattedCharSequence> lines = this.font.split(text, width);
        if (!lines.isEmpty()) {
            graphics.drawString(this.font, lines.get(0), x, y, colour, false);
        }
    }

    private void renderPortrait(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        LivingEntity entity = resolvePortrait();
        if (entity == null) {
            Panel.icon(graphics, GuiTextures.ICON_PROF_VILLAGER, x + (PORTRAIT_W - 16) / 2,
                    y + (PORTRAIT_H - 16) / 2);
            return;
        }
        int anchorX = x + PORTRAIT_W / 2;
        int anchorY = y + PORTRAIT_H - 3;
        graphics.enableScissor(x + 1, y + 1, x + PORTRAIT_W - 1, y + PORTRAIT_H - 1);
        float angleX = (float) Math.atan(((float) anchorX - mouseX) / 40.0F);
        float angleY = (float) Math.atan(((float) (anchorY - PORTRAIT_H / 2) - mouseY) / 40.0F);
        try {
            CinematicPrimitives.withoutNameplate(entity, () ->
                    InventoryScreen.renderEntityInInventoryFollowsAngle(graphics,
                            anchorX - PORTRAIT_W, anchorY - PORTRAIT_H,
                            anchorX + PORTRAIT_W, anchorY + PORTRAIT_H,
                            PORTRAIT_SCALE, 0.0625F, angleX, angleY, entity));
        } finally {
            graphics.disableScissor();
        }
    }

    @Nullable
    private LivingEntity resolvePortrait() {
        if (portraitResolved) {
            return portrait;
        }
        portraitResolved = true;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return null;
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && entity.getUUID().equals(data.villagerUuid())) {
                portrait = living;
                break;
            }
        }
        return portrait;
    }

    private void renderCard(GuiGraphics graphics, QuestCard card, int top, boolean ready,
                            int mouseX, int mouseY) {
        int width = contentWidth();
        int height = cardHeight(card);
        boolean hovered = hoveringInWell(contentLeft(), top, width, height, mouseX, mouseY);
        Panel.CardStyle style = ready ? Panel.CardStyle.READY
                : hovered ? Panel.CardStyle.HOVERED : Panel.CardStyle.RESTING;
        Panel.card(graphics, contentLeft(), top, width, height, style);

        int left = contentLeft() + CARD_PAD;
        int y = top + CARD_PAD;
        y = CardText.draw(graphics, this.font, card.title(), left, y, titleWidth(card),
                ready ? Palette.READY : Palette.TITLE) + 2;
        renderDifficulty(graphics, card, top, mouseX, mouseY);
        if (hasChainLabel(card)) {
            Panel.icon(graphics, GuiTextures.ICON_CHAIN, left - 1, y - 4);
            y = CardText.draw(graphics, this.font, card.chainLabel(), left + 18, y,
                    Math.max(1, wrapWidth() - 18), Palette.SUBTITLE) + 1;
        }
        for (FormattedCharSequence line : this.font.split(card.dialogue(), wrapWidth())) {
            graphics.drawString(this.font, line, left, y, Palette.DIALOGUE, false);
            y += 10;
        }
        for (CardObjective objective : card.objectives()) {
            objectiveGlyph(graphics, objective, left, y);
            y = CardText.drawBulleted(graphics, this.font, BULLET, objectiveText(objective), left, y,
                    wrapWidth(), ObjectiveGlyphs.colour(objective.state()));
            if (showsBar(objective)) {
                Panel.bar(graphics, left + 8, y, wrapWidth() - 16, objective.current(),
                        objective.required(), GuiTextures.BAR_GREEN);
                y += Panel.barHeight() + 2;
            }
            if (objective.delivery().isDelivery()) {
                GuiTextures.Sprite deliveryGlyph = classicSemanticIcon(
                        CinematicTextures.resolveObjectiveIcon(objective));
                Panel.iconScaled(graphics, deliveryGlyph, left + 8, y - 3, 0.75F);
                y = CardText.draw(graphics, this.font, deliveryLine(objective), left + 22, y,
                        Math.max(1, deliveryWidth() - 14),
                        objective.state() == CardObjective.State.DONE ? Palette.REWARD : Palette.SUBTITLE);
            }
        }
        java.util.Optional<Component> hint = giftHint(card);
        if (hint.isPresent()) {
            y = CardText.draw(graphics, this.font, hint.get(), left, y, wrapWidth(), Palette.CONTEXT);
        }
        y = rewardRows(graphics, card, left, y, wrapWidth(), false, 1.0F);
        renderRewardIcons(graphics, card, left, y, mouseX, mouseY);
    }

    private void renderDifficulty(GuiGraphics graphics, QuestCard card, int top, int mouseX, int mouseY) {
        GuiTextures.Sprite pips = difficultyPips(card.difficulty());
        if (pips == null) {
            return;
        }
        int x = contentLeft() + contentWidth() - CARD_PAD - 16;
        Panel.icon(graphics, pips, x, top + CARD_PAD - 4);
        if (hoveringInWell(x, top + CARD_PAD - 4, 16, 16, mouseX, mouseY)) {
            tooltip(Component.translatable("mcaquests.tooltip.difficulty." + card.difficulty()));
        }
    }

    private void renderRewardIcons(GuiGraphics graphics, QuestCard card, int left, int y,
                                   int mouseX, int mouseY) {
        List<ItemStack> icons = card.rewardIcons();
        if (icons.isEmpty()) {
            return;
        }
        int available = Math.max(1, wrapWidth() / SLOT_PITCH);
        int top = y;
        for (int i = 0; i < icons.size(); i++) {
            ItemStack stack = icons.get(i);
            int x = left + (i % available) * SLOT_PITCH;
            y = top + (i / available) * SLOT_PITCH;
            Panel.slot(graphics, x, y);
            graphics.renderItem(stack, x + 1, y + 1);
            graphics.renderItemDecorations(this.font, stack, x + 1, y + 1);
            if (hoveringInWell(x, y, 18, 18, mouseX, mouseY)) {
                itemTooltip(stack);
            }
        }
    }

    /** Measure and draw from the same translation keys and widths in both styles. */
    private int rewardRows(@Nullable GuiGraphics graphics, QuestCard card, int x, int y, int width,
                           boolean cinematic, float alpha) {
        int textWidth = Math.max(1, width - 17);
        for (Component reward : card.rewards()) {
            if (graphics != null) {
                String key = reward.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                        ? tr.getKey() : "";
                CinematicTextures.Icon icon = switch (key) {
                    case "mcaquests.reward.hearts" -> CinematicTextures.Icon.HEART;
                    case "mcaquests.reward.currency", "mcaquests.reward.currency_range" -> CinematicTextures.Icon.COIN;
                    case "mcaquests.reward.xp" -> CinematicTextures.Icon.XP_STAR;
                    case "mcaquests.reward.village_reputation", "mcaquests.reward.faction_standing",
                            "mcaquests.reward.project_standing" -> CinematicTextures.Icon.SETTLEMENT;
                    default -> CinematicTextures.Icon.REWARDS_GIFT;
                };
                if (cinematic) CinematicNineSlice.blitIcon(graphics, icon, x + 2, y, 12, alpha);
                else Panel.iconScaled(graphics, switch (icon) {
                    case HEART -> GuiTextures.ICON_HEART_FULL;
                    case COIN -> GuiTextures.ICON_COIN;
                    case XP_STAR -> GuiTextures.ICON_XP;
                    case SETTLEMENT -> GuiTextures.ICON_PROJECT;
                    default -> GuiTextures.ICON_GIFT;
                }, x + 2, y, 0.75F);
                CardText.draw(graphics, this.font, reward, x + 17, y + 2, textWidth,
                        cinematic ? CinematicPalette.PARCHMENT_REWARD : Palette.REWARD);
            }
            y += Math.max(14, CardText.height(this.font, reward, textWidth) + 4);
        }
        return y;
    }
}
