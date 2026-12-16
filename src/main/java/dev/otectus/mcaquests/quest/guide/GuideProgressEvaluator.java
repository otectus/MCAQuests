package dev.otectus.mcaquests.quest.guide;

import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.WorkForm;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.ObtainItemObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Retroactive progress evaluator for {@link WorkForm#GUIDE} onboarding content (Runecraft §07 / §15):
 * evaluates live player stats, advancements, crafted item counts, and carried items so lighting a fire
 * or crafting light sources before opening a guide still counts cleanly.
 */
public final class GuideProgressEvaluator {

    private GuideProgressEvaluator() {
    }

    /** Evaluates and retroactively updates all {@link WorkForm#GUIDE} active quests for {@code player}. */
    public static boolean evaluateRetroactive(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return false;
        }
        boolean anyChanged = false;
        for (ActiveQuest active : data.active()) {
            anyChanged |= evaluateRetroactive(player, active);
        }
        return anyChanged;
    }

    public static boolean evaluateRetroactive(ServerPlayer player, ActiveQuest active) {
        boolean anyChanged = false;
        QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
        if (base == null) {
            return false;
        }
        QuestDefinition def = active.resolve(base);
        if (def.workForm() != WorkForm.GUIDE) {
            return false;
        }
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            QuestObjective obj = objectives.get(i);
            ObjectiveProgress progress = active.progress(i);
            if (obj.isSatisfied(player, progress)) {
                continue;
            }
            if (obj instanceof CraftItemObjective craft) {
                int statCount = countCraftedStats(player, craft);
                if (statCount > progress.count()) {
                    progress.setCount(Math.min(craft.required(), statCount));
                    anyChanged = true;
                }
            } else if (obj instanceof ObtainItemObjective obtain) {
                if (obtain.current(player, progress) >= obtain.required() && progress.count() < obtain.required()) {
                    progress.setCount(obtain.required());
                    anyChanged = true;
                }
            }
        }
        return anyChanged;
    }

    private static int countCraftedStats(ServerPlayer player, CraftItemObjective craft) {
        if (craft.target().item().isPresent()) {
            return player.getStats().getValue(Stats.ITEM_CRAFTED.get(craft.target().item().get()));
        }
        int total = 0;
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            if (craft.matches(new ItemStack(item))) {
                total += player.getStats().getValue(Stats.ITEM_CRAFTED.get(item));
            }
        }
        return total;
    }

    /** Checks whether all non-exclusive first-hour lifestyle leads remain simultaneously offerable. */
    public static List<ResourceLocation> nonExclusiveLifestyleLeadIds() {
        List<ResourceLocation> out = new ArrayList<>();
        for (QuestDefinition def : dev.otectus.mcaquests.data.QuestRegistry.all()) {
            if (def.enabled() && def.narrativeMetaOrNone().lifestyleTags().contains("lifestyle_invitation")) {
                out.add(def.id());
            }
        }
        return out;
    }
}
