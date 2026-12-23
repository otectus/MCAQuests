package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.api.guide.HintQuestion;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicButton;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPrimitives;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import dev.otectus.mcaquests.network.QuestHintC2SPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/**
 * The questions a player can put to a villager about one of their quests (1.9.0).
 *
 * <p>Choosing one sends it to the server and returns to the villager's quest screen, where the answer
 * appears in the villager's voice. The answer is built from the same guide the tracker shows, so a
 * villager cannot send the player somewhere the rest of the interface would contradict.
 */
public class QuestAskScreen extends McaQuestsScreen {

    private final Screen parent;
    private final UUID villagerUuid;
    private final String instanceKey;
    private final Component questTitle;

    public QuestAskScreen(Screen parent, UUID villagerUuid, String instanceKey, Component questTitle) {
        super(Component.translatable("mcaquests.screen.ask.title"));
        this.parent = parent;
        this.villagerUuid = villagerUuid;
        this.instanceKey = instanceKey;
        this.questTitle = questTitle;
    }

    @Override
    protected CinematicTextures.Icon titlePlaqueIcon() {
        return CinematicTextures.Icon.ASK;
    }

    @Override
    protected int preferredModalBodyHeight() {
        return HintQuestion.values().length * 26 + 8;
    }

    @Override
    protected int extraHeaderHeight() {
        return GuiTheme.isCinematic() ? 24 : 18;
    }

    @Override
    protected void init() {
        super.init();
        boolean cinematic = GuiTheme.isCinematic();
        int maxNeeded = 200;
        for (HintQuestion question : HintQuestion.values()) {
            Component label = Component.translatable(question.key());
            int need = cinematic
                    ? CinematicButton.requiredWidth(this.font, label, 22, true)
                    : (this.font.width(label) + 16);
            maxNeeded = Math.max(maxNeeded, need);
        }
        int width = Math.min(Math.max(40, contentWidth() - 10), maxNeeded);
        int x = centerX() - width / 2;
        int y = 4;
        for (HintQuestion question : HintQuestion.values()) {
            Component label = Component.translatable(question.key());
            if (cinematic) {
                CinematicButton btn = CinematicButton.create(label, b -> {
                    PacketDistributor.sendToServer(new QuestHintC2SPacket(villagerUuid, instanceKey, question));
                    returnToParent();
                }).variant(CinematicButton.Variant.SECONDARY_BRONZE)
                        .icon(CinematicTextures.Icon.ASK)
                        .bounds(x, view.screenY(y), width, 22)
                        .build();
                addScrolledWidget(btn, y, 22);
                y += 26;
            } else {
                addScrolledWidget(McaButton.create(label, b -> {
                    PacketDistributor.sendToServer(new QuestHintC2SPacket(villagerUuid, instanceKey, question));
                    returnToParent();
                }).bounds(x, view.screenY(y), width, 20).build(), y, 20);
                y += 24;
            }
        }
        view.setContentHeight(Math.max(0, y - 4));
        Component backLabel = Component.translatable("mcaquests.button.back");
        int backW = Math.min(Math.max(48, contentWidth()),
                Math.max(104, cinematic ? CinematicButton.requiredWidth(this.font, backLabel, 22, true)
                        : (this.font.width(backLabel) + 16)));
        if (cinematic) {
            addRenderableWidget(CinematicButton.create(backLabel,
                            b -> returnToParent())
                    .variant(CinematicButton.Variant.SECONDARY_BRONZE)
                    .icon(CinematicTextures.Icon.CROSS)
                    .bounds(centerX() - backW / 2, footerButtonY(), backW, 22)
                    .build());
        } else {
            addRenderableWidget(McaButton.create(backLabel,
                    b -> returnToParent()).bounds(centerX() - backW / 2, footerButtonY(), backW, 20).build());
        }
    }

    private void returnToParent() {
        ConversationsUiBridge.unregisterChildScreen(this);
        if (parent instanceof QuestMenuScreen menu && menu.returnParent() != null) {
            ConversationsUiBridge.registerChildScreen(menu, menu.villagerUuid());
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);
        Component clippedTitle = Component.literal(this.font.plainSubstrByWidth(
                questTitle.getString(), Math.max(1, contentWidth() - 12)));
        if (GuiTheme.isCinematic()) {
            float alpha = cinematicAlpha(partialTick);
            int boxY = headerBandBottom();
            CinematicPrimitives.drawHeaderBox(graphics, wellLeft(), boxY, wellRight() - wellLeft(), 20, alpha);
            centered(graphics, clippedTitle, centerX(), boxY + 6,
                    CinematicPalette.withAlpha(CinematicPalette.SPEAKER_GOLD, alpha));
        } else {
            centered(graphics, clippedTitle, centerX(), headerBandBottom() + 4, Palette.TITLE);
        }
        beginContentClip(graphics);
        endContentClip(graphics);
        renderScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        applyScrolledVisibility();
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
