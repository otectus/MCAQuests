package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * "Needed for: Bread for the apprentice · 4 remaining" on the tooltip of an item an active quest still
 * needs handed over (1.9.0).
 *
 * <p>Read from the quest log the server already sent: the objective's own icon and the units still owed
 * by the delivery ledger. Nothing is reserved or moved, and nothing is said for an item no quest needs,
 * so a common item does not grow a line for every quest in the log. At most two quests are named; the
 * journal lists the rest.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID, value = Dist.CLIENT)
public final class QuestItemTooltips {

    private static final int MAX_LINES = 2;

    private QuestItemTooltips() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || event.getEntity() == null || !McaQuestsConfig.CLIENT.showQuestItemTooltips.get()) {
            return;
        }
        int shown = 0;
        int more = 0;
        for (QuestLogEntry entry : ClientQuestData.active()) {
            for (CardObjective objective : entry.objectives()) {
                if (!objective.delivery().isDelivery() || objective.satisfied() || objective.icon().isEmpty()
                        || !ItemStack.isSameItem(objective.icon(), stack) || objective.remaining() <= 0) {
                    continue;
                }
                if (shown < MAX_LINES) {
                    event.getToolTip().add(Component.translatable("mcaquests.tooltip.needed_for", entry.title(),
                            objective.remaining()).withStyle(ChatFormatting.GRAY));
                    shown++;
                } else {
                    more++;
                }
            }
        }
        if (more > 0) {
            event.getToolTip().add(Component.translatable("mcaquests.tooltip.needed_for_more", more)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
