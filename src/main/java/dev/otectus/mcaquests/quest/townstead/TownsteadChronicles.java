package dev.otectus.mcaquests.quest.townstead;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.McaQuestsApi;
import dev.otectus.mcaquests.api.QuestCompletionReceipt;
import dev.otectus.mcaquests.api.event.ProjectEvent;
import dev.otectus.mcaquests.api.event.QuestCompletionReceiptReadyEvent;
import dev.otectus.mcaquests.api.event.SituationResolvedEvent;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadChronicleOutcome;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Records selected MCA: Quests outcomes in Townstead's Chronicles (1.8.2): a village's own history of what
 * happened there, told back by its villagers.
 *
 * <h2>Ownership</h2>
 *
 * <p>Townstead owns the story -- its templates decide the headline, who witnessed it and how often one player may
 * make the news. MCA: Quests owns the fact and everything paid for it: nothing is ever granted from a story, and a
 * story is written only after the completion it tells of has crossed MCA: Quests' own durability fence.
 *
 * <h2>Quest completions come from completion receipts</h2>
 *
 * <p>The recorder is an ordinary consumer of the public receipt API ({@link McaQuestsApi#readCompletionReceipts},
 * {@link McaQuestsApi#acknowledgeCompletionReceipt}) under its own id, so it sees exactly the completions that
 * reached a player's save, scoped by the receipt's provider epoch and id. It subscribes when a player logs in and
 * keeps its lease by polling, so it observes completions from then on; it never backfills history from before it
 * subscribed. It never delays a reward: it runs after the receipt is durable, on a later tick.
 *
 * <h2>Best effort, said plainly</h2>
 *
 * <p>Townstead's {@code emit} has no idempotency key, and an empty answer can mean "no template wrote a story"
 * even though the moment was counted. So each receipt is offered to Townstead once and then acknowledged, whatever
 * the answer: a crash between the two could at worst write one story twice or not at all, and no story is retried.
 * That is a narrative record, not an exactly-once one; exactly-once would need an {@code emitOnce} contract
 * Townstead does not publish.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class TownsteadChronicles {

    /** The receipt consumer this recorder reads as. */
    public static final ResourceLocation CONSUMER = new ResourceLocation(McaQuests.MOD_ID, "townstead_chronicles");

    /** Polls each online player at least this often, well inside the receipt lease. */
    private static final int POLL_TICKS = 1200;
    /** Receipts drained per player per pass. */
    private static final int BATCH = 16;

    private TownsteadChronicles() {
    }

    /** True when stories can be recorded in this world right now. */
    public static boolean recording() {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        return McaQuestsConfig.COMMON.townsteadEnabled.get()
                && McaQuestsConfig.COMMON.townsteadRecordChronicles.get()
                && bridge.isAvailable() && bridge.has(TownsteadCapability.RECORD_CHRONICLES)
                && TownsteadFeatureAvailability.systemEnabled(TownsteadFeatureAvailability.CHRONICLES);
    }

    // --- quest completions, from receipts --------------------------------------------------------

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && recording()) {
            drain(player);
        }
    }

    /** A wake-up only: the receipt API is the source, so a missed event costs nothing but a minute. */
    @SubscribeEvent
    public static void onReceiptReady(QuestCompletionReceiptReadyEvent event) {
        ServerPlayer player = event.getPlayer();
        MinecraftServer server = player.getServer();
        if (server != null && recording()) {
            // Never inside the turn-in itself: the next tick, after every reward has been paid.
            server.execute(() -> drain(player));
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % POLL_TICKS != 0 || !recording()) {
            return;
        }
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            drain(player);
        }
    }

    /** Reads this player's waiting receipts, offers each to Townstead once, and acknowledges it. */
    static void drain(ServerPlayer player) {
        if (player.hasDisconnected()) {
            return;
        }
        List<QuestCompletionReceipt> receipts;
        try {
            receipts = McaQuestsApi.readCompletionReceipts(player, CONSUMER, BATCH);
        } catch (RuntimeException failure) {
            McaQuests.LOGGER.debug("[MCA: Quests] Could not read completion receipts for chronicles: {}", failure.toString());
            return;
        }
        for (QuestCompletionReceipt receipt : receipts) {
            recordQuest(player, receipt);
            McaQuestsApi.acknowledgeCompletionReceipt(player, CONSUMER, receipt.providerEpoch(), receipt.receiptId());
        }
    }

    private static void recordQuest(ServerPlayer player, QuestCompletionReceipt receipt) {
        Optional<QuestDefinition> def = QuestDefinitions.resolve(receipt.questId());
        Optional<TownsteadChroniclePolicy> policy = TownsteadChroniclePolicy.select(
                TownsteadChroniclePolicy.Outcome.QUEST_COMPLETED, receipt.questId(), def.flatMap(QuestDefinition::category));
        if (policy.isEmpty()) {
            return;
        }
        ServerLevel level = levelOf(player.getServer(), receipt.acceptedDimension());
        Entity giver = level == null ? null : level.getEntity(receipt.giverId());
        Map<String, String> params = new HashMap<>();
        dev.otectus.mcaquests.quest.template.PlaceholderResolver resolver =
                dev.otectus.mcaquests.quest.template.PlaceholderResolver.forPlayer(player);
        params.put("quest", def.map(d -> d.title(resolver).getString()).orElse(receipt.questId().toString()));
        record(player.serverLevel(), player, giver instanceof LivingEntity living ? living : null, policy.get(), params);
    }

    // --- project completions and situation resolutions ---------------------------------------------

    @SubscribeEvent
    public static void onProjectCompleted(ProjectEvent.Completed event) {
        if (!recording()) {
            return;
        }
        Optional<TownsteadChroniclePolicy> policy = TownsteadChroniclePolicy.select(
                TownsteadChroniclePolicy.Outcome.PROJECT_COMPLETED, event.state().projectId(), Optional.empty());
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (policy.isEmpty() || server == null) {
            return;
        }
        // The story is the village's; it is told through a participant who is here to be its actor.
        ServerPlayer actor = firstOnline(server, event.state().participants());
        if (actor == null) {
            return;
        }
        ServerLevel level = levelOf(server, event.state().anchorDimension());
        Entity sponsor = level == null ? null : event.state().sponsors().stream().map(level::getEntity)
                .filter(e -> e instanceof LivingEntity).findFirst().orElse(null);
        Map<String, String> params = new HashMap<>();
        params.put("project", event.definition().displayTitle().getString());
        server.execute(() -> record(actor.serverLevel(), actor, (LivingEntity) sponsor, policy.get(), params));
    }

    @SubscribeEvent
    public static void onSituationResolved(SituationResolvedEvent event) {
        if (!recording() || event.getResolution() != SituationResolvedEvent.Resolution.SUCCESS
                || event.getResolvingPlayer() == null) {
            return;
        }
        Optional<TownsteadChroniclePolicy> policy = TownsteadChroniclePolicy.select(
                TownsteadChroniclePolicy.Outcome.SITUATION_RESOLVED, event.getDefinitionId(), Optional.empty());
        if (policy.isEmpty()) {
            return;
        }
        ServerPlayer actor = event.getResolvingPlayer();
        Map<String, String> params = new HashMap<>();
        params.put("situation", event.getDefinitionId().getPath().replace('_', ' '));
        MinecraftServer server = actor.getServer();
        if (server != null) {
            server.execute(() -> record(actor.serverLevel(), actor, null, policy.get(), params));
        }
    }

    // --- plumbing --------------------------------------------------------------------------------

    private static void record(ServerLevel level, LivingEntity actor, @Nullable LivingEntity other,
                               TownsteadChroniclePolicy policy, Map<String, String> params) {
        if (!recording()) {
            return;
        }
        TownsteadChronicleOutcome outcome = TownsteadBridge.Holder.get().recordChronicle(level, actor, other,
                policy.trigger(), policy.magnitude(), params);
        McaQuests.LOGGER.debug("[MCA: Quests] Chronicle {} for {}: {}", policy.trigger(), actor.getName().getString(),
                outcome);
    }

    @Nullable
    private static ServerLevel levelOf(@Nullable MinecraftServer server, @Nullable ResourceLocation dimension) {
        return server == null || dimension == null ? null
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    @Nullable
    private static ServerPlayer firstOnline(MinecraftServer server, java.util.Set<UUID> players) {
        for (UUID uuid : players) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                return player;
            }
        }
        return null;
    }
}
