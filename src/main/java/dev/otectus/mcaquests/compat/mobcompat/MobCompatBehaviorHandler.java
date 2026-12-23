package dev.otectus.mcaquests.compat.mobcompat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.event.QuestCompletedEvent;
import dev.otectus.mcaquests.compat.CrimeBridge;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.leaf.MobCompatCharacterCondition;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Survival gameplay hooks for natively hostile {@code mcamobcompat} factions:
 * <ul>
 *   <li><b>Illager Parley</b>: non-raiding Pillagers and Illagers hold fire and open quest
 *       contracts when approached with an Ominous Banner, Bad Omen, MCA: Crime outlaw/wanted status,
 *       an active Illager quest, the {@code mcaquests:illager_pact} flag, or an emerald bribe.</li>
 *   <li><b>Witch's Bargain</b>: non-raiding Witches hold fire and open quest contracts when
 *       approached with alchemical reagents, a tamed Cat, an active Witch quest, the
 *       {@code mcaquests:witch_accord} flag, or a reagent bribe.</li>
 * </ul>
 * Attacking either faction immediately shatters truces and bars diplomatic access for the configured
 * duration; active village raiders always remain hostile.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class MobCompatBehaviorHandler {

    private static final MobCompatParleyPolicy.TruceTracker TRUCES = new MobCompatParleyPolicy.TruceTracker();

    private record InteractDedupKey(UUID playerId, int entityId, InteractionHand hand) {
    }

    private static final Map<InteractDedupKey, Long> RECENT_INTERACTS = new HashMap<>();
    private static final int INTERACT_DEDUP_CAP = 512;

    private static final Set<Item> WITCH_BRIBE_REAGENTS = Set.of(
            Items.FERMENTED_SPIDER_EYE,
            Items.NETHER_WART,
            Items.GLOWSTONE_DUST,
            Items.SPIDER_EYE,
            Items.PHANTOM_MEMBRANE,
            Items.RABBIT_FOOT,
            Items.BLAZE_POWDER,
            Items.GHAST_TEAR
    );

    private static final Set<Item> WITCH_HOLD_OFFERINGS = Set.of(
            Items.POTION,
            Items.FERMENTED_SPIDER_EYE,
            Items.NETHER_WART,
            Items.GLOWSTONE_DUST,
            Items.SPIDER_EYE,
            Items.PHANTOM_MEMBRANE,
            Items.RABBIT_FOOT,
            Items.GLASS_BOTTLE,
            Items.BLAZE_POWDER,
            Items.GHAST_TEAR
    );

    private MobCompatBehaviorHandler() {
    }

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (event.getEntity().level().isClientSide() || !MobCompatBridge.isEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob)
                || !(event.getNewAboutToBeSetTarget() instanceof ServerPlayer player)) {
            return;
        }
        // Personal retaliation always takes precedence over faction truces.
        if (mob.getLastHurtByMob() == player) {
            return;
        }
        Optional<MobCompatBridge.ProxyCharacterInfo> infoOpt = MobCompatBridge.characterInfo(mob);
        if (infoOpt.isEmpty() || !infoOpt.get().isActiveOutlaw() || infoOpt.get().isSurrenderedOrRetaliating()) {
            return;
        }
        if (isInActiveRaid(mob)) {
            return;
        }
        MobCompatBridge.ProxyCharacterInfo info = infoOpt.get();
        long now = player.level().getGameTime();
        if (info.archetype().isIllagerFamily() && MobCompatBridge.illagerParleyEnabled()) {
            if (MobCompatParleyPolicy.canParley(buildIllagerSignals(player, info, false, now))) {
                event.setNewAboutToBeSetTarget(null);
            }
        } else if (info.archetype().isWitch() && MobCompatBridge.witchBargainEnabled()) {
            if (MobCompatParleyPolicy.canBargain(buildWitchSignals(player, info, false, now))) {
                event.setNewAboutToBeSetTarget(null);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        handleEntityInteract(event, event.getTarget(), event.isCanceled(),
                event::setCancellationResult, event::setCanceled);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        handleEntityInteract(event, event.getTarget(), event.isCanceled(),
                event::setCancellationResult, event::setCanceled);
    }

    private static void handleEntityInteract(PlayerInteractEvent event, Entity target, boolean canceled,
                                             Consumer<InteractionResult> setResult,
                                             Consumer<Boolean> setCanceled) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND || canceled) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !MobCompatBridge.isEnabled()) {
            return;
        }
        if (!MobCompatBridge.isCharacterActor(target)) {
            return;
        }
        Optional<MobCompatBridge.ProxyCharacterInfo> infoOpt = MobCompatBridge.characterInfo(target);
        if (infoOpt.isEmpty() || !infoOpt.get().isActiveOutlaw() || infoOpt.get().isSurrenderedOrRetaliating()) {
            return;
        }
        if (player.isUsingItem() || isCombatOrThrowingItem(player.getMainHandItem())) {
            return;
        }
        long now = player.level().getGameTime();
        if (!claimInteract(player.getUUID(), target.getId(), event.getHand(), now)) {
            return;
        }
        MobCompatBridge.ProxyCharacterInfo info = infoOpt.get();
        boolean illager = info.archetype().isIllagerFamily();
        boolean witch = info.archetype().isWitch();
        if (!illager && !witch) return;
        if (illager && !MobCompatBridge.illagerParleyEnabled()) {
            return;
        }
        if (witch && !MobCompatBridge.witchBargainEnabled()) {
            return;
        }
        Mob proxy = MobCompatBridge.resolveIdentity(target).orElse(null);
        if (proxy == null || !McaCompat.canPlayerInteract(player, proxy)) {
            return;
        }

        MobCompatParleyPolicy.Faction faction = illager
                ? MobCompatParleyPolicy.Faction.ILLAGER
                : MobCompatParleyPolicy.Faction.WITCH;

        if (isInActiveRaid(target)) {
            if (player.isShiftKeyDown()
                    && TRUCES.shouldSendHint(player.getUUID(), faction, now, MobCompatParleyPolicy.HINT_THROTTLE_TICKS)) {
                player.displayClientMessage(Component.translatable(illager
                        ? "mcaquests.mobcompat.parley.raid_active"
                        : "mcaquests.mobcompat.bargain.raid_active"), true);
            }
            return;
        }

        if (TRUCES.isShattered(player.getUUID(), faction, now)) {
            if (player.isShiftKeyDown()) {
                if (TRUCES.shouldSendHint(player.getUUID(), faction, now, MobCompatParleyPolicy.HINT_THROTTLE_TICKS)) {
                    player.displayClientMessage(Component.translatable(illager
                            ? "mcaquests.mobcompat.parley.broken"
                            : "mcaquests.mobcompat.bargain.broken"), true);
                }
                setResult.accept(InteractionResult.FAIL);
                setCanceled.accept(true);
            }
            return;
        }

        boolean qualified = illager
                ? MobCompatParleyPolicy.canParley(buildIllagerSignals(player, info, false, now))
                : MobCompatParleyPolicy.canBargain(buildWitchSignals(player, info, false, now));
        if (qualified) {
            openQuestMenuForActor(player, target, proxy);
            setResult.accept(InteractionResult.SUCCESS);
            setCanceled.accept(true);
            return;
        }

        int duration = MobCompatBridge.parleyDurationTicks();
        if (player.isShiftKeyDown() && tryAcceptBribe(player, faction, now, duration)) {
            pacifyNearbyOutlaws(player, faction);
            if (illager) {
                player.level().playSound(null, player.blockPosition(), SoundEvents.PILLAGER_CELEBRATE,
                        SoundSource.NEUTRAL, 0.9F, 1.0F);
                player.displayClientMessage(Component.translatable("mcaquests.mobcompat.parley.bribed"), true);
            } else {
                player.level().playSound(null, player.blockPosition(), SoundEvents.WITCH_CELEBRATE,
                        SoundSource.NEUTRAL, 0.9F, 1.0F);
                player.level().playSound(null, player.blockPosition(), SoundEvents.BREWING_STAND_BREW,
                        SoundSource.NEUTRAL, 0.8F, 1.1F);
                player.displayClientMessage(Component.translatable("mcaquests.mobcompat.bargain.bribed"), true);
            }
            openQuestMenuForActor(player, target, proxy);
            setResult.accept(InteractionResult.SUCCESS);
            setCanceled.accept(true);
            return;
        }

        if (player.isShiftKeyDown()) {
            if (TRUCES.shouldSendHint(player.getUUID(), faction, now, MobCompatParleyPolicy.HINT_THROTTLE_TICKS)) {
                player.displayClientMessage(Component.translatable(illager
                        ? "mcaquests.mobcompat.parley.hint"
                        : "mcaquests.mobcompat.bargain.hint"), true);
            }
            setResult.accept(InteractionResult.SUCCESS);
            setCanceled.accept(true);
        }
    }

    static synchronized boolean claimInteract(UUID playerId, int entityId,
                                              InteractionHand hand, long gameTime) {
        RECENT_INTERACTS.values().removeIf(tick -> gameTime - tick > 1L || gameTime < tick);
        if (RECENT_INTERACTS.size() >= INTERACT_DEDUP_CAP) {
            RECENT_INTERACTS.clear();
        }
        InteractDedupKey key = new InteractDedupKey(playerId, entityId, hand);
        Long previous = RECENT_INTERACTS.get(key);
        if (previous != null && previous == gameTime) {
            return false;
        }
        RECENT_INTERACTS.put(key, gameTime);
        return true;
    }

    static synchronized void forgetInteractPlayer(UUID playerId) {
        RECENT_INTERACTS.keySet().removeIf(k -> k.playerId().equals(playerId));
    }

    static synchronized void clearInteractDedup() {
        RECENT_INTERACTS.clear();
    }

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent.Post event) {
        if (event.getEntity().level().isClientSide() || !MobCompatBridge.isEnabled()) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)) {
            return;
        }
        Optional<MobCompatBridge.ProxyCharacterInfo> infoOpt = MobCompatBridge.characterInfo(event.getEntity());
        if (infoOpt.isEmpty() || !infoOpt.get().isActiveOutlaw()) {
            return;
        }
        if (!infoOpt.get().archetype().isOutlaw()) return;
        MobCompatParleyPolicy.Faction faction = infoOpt.get().archetype().isIllagerFamily()
                ? MobCompatParleyPolicy.Faction.ILLAGER
                : MobCompatParleyPolicy.Faction.WITCH;
        long now = attacker.level().getGameTime();
        TRUCES.shatter(attacker.getUUID(), faction, now, MobCompatBridge.parleyDurationTicks());
    }

    @SubscribeEvent
    public static void onQuestCompleted(QuestCompletedEvent event) {
        if (event.getVillager() == null || event.getPlayer().level().isClientSide() || !MobCompatBridge.isEnabled()) {
            return;
        }
        Optional<MobCompatBridge.ProxyCharacterInfo> infoOpt = MobCompatBridge.characterInfo(event.getVillager());
        if (infoOpt.isEmpty()) {
            return;
        }
        MobCompatBridge.ProxyCharacterInfo info = infoOpt.get();
        if (info.redeemed()) {
            event.getPlayer().level().playSound(null, event.getPlayer().blockPosition(),
                    SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.05F);
            return;
        }
        if (!info.isActiveOutlaw()) {
            return;
        }
        MobCompatArchetype arch = info.archetype();
        if (arch.isIllagerFamily()) {
            event.getPlayer().level().playSound(null, event.getPlayer().blockPosition(),
                    SoundEvents.PILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.85F, 1.0F);
        } else if (arch.isWitch()) {
            event.getPlayer().level().playSound(null, event.getPlayer().blockPosition(),
                    SoundEvents.WITCH_CELEBRATE, SoundSource.NEUTRAL, 0.85F, 1.0F);
            event.getPlayer().level().playSound(null, event.getPlayer().blockPosition(),
                    SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.7F, 1.1F);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            forgetInteractPlayer(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TRUCES.clear();
        clearInteractDedup();
    }

    /** Used by diagnostics command to inspect whether {@code player} currently qualifies with {@code entity}. */
    public static boolean qualifiesForDiplomaticContact(ServerPlayer player, Entity entity) {
        Optional<MobCompatBridge.ProxyCharacterInfo> infoOpt = MobCompatBridge.characterInfo(entity);
        if (infoOpt.isEmpty()) {
            return false;
        }
        MobCompatBridge.ProxyCharacterInfo info = infoOpt.get();
        if (!info.isActiveOutlaw()) {
            return !info.isSurrenderedOrRetaliating();
        }
        if (info.isSurrenderedOrRetaliating()) {
            return false;
        }
        boolean inRaid = MobCompatBridge.resolveActor(entity).map(MobCompatBehaviorHandler::isInActiveRaid).orElse(false);
        long now = player.level().getGameTime();
        if (info.archetype().isIllagerFamily()) {
            return MobCompatBridge.illagerParleyEnabled()
                    && MobCompatParleyPolicy.canParley(buildIllagerSignals(player, info, inRaid, now));
        }
        return info.archetype().isWitch() && MobCompatBridge.witchBargainEnabled()
                && MobCompatParleyPolicy.canBargain(buildWitchSignals(player, info, inRaid, now));
    }

    private static void openQuestMenuForActor(ServerPlayer player, Entity actor, Mob proxy) {
        if (actor instanceof Mob mob && mob.getTarget() == player && mob.getLastHurtByMob() != player) {
            mob.setTarget(null);
        }
        QuestManager.open(player, proxy);
    }

    private static boolean tryAcceptBribe(ServerPlayer player,
                                          MobCompatParleyPolicy.Faction faction,
                                          long now,
                                          int durationTicks) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            return false;
        }
        if (faction == MobCompatParleyPolicy.Faction.ILLAGER) {
            if (held.is(Items.EMERALD_BLOCK)) {
                if (!TRUCES.grantTruce(player.getUUID(), faction, now, durationTicks)) {
                    return false;
                }
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                return true;
            }
            if (held.is(Items.EMERALD) && held.getCount() >= MobCompatParleyPolicy.ILLAGER_EMERALD_BRIBE_COUNT) {
                if (!TRUCES.grantTruce(player.getUUID(), faction, now, durationTicks)) {
                    return false;
                }
                if (!player.getAbilities().instabuild) {
                    held.shrink(MobCompatParleyPolicy.ILLAGER_EMERALD_BRIBE_COUNT);
                }
                return true;
            }
            return false;
        }
        if (WITCH_BRIBE_REAGENTS.contains(held.getItem())) {
            if (!TRUCES.grantTruce(player.getUUID(), faction, now, durationTicks)) {
                return false;
            }
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            return true;
        }
        return false;
    }

    private static void pacifyNearbyOutlaws(ServerPlayer player, MobCompatParleyPolicy.Faction faction) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16.0));
        for (Mob mob : nearby) {
            if (isInActiveRaid(mob) || mob.getTarget() != player || mob.getLastHurtByMob() == player) {
                continue;
            }
            Optional<MobCompatArchetype> arch = MobCompatBridge.archetypeOf(mob);
            if (arch.isEmpty()) {
                continue;
            }
            boolean match = faction == MobCompatParleyPolicy.Faction.ILLAGER
                    ? arch.get().isIllagerFamily()
                    : arch.get().isWitch();
            if (match) {
                mob.setTarget(null);
            }
        }
    }

    private static MobCompatParleyPolicy.IllagerSignals buildIllagerSignals(ServerPlayer player,
                                                                           MobCompatBridge.ProxyCharacterInfo info,
                                                                           boolean inRaid,
                                                                           long now) {
        boolean shattered = TRUCES.isShattered(player.getUUID(), MobCompatParleyPolicy.Faction.ILLAGER, now);
        boolean banner = hasOminousBanner(player);
        boolean badOmen = player.hasEffect(MobEffects.BAD_OMEN);
        boolean crimeOutlaw = isCrimeOutlawOrWanted(player);
        boolean activeQuest = hasActiveQuestFor(player, info, MobCompatParleyPolicy.Faction.ILLAGER);
        boolean pact = QuestCapabilities.get(player)
                .map(data -> data.hasKnowledgeFlag(MobCompatParleyPolicy.ILLAGER_PACT_FLAG))
                .orElse(false);
        boolean bribeTruce = TRUCES.isTruceActive(player.getUUID(), MobCompatParleyPolicy.Faction.ILLAGER, now);
        return new MobCompatParleyPolicy.IllagerSignals(
                inRaid, shattered, banner, badOmen, crimeOutlaw, activeQuest, pact, bribeTruce);
    }

    private static MobCompatParleyPolicy.WitchSignals buildWitchSignals(ServerPlayer player,
                                                                       MobCompatBridge.ProxyCharacterInfo info,
                                                                       boolean inRaid,
                                                                       long now) {
        boolean shattered = TRUCES.isShattered(player.getUUID(), MobCompatParleyPolicy.Faction.WITCH, now);
        boolean holdingReagent = isHoldingWitchOffering(player);
        boolean tamedCat = hasTamedCatNearby(player);
        boolean activeQuest = hasActiveQuestFor(player, info, MobCompatParleyPolicy.Faction.WITCH);
        boolean accord = QuestCapabilities.get(player)
                .map(data -> data.hasKnowledgeFlag(MobCompatParleyPolicy.WITCH_ACCORD_FLAG))
                .orElse(false);
        boolean bribeTruce = TRUCES.isTruceActive(player.getUUID(), MobCompatParleyPolicy.Faction.WITCH, now);
        return new MobCompatParleyPolicy.WitchSignals(
                inRaid, shattered, holdingReagent, tamedCat, activeQuest, accord, bribeTruce);
    }

    private static boolean hasOminousBanner(ServerPlayer player) {
        ItemStack banner = Raid.getLeaderBannerInstance(player.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN));
        return ItemStack.isSameItemSameComponents(player.getItemBySlot(EquipmentSlot.HEAD), banner)
                || ItemStack.isSameItemSameComponents(player.getMainHandItem(), banner)
                || ItemStack.isSameItemSameComponents(player.getOffhandItem(), banner);
    }

    private static boolean isHoldingWitchOffering(ServerPlayer player) {
        return WITCH_HOLD_OFFERINGS.contains(player.getMainHandItem().getItem())
                || WITCH_HOLD_OFFERINGS.contains(player.getOffhandItem().getItem());
    }

    private static boolean hasTamedCatNearby(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        return !level.getEntitiesOfClass(Cat.class, player.getBoundingBox().inflate(12.0),
                cat -> cat.isAlive() && cat.isTame() && cat.isOwnedBy(player)).isEmpty();
    }

    private static boolean isCrimeOutlawOrWanted(ServerPlayer player) {
        return CrimeBridge.queries().map(q -> {
            try {
                return q.isWanted(player) || q.band(player).filter("outlaw"::equalsIgnoreCase).isPresent();
            } catch (Throwable ignored) {
                return false;
            }
        }).orElse(false);
    }

    private static boolean hasActiveQuestFor(ServerPlayer player,
                                             MobCompatBridge.ProxyCharacterInfo targetInfo,
                                             MobCompatParleyPolicy.Faction faction) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || data.active().isEmpty()) {
            return false;
        }
        for (ActiveQuest active : data.active()) {
            QuestDefinition def = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (def == null || !MobCompatCharacterCondition.isMobCompatTargeted(def)) {
                continue;
            }
            QuestCondition cond = def.effectiveConditions().orElse(null);
            if (MobCompatCharacterCondition.matchesCharacterConditions(cond, targetInfo)) {
                return true;
            }
            if (faction == MobCompatParleyPolicy.Faction.ILLAGER) {
                if (matchesFactionArchetypes(cond, List.of(
                        MobCompatArchetype.PILLAGER,
                        MobCompatArchetype.ILLAGER_WARRIOR,
                        MobCompatArchetype.ILLAGER_CASTER,
                        MobCompatArchetype.ILLAGER_ARTIFICER))) {
                    return true;
                }
            } else if (matchesFactionArchetypes(cond, List.of(MobCompatArchetype.WITCH))) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesFactionArchetypes(QuestCondition cond, List<MobCompatArchetype> archetypes) {
        for (MobCompatArchetype arch : archetypes) {
            MobCompatBridge.ProxyCharacterInfo sample = new MobCompatBridge.ProxyCharacterInfo(
                    null, null, null, "", "", "hostile", "active",
                    false, false, false, true, arch.id(), arch);
            if (MobCompatCharacterCondition.matchesCharacterConditions(cond, sample)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isInActiveRaid(Entity entity) {
        return entity instanceof Raider raider && raider.hasActiveRaid();
    }

    private static boolean isCombatOrThrowingItem(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof ShieldItem
                || item instanceof ProjectileWeaponItem
                || item instanceof TridentItem
                || item instanceof ThrowablePotionItem;
    }
}
