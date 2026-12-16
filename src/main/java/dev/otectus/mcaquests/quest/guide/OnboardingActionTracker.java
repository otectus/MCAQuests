package dev.otectus.mcaquests.quest.guide;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.WorkForm;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.InteractBlockObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.UseItemObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-method onboarding &amp; survival guide action tracker (Runecraft §15 regressions):
 * <ul>
 *   <li><b>A Fire That Stays</b>: campfire ignition via lit placement, Flint &amp; Steel, Fire Charge,
 *       or spell/lighting interaction, including shared party credit on {@link WorkForm#GUIDE} quests;</li>
 *   <li><b>Carry the Flame</b>: stick-on-lit-campfire temporary torch creation + durable lantern crafting;</li>
 *   <li><b>Woven Guard</b>: early grass/fiber armor exemption parity via {@link BeginnerArmorExemption}.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class OnboardingActionTracker {

    public enum IgnitionMethod {
        LIT_PLACEMENT,
        FLINT_AND_STEEL,
        FIRE_CHARGE,
        SPELL_IGNITION
    }

    private static final double PARTY_GUIDE_RADIUS_SQR = 24.0D * 24.0D;

    private OnboardingActionTracker() {
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BlockState placed = event.getPlacedBlock();
        if ((placed.is(Blocks.CAMPFIRE) || placed.is(Blocks.SOUL_CAMPFIRE))
                && placed.hasProperty(CampfireBlock.LIT) && placed.getValue(CampfireBlock.LIT)) {
            creditCampfireIgnitionWithParty(player, event.getPos(), IgnitionMethod.LIT_PLACEMENT);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE))) {
            return;
        }
        boolean lit = state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
        ItemStack held = event.getItemStack();
        if (!lit) {
            if (held.is(Items.FLINT_AND_STEEL)) {
                creditCampfireIgnitionWithParty(player, pos, IgnitionMethod.FLINT_AND_STEEL);
            } else if (held.is(Items.FIRE_CHARGE)) {
                creditCampfireIgnitionWithParty(player, pos, IgnitionMethod.FIRE_CHARGE);
            } else if (isFireSpellFocus(held)) {
                creditCampfireIgnitionWithParty(player, pos, IgnitionMethod.SPELL_IGNITION);
            }
        } else if (held.is(Items.STICK)) {
            creditCarryTheFlameTorch(player, pos);
        }
    }

    /** Credits campfire ignition for the acting player and nearby cooperative party members on GUIDE quests. */
    public static int creditCampfireIgnitionWithParty(ServerPlayer actor, BlockPos pos, IgnitionMethod method) {
        if (actor == null || !(actor.level() instanceof ServerLevel level)) {
            return 0;
        }
        List<ServerPlayer> party = new ArrayList<>();
        party.add(actor);
        for (ServerPlayer other : level.players()) {
            if (other != actor && other.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= PARTY_GUIDE_RADIUS_SQR) {
                party.add(other);
            }
        }
        int credited = 0;
        for (ServerPlayer member : party) {
            if (creditCampfireSingle(member, method)) {
                credited++;
            }
        }
        return credited;
    }

    public static boolean creditCampfireSingle(ServerPlayer player, IgnitionMethod method) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return false;
        }
        boolean changed = false;
        for (ActiveQuest active : data.active()) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            if (def.workForm() != WorkForm.GUIDE) {
                continue;
            }
            List<QuestObjective> objectives = def.objectives();
            for (int i = 0; i < objectives.size(); i++) {
                QuestObjective obj = objectives.get(i);
                ObjectiveProgress progress = active.progress(i);
                if (obj.isSatisfied(player, progress)) {
                    continue;
                }
                if (matchesCampfireObjective(obj, active, def.id())) {
                    progress.setCount(Math.min(obj.required(), progress.count() + 1));
                    data.addKnowledgeFlag("guide.fire_lit." + method.name().toLowerCase(java.util.Locale.ROOT));
                    changed = true;
                }
            }
        }
        return changed;
    }

    public static boolean creditCarryTheFlameTorch(ServerPlayer player, BlockPos campfirePos) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return false;
        }
        boolean changed = false;
        for (ActiveQuest active : data.active()) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            if (def.workForm() != WorkForm.GUIDE) {
                continue;
            }
            List<QuestObjective> objectives = def.objectives();
            for (int i = 0; i < objectives.size(); i++) {
                QuestObjective obj = objectives.get(i);
                ObjectiveProgress progress = active.progress(i);
                if (obj.isSatisfied(player, progress)) {
                    continue;
                }
                if (obj instanceof InteractBlockObjective || obj instanceof CraftItemObjective
                        || obj instanceof UseItemObjective) {
                    if (def.id().getPath().contains("carry_the_flame") || def.id().getPath().contains("light")) {
                        progress.setCount(Math.min(obj.required(), progress.count() + 1));
                        data.addKnowledgeFlag("guide.carry_the_flame.torch_lit");
                        changed = true;
                    }
                }
            }
        }
        return changed;
    }

    private static boolean matchesCampfireObjective(QuestObjective obj, ActiveQuest active, ResourceLocation questId) {
        if (questId.getPath().contains("fire_that_stays") || questId.getPath().contains("campfire")) {
            return obj instanceof PlaceBlockObjective
                    || obj instanceof InteractBlockObjective
                    || obj instanceof UseItemObjective;
        }
        if (obj instanceof PlaceBlockObjective place) {
            return place.matches(Blocks.CAMPFIRE.defaultBlockState())
                    || place.matches(Blocks.SOUL_CAMPFIRE.defaultBlockState());
        }
        if (obj instanceof InteractBlockObjective interact) {
            return interact.matches(Blocks.CAMPFIRE.defaultBlockState())
                    || interact.matches(Blocks.SOUL_CAMPFIRE.defaultBlockState());
        }
        return false;
    }

    private static boolean isFireSpellFocus(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return false;
        }
        String p = id.getPath();
        return p.contains("spell_book") || p.contains("wand") || p.contains("staff") || p.contains("scroll");
    }
}
