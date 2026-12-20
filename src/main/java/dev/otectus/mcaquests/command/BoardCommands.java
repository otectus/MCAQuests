package dev.otectus.mcaquests.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaquests.block.NoticeBoardBlockEntity;
import dev.otectus.mcaquests.compat.KingdomIntegration;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.capitals.CapitalsCompat;
import dev.otectus.mcaquests.narrative.civic.CouncilProposalSavedData;
import dev.otectus.mcaquests.narrative.civic.GovernanceAuthorityResolver;
import dev.otectus.mcaquests.narrative.commerce.ShopCounterService;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.economy.SettlementRegistrySavedData;
import dev.otectus.mcaquests.narrative.economy.SpotDeliveryBridge;
import dev.otectus.mcaquests.narrative.economy.VillageEconomy;
import dev.otectus.mcaquests.narrative.fieldwork.FieldworkDiscoverySavedData;
import dev.otectus.mcaquests.narrative.fieldwork.PublicationChoice;
import dev.otectus.mcaquests.narrative.guild.WorkshopCircleService;
import dev.otectus.mcaquests.narrative.justice.ProofExonerationService;
import dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import dev.otectus.mcaquests.narrative.social.*;
import dev.otectus.mcaquests.narrative.succession.*;
import dev.otectus.mcaquests.narrative.traditions.TraditionsFestivalService;
import dev.otectus.mcaquests.quest.reward.CurrencyReward;
import dev.otectus.mcaquests.quest.reward.ItemRewardDelivery;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** All inputs refer to the last physical board read here. Recheck distance, identity and stock on use. */
final class BoardCommands {
    private BoardCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> board() {
        var root = Commands.literal("board").executes(c -> message(c.getSource().getPlayerOrException(), "help"));
        for (String action : List.of("reserve", "deliver", "deposit", "collect", "withdraw", "survey",
                "publish", "propose", "vote", "meal", "letters", "proof", "approve", "retire", "investigate")) {
            var command = Commands.literal(action);
            if (List.of("approve", "retire", "investigate").contains(action)) {
                command.requires(source -> source.hasPermission(2));
            }
            root.then(command.executes(c -> run(c.getSource().getPlayerOrException(), action)));
        }
        return root;
    }

    private static int message(ServerPlayer player, String id, Object... args) {
        player.sendSystemMessage(Component.translatable("mcaquests.board." + id, args));
        return "unavailable".equals(id) || "nearby".equals(id) ? 0 : 1;
    }

    private static int run(ServerPlayer player, String action) {
        var level = player.serverLevel();
        var server = level.getServer();
        var data = player.getPersistentData();
        var pos = BlockPos.of(data.getLong("mcaquests:board_pos"));
        if (!data.contains("mcaquests:board_pos") || !pos.closerToCenterThan(player.position(), 6.0)
                || !level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof NoticeBoardBlockEntity board)
                || board.boardMode() != NoticeBoardBlockEntity.BoardMode.LIVE_LOCAL
                || !board.settlementKey().equals(data.getString("mcaquests:board_key"))) return message(player, "nearby");
        String key = board.settlementKey();
        var registry = SettlementRegistrySavedData.get(server);
        var ref = registry.resolve(key).orElse(null);
        if (ref == null || !ref.dimension().equals(level.dimension().location()) || ref.localVillageId().isEmpty()
                || player.isSpectator() || !player.isAlive()) return message(player, "unavailable");
        var ledger = OrderSettlementLedger.get(server);
        var held = player.getMainHandItem();
        var id = player.getUUID();
        long now = level.getGameTime();
        long day = BusinessClockSavedData.get(server).currentBusinessDay();
        var sim = RegionalSimulationEngine.get(server);
        var shops = ShopCounterService.get(server);
        String counter = VillageEconomy.counterId(key, id);
        var order = ledger.orderByCause("pantry:" + key).orElse(null);
        switch (action) {
            case "reserve", "deliver" -> {
                if (order == null || !order.orderId().equals(data.getString("mcaquests:board_order"))) break;
                VillageEconomy.observe(level, pos, key);
                if (!order.isOpen() || order.availableForPlayer(id) < 1 || !VillageEconomy.currencyAvailable()) break;
                if ("deliver".equals(action)) {
                    if (!held.is(Items.BREAD)) break;
                    return SpotDeliveryBridge.deliver(player, order, key, held).isPresent() ? 1 : 0;
                }
                if (order.reservedShares().containsKey(id) || day >= order.expiresBusinessDay()) break;
                var response = ledger.reserveShare(id, order.orderId(), Math.min(3, order.unreservedAvailableUnits()),
                        data.getInt("McaQuestsBoardRevision"), now + 6000);
                if (response.reserved()) return message(player, "reserved", response.reservedOrAvailableUnits());
            }
            case "deposit" -> {
                if (!held.is(Items.BREAD) || !held.getComponentsPatch().isEmpty() || !VillageEconomy.currencyAvailable()) break;
                int taken = shops.deposit(counter, id, ref.dimension(), pos, held.getCount());
                if (taken <= 0) break;
                held.shrink(taken);
                player.getInventory().setChanged();
                return message(player, "deposited", taken);
            }
            case "withdraw" -> {
                if (sim.hasShipment(counter)) break;
                var shop = shops.counter(counter).orElse(null);
                if (shop == null || !shop.ownerId().equals(id)) break;
                int units = shops.withdrawStockFromContainer(counter, ref.dimension(), shop.stockContainerPos(), 64);
                if (units <= 0) break;
                ItemRewardDelivery.grant(player, Items.BREAD, units);
                return message(player, "withdrawn", units);
            }
            case "collect" -> {
                if (!VillageEconomy.currencyAvailable()) break;
                int coins = shops.collect(counter, id);
                if (coins <= 0) break;
                CurrencyReward.payoutConfiguredCurrency(player, coins);
                return message(player, "paid", coins);
            }
            case "survey" -> {
                data.putString("mcaquests:route_start", key);
                return message(player, "survey");
            }
            case "publish", "propose", "vote", "approve" -> {
                var start = registry.resolve(data.getString("mcaquests:route_start")).orElse(null);
                if (start == null || start.canonicalId().equals(key) || start.anchorPos() == null
                        || !start.dimension().equals(ref.dimension()) || start.localVillageId().isEmpty()) break;
                String from = start.canonicalId();
                String route = from.compareTo(key) < 0 ? from + ">" + key : key + ">" + from;
                long ticks = Math.max(1200L, Math.round(Math.sqrt(pos.distSqr(start.anchorPos())) * 6));
                if ("publish".equals(action)) {
                    if (FieldworkDiscoverySavedData.get(server).claimUniqueDiscovery(server, route, id,
                            "board_survey", PublicationChoice.PUBLIC, from, key, ticks, now).isEmpty()) break;
                    QuestCapabilities.get(player).ifPresent(profile ->
                            dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry.unlockVerb(profile,
                                    dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry.InteractionVerb.SURVEY));
                    return message(player, "route", ticks);
                }
                var council = CouncilProposalSavedData.get(server);
                var proposal = council.proposal(route).orElse(null);
                if ("propose".equals(action)) {
                    if (proposal != null || FieldworkDiscoverySavedData.get(server).discovery(route).isEmpty()) break;
                    var capital = CapitalsCompat.bridge().capitalForVillage(level, ref.localVillageId().getAsInt());
                    Optional<dev.otectus.mcaquests.state.KingdomBindingSnapshot> kingdom = KingdomIntegration.available()
                            ? KingdomIntegration.capture("menu", Optional.empty(), player, player) : Optional.empty();
                    var authority = GovernanceAuthorityResolver.resolve(capital.isPresent(), capital.isPresent(),
                            capital.map(c -> c.capitalId().toString()).orElse(null), kingdom.isPresent(), capital.isPresent(),
                            kingdom.map(k -> k.settlementId().toString()).orElse(null), key);
                    proposal = council.submitCompetingProposal(route, authority.governanceScopeId() + "/" + route,
                            key, "mcaquests.board.road", from, key, ticks / 2, now);
                }
                if (proposal == null || !key.equals(proposal.settlementId())
                        || proposal.status() != CouncilProposalSavedData.ProposalStatus.OPEN) break;
                if ("approve".equals(action)) {
                    if (proposal.votesFor() < 1 || council.adoptWinningProposal(proposal.docketId(), route, now).isEmpty()
                            || !council.completeInfrastructureProposal(server, route, id, now)) break;
                    return message(player, "route", proposal.completedTravelTicks());
                }
                if (!council.voteOnce(route, id, now)) break;
                return message(player, "votes", proposal.votesFor());
            }
            case "meal" -> {
                return meal(player, pos, key, ref.localVillageId().getAsInt(), day);
            }
            case "letters" -> {
                var inbox = CorrespondenceSavedData.get(server);
                var letters = inbox.lettersFor(id).stream().filter(l -> l.deliveryTick() <= now).toList();
                for (var letter : letters.subList(Math.max(0, letters.size() - 5), letters.size())) {
                    inbox.openLetter(letter.letterId(), "mcaquests.board.help");
                    message(player, "letter", letter.senderName(), letter.writtenBusinessDay(),
                            Component.translatable(letter.originalText()));
                }
                if (!letters.isEmpty()) return 1;
            }
            case "retire" -> {
                if (order == null || !order.isOpen() || order.primaryReceiverId() == null || order.deputyReceiverId() == null) break;
                var retiree = order.primaryReceiverId();
                var pupil = order.deputyReceiverId();
                var retirement = NpcRetirementService.get(server);
                if (retirement.forEstablishment(key).isPresent()) break;
                var transfer = WorkshopLeaseTransfer.transferLease(WorkshopCircleService.get(server), key, "pantry", retiree, pupil);
                retirement.executePeacefulRetirement(key, retiree, order.primaryReceiverName(), pupil,
                        order.deputyReceiverName(), "pantry", transfer.circleRankOfRecipient(), day);
                PublicOfficeTransfer.transferOffice(ledger, "pantry", retiree, pupil);
                order.setReceiversWithNames(pupil, order.deputyReceiverName(), null, "");
                ledger.setDirty();
                PupilSkillsTransfer.passTechniquesToPupil(server, retiree, pupil, List.of("baking"), now);
                return message(player, "successor", order.primaryReceiverName());
            }
            case "investigate", "proof" -> {
                if (order == null && "investigate".equals(action)) break;
                var justice = ProofExonerationService.get(server);
                var pending = justice.allCases().stream().filter(c -> key.equals(c.jurisdictionId())
                        && !c.stage().isClosed() && c.accusedUuid() == null
                        && ledger.receiptsForOrder(c.relatedOrderId()).stream()
                        .anyMatch(r -> id.toString().equals(r.actorId()) && r.quantity() > 0)).findFirst();
                if ("investigate".equals(action)) {
                    if (justice.allCases().stream().anyMatch(c -> c.relatedOrderId().equals(order.orderId()))) break;
                    justice.openUnwitnessedInvestigation(order.orderId(), key);
                    return message(player, "investigation");
                }
                if (pending.isEmpty()) break;
                var evidence = ledger.receiptsForOrder(pending.get().relatedOrderId()).stream()
                        .filter(r -> r.actorId().equals(id.toString()) && r.quantity() > 0).findFirst().orElse(null);
                if (evidence == null) break;
                var route = sim.neighborsOf(key).stream().findFirst().orElse(null);
                if (justice.presentReceiptProof(server, pending.get().caseId(), evidence, 0,
                        route == null ? key : route.toSettlement(), route == null ? 100 : route.baseTravelTicks(), now)
                        .payoutFiredOnce()) return message(player, "cleared");
            }
        }
        return message(player, "unavailable");
    }

    private static int meal(ServerPlayer player, BlockPos pos, String key, int village, long day) {
        var server = player.serverLevel().getServer();
        var clock = BusinessClockSavedData.get(server);
        var sim = RegionalSimulationEngine.get(server);
        long period = clock.processedBusinessPeriods();
        int stock = sim.coalesceSettlementPeriod(key, period);
        if (stock < 3 || player.getPersistentData().getLong("mcaquests:meal") >= day) return message(player, "unavailable");
        var residents = VillageEconomy.residents(player.serverLevel(), pos, village);
        var candidates = residents.stream().map(npc -> {
            int hearts = McaCompat.getHearts(player, npc);
            return new InvitationSelector.Candidate(npc.getUUID(), InvitationKind.SHARED_MEAL, hearts, 0, 0, hearts >= 50);
        }).toList();
        var ranked = InvitationSelector.rankCandidates(QuestCapabilities.get(player).orElse(null), candidates, day);
        if (ranked.isEmpty()) return message(player, "unavailable");
        var host = residents.stream().filter(n -> n.getUUID().equals(ranked.get(0).npcUuid())).findFirst().orElseThrow();
        var activity = new SharedActivityService().schedule(InvitationKind.SHARED_MEAL, host.getUUID(), player.getUUID(), day);
        var gathering = TraditionsFestivalService.get(server).holdLongTableGathering(key, stock, 1, 2, false);
        sim.upsertQuietSettlement(key, stock - gathering.drawFromStorehouse(), 0, 1, period);
        player.getPersistentData().putLong("mcaquests:meal", day);
        if (activity.completeEncounterOnce()) McaCompat.addHearts(player, host, 1);
        CorrespondenceSavedData.get(server).addLetter(new LetterRecord(activity.sessionId(), host.getUUID(),
                host.getName().getString(), player.getUUID(), day, key, player.level().getGameTime(), "mcaquests.board.meal",
                "mcaquests.board.thanks", "", "", List.of(), ""));
        return message(player, "meal", host.getName(), gathering.drawFromStorehouse());
    }
}
