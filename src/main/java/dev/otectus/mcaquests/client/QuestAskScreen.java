package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.api.guide.HintQuestion;
import dev.otectus.mcaquests.client.gui.McaButton;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.network.QuestHintC2SPacket;
import dev.otectus.mcaquests.network.QuestNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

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
    protected int extraHeaderHeight() {
        return 18;
    }

    @Override
    protected void init() {
        super.init();
        int width = Math.min(220, Math.max(40, contentWidth() - 10));
        int x = centerX() - width / 2;
        int y = 2;
        for (HintQuestion question : HintQuestion.values()) {
            addScrolledWidget(McaButton.create(Component.translatable(question.key()), b -> {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new QuestHintC2SPacket(villagerUuid, instanceKey, question));
                this.minecraft.setScreen(parent);
            }).bounds(x, view.screenY(y), width, 20).build(), y, 20);
            y += 24;
        }
        view.setContentHeight(Math.max(0, y - 4));
        int backW = Math.min(100, Math.max(40, contentWidth()));
        addRenderableWidget(McaButton.create(Component.translatable("mcaquests.button.back"),
                b -> this.minecraft.setScreen(parent)).bounds(centerX() - backW / 2, footerButtonY(), backW, 20).build());
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The background pass, then the panel behind the widgets; Screen.render calls it once a frame.
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderPanel(graphics);
        Component clippedTitle = Component.literal(this.font.plainSubstrByWidth(
                questTitle.getString(), Math.max(1, contentWidth())));
        centered(graphics, clippedTitle, centerX(), headerBandBottom() + 4, Palette.TITLE);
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
