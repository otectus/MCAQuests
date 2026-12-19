package dev.otectus.mcaquests.rt;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.client.*;
import dev.otectus.mcaquests.api.guide.*;
import dev.otectus.mcaquests.quest.guidance.*;
import dev.otectus.mcaquests.network.*;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import dev.otectus.mcaquests.quest.QuestMenuStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/** Disposable client snapshots. Only receives ticks when the UI fixture was explicitly selected. */
final class Capture203 {
    private int frame;
    private static final List<String> SCENES = List.of("workday", "classic", "project", "journal", "hud", "rewards", "handoff", "return");
    private static Component text(String value) { return Component.literal(value); }

    private static CardObjective ready(ItemStack stack, int index) {
        return new CardObjective(stack.getHoverName().copy().append("  ").append(Component.translatable("mcaquests.delivery.ready")),
                0, 1, CardObjective.State.PENDING, stack, 0, 1, CardObjective.Delivery.DELIVER_HERE,
                true, Component.empty()).withSemantic("item_delivery", index);
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getOverlay() != null) return;
        int tick = ++frame;
        if (tick < 80) return;
        int scene = (tick - 80) / 60;
        int step = (tick - 80) % 60;
        if (scene >= SCENES.size()) {
            if (step == 0) mc.stop();
            return;
        }
        if (scene == 4 && mc.screen != null) mc.setScreen(null);
        if (scene == 5 && step == 15 && mc.screen instanceof QuestMenuScreen)
            mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_END, 0, 0);
        if (step == 48) {
            Screenshot.grab(mc.gameDirectory, SCENES.get(scene) + ".png", mc.getMainRenderTarget(), ignored -> {});
        }
        if (step != 0 && !(scene == 4 && step == 45)) return;
        UUID giver = mc.player.getUUID();
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof net.minecraft.world.entity.npc.Villager) {
                giver = entity.getUUID();
                break;
            }
        }
        var id = ResourceLocation.tryParse("mcaquests:townstead_first_workday_as_an_adult");
        var title = Component.translatable("mcaquests.quest.townstead_first_workday_as_an_adult.title");
        var name = text("Radomir (Following) Ruzicka");
        var dialogue = Component.translatable("mcaquests.quest.townstead_first_workday_as_an_adult.dialogue.in_progress");
        var rows = List.of(ready(new ItemStack(Items.COMPASS), 0), ready(new ItemStack(Items.BOOK), 1),
                new CardObjective(Component.translatable("mcaquests.site.visit", "Radomir", new ItemStack(Items.STONECUTTER).getHoverName(), 6),
                        0, 1, CardObjective.State.PENDING, ItemStack.EMPTY).withSemantic("workplace", 2),
                new CardObjective(Component.translatable("mcaquests.site.shift", 30), 30, 30,
                        CardObjective.State.DONE, ItemStack.EMPTY).withSemantic("shift", 3));
        List<Component> rewards = List.of(Component.translatable("mcaquests.reward.currency", Items.EMERALD.getDescription(), 4),
                Component.translatable("mcaquests.reward.xp", 25), Component.translatable("mcaquests.reward.hearts", 8));
        var card = new QuestCard(id, title, text("Lostward"), dialogue, rows, rewards,
                List.of(new ItemStack(Items.EMERALD, 4)), "medium",
                Optional.of(UUID.randomUUID()), QuestMenuStatus.IN_PROGRESS, false);
        var packet = QuestMenuDataS2CPacket.cards(giver, name, text("Mason · 1"), 25, QuestMenuStatus.IN_PROGRESS, List.of(card));
        McaQuestsConfig.CLIENT.guiStyle.set(scene == 1 ? McaQuestsConfig.GuiStyle.CLASSIC : McaQuestsConfig.GuiStyle.CINEMATIC);
        switch (scene) {
            case 0, 1, 5 -> mc.setScreen(new QuestMenuScreen(packet));
            case 2 -> mc.setScreen(new ProjectMenuScreen(giver, List.of(new ProjectCard(id, text("The Mason’s Yard"),
                    text("Lostward"), name, text("Laying the foundation"), text("Bring stone for the yard."),
                    List.of(new ProjectObjectiveLine(text("Stone bricks"), 13, 32, 6)), rewards, ProjectMenuStatus.IN_PROGRESS)), null));
            case 6 -> {
                try {
                    var bridge = Class.forName("dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge");
                    for (var entity : mc.level.entitiesForRendering()) {
                        if (!entity.getUUID().equals(giver)) continue;
                        var parent = (net.minecraft.client.gui.screens.Screen) bridge.getMethod("createInteractScreen", Object.class)
                                .invoke(null, entity);
                        if (parent == null) throw new IllegalStateException("MCA dialogue missing");
                        mc.setScreen(parent);
                        ConversationsUiBridge.captureReturnScreen(parent, giver);
                        QuestClientHandlers.openMenu(packet);
                        break;
                    }
                } catch (ReflectiveOperationException failure) {
                    dev.otectus.mcaquests.McaQuests.LOGGER.warn("No Conversations capture", failure);
                }
            }
            case 7 -> {
                if (mc.screen instanceof QuestMenuScreen) mc.screen.onClose();
            }
            case 3, 4 -> {
                ClientQuestData.update(List.of(new QuestLogEntry(id, giver, title, name, text("Lostward"), rows, false,
                        false, true, OptionalLong.empty(), List.of()),
                        new QuestLogEntry(ResourceLocation.tryParse("mcaquests:cartographer_guide_the_surveyor"), giver,
                                text("Guide the Surveyor"), name, Component.empty(), List.of(new CardObjective(text("Follow the surveyor"),
                                0, 1, CardObjective.State.PENDING, ItemStack.EMPTY).withSemantic("lead")), false, false,
                                false, OptionalLong.empty(), List.of())));
                if (scene == 4) {
                    var target = GuidanceTarget.ofPos(mc.player.blockPosition().south(20), mc.level.dimension(),
                            GuidanceKind.WORKSTATION, text("Stonecutter"), 6, false);
                    var task = TaskGuide.state(TaskGuide.Kind.QUEST, id + "@" + giver, id, giver, title,
                            GuideVerb.REACH, ExecutionStatus.ACTIONABLE, LocationState.FIXED, rows.get(2).text(),
                            Optional.empty(), Optional.of(target), false);
                    ClientGuidanceData.update(new GuidanceSnapshot(List.of(task), 0, GuidanceMode.FOCUS, 0));
                    if (!ClientQuestData.isHudVisible()) ClientQuestData.toggleHud();
                }
                mc.setScreen(scene == 3 ? new QuestLogScreen() : null);
            }
        }
    }
}
