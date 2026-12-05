package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** G08 / W21: rows that each read "done" while sharing one stack say what they need together. */
class AggregateDeficitTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("two eight-bread rows and eight bread: sixteen needed, eight deliverable")
    void sharedStock() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        player.getInventory().setItem(0, new ItemStack(Items.BREAD, 8));
        ItemDeliveryObjective delivery = new ItemDeliveryObjective(Items.BREAD, 8, true);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("testpack", "two_breads");
        QuestDefinition def = new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(),
                RepeatRule.DEFAULT, new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE),
                Map.of(), List.of(delivery, delivery), List.of(), TurnInSpec.DEFAULT, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE);
        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("Rowan"),
                ResourceLocation.withDefaultNamespace("farmer"), ResourceLocation.withDefaultNamespace("overworld"), 0, 2, null);

        assertTrue(delivery.isSatisfied(player, active.progress(0)));
        assertTrue(delivery.isSatisfied(player, active.progress(1)));
        List<QuestManager.ItemDeficit> deficits = QuestManager.aggregateDeficits(player, def, active);
        assertEquals(1, deficits.size());
        assertEquals(16, deficits.get(0).needed());
        assertEquals(8, deficits.get(0).deliverable());
        assertEquals(8, deficits.get(0).missing());
        assertEquals(8, player.getInventory().getItem(0).getCount(), "reading the deficit moves nothing");

        player.getInventory().setItem(1, new ItemStack(Items.BREAD, 8));
        assertTrue(QuestManager.aggregateDeficits(player, def, active).isEmpty());
    }

    @Test
    @DisplayName("goods only in the offhand do not count toward what can be handed over")
    void slotPolicy() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        player.getInventory().offhand.set(0, new ItemStack(Items.BREAD, 8));
        ItemDeliveryObjective delivery = new ItemDeliveryObjective(Items.BREAD, 8, true);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("testpack", "offhand_bread");
        QuestDefinition def = new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(),
                RepeatRule.DEFAULT, new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE),
                Map.of(), List.of(delivery), List.of(), TurnInSpec.DEFAULT, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE);
        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("Rowan"),
                ResourceLocation.withDefaultNamespace("farmer"), ResourceLocation.withDefaultNamespace("overworld"), 0, 1, null);
        List<QuestManager.ItemDeficit> deficits = QuestManager.aggregateDeficits(player, def, active);
        assertEquals(1, deficits.size(), "the hand-over never takes from the offhand (G11)");
        assertEquals(0, deficits.get(0).deliverable());
    }
}
