package dev.otectus.mcaquests.quest.delivery;

import dev.otectus.mcaquests.narrative.graph.QuestGraphEngine;
import dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData;
import dev.otectus.mcaquests.narrative.profession.ItemQualityRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.objective.CraftCommissionObjective;
import dev.otectus.mcaquests.quest.objective.InstallAtSiteObjective;
import dev.otectus.mcaquests.quest.objective.InventoryTransfer;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ProfessionCommissionObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Unified, exact, single-transaction settlement planner for all consuming objective rows
 * ({@link ItemDeliveryObjective}, {@link CraftCommissionObjective}, {@link ProfessionCommissionObjective})
 * and owed non-inventory site effects ({@link InstallAtSiteObjective}) (HIGH-07 / T1.5).
 *
 * <p>Shared between readiness ({@code QuestManager.isComplete}) and final turn-in
 * ({@code QuestManager.completeQuest}) so preview and commit always agree on owed indices, slot policy,
 * overlapping predicates, heirloom artifact uniqueness, destination capacity, and already-settled units.
 */
public final class ObjectiveSettlementPlan {

    public enum RowKind {
        ITEM_DELIVERY,
        CRAFT_COMMISSION,
        PROFESSION_COMMISSION
    }

    /** One consuming objective's net outstanding demand for a single settlement. */
    public record RowDemand(
            int index,
            RowKind kind,
            QuestObjective objective,
            int units,
            Predicate<ItemStack> matcher,
            @Nullable Item coinItem,
            boolean allowPurse,
            boolean uniqueHeirloomArtifact,
            boolean specificItem,
            boolean preferPlain,
            @Nullable Container destination,
            IntSet allowedSlots,
            Function<ItemStack, UUID> artifactUuidExtractor) {
    }

    /** Exact physical slot slice allocated to a demand. */
    public record SlotTake(int slot, int count) {
    }

    /** Verified charge produced by planning one consuming row. */
    public record RowCharge(
            int index,
            RowKind kind,
            QuestObjective objective,
            int units,
            List<ItemStack> capturedStacks) {
    }

    /** Result of solving overlapping slot allocation across all consuming demands. */
    public record AllocationResult(
            boolean ok,
            Map<Integer, List<SlotTake>> slotTakes,
            Map<Integer, Integer> purseTakes) {

        static AllocationResult failed() {
            return new AllocationResult(false, Map.of(), Map.of());
        }
    }

    private final List<Integer> owedIndices;
    @Nullable
    private final InventoryTransfer.Plan plan;
    private final List<RowCharge> charges;
    @Nullable
    private final ItemDeliveryObjective refusedDestination;
    @Nullable
    private final BooleanSupplier commitRevalidator;
    private boolean revalidationRefused;

    private ObjectiveSettlementPlan(List<Integer> owedIndices,
                                    @Nullable InventoryTransfer.Plan plan,
                                    List<RowCharge> charges,
                                    @Nullable ItemDeliveryObjective refusedDestination,
                                    @Nullable BooleanSupplier commitRevalidator) {
        this.owedIndices = List.copyOf(owedIndices);
        this.plan = plan;
        this.charges = List.copyOf(charges);
        this.refusedDestination = refusedDestination;
        this.commitRevalidator = commitRevalidator;
    }

    public static ObjectiveSettlementPlan refused(List<Integer> owedIndices,
                                                  @Nullable ItemDeliveryObjective refusedDestination) {
        return new ObjectiveSettlementPlan(owedIndices, null, List.of(), refusedDestination, null);
    }

    public List<Integer> owedIndices() {
        return owedIndices;
    }

    public boolean isPlanned() {
        return plan != null;
    }

    public List<RowCharge> charges() {
        return charges;
    }

    @Nullable
    public ItemDeliveryObjective refusedDestination() {
        return refusedDestination;
    }

    public int externalDeliveryChargeCount() {
        int count = 0;
        for (RowCharge charge : charges) {
            if (charge.kind() == RowKind.ITEM_DELIVERY && charge.units() > 0) {
                count++;
            }
        }
        return count;
    }

    public boolean commit() {
        if (plan == null) {
            return false;
        }
        if (commitRevalidator != null && !commitRevalidator.getAsBoolean()) {
            revalidationRefused = true;
            return false;
        }
        return plan.commit();
    }

    public InventoryTransfer.Outcome outcome() {
        if (plan == null || revalidationRefused) {
            return InventoryTransfer.Outcome.REFUSED;
        }
        return plan.outcome();
    }

    public String failureDetail() {
        if (revalidationRefused) {
            return "pre-commit state/identity/receiver revalidation failed";
        }
        return plan == null ? "" : plan.failureDetail();
    }

    /**
     * Derives an immutable ordered list of valid objective indices owed for this quest copy.
     * Linear quests owe every objective index in definition order.
     */
    public static List<Integer> owedIndices(ServerPlayer player, QuestDefinition def, @Nullable ActiveQuest active) {
        Set<Integer> raw = QuestGraphEngine.owedObjectiveIndices(player, def, active);
        List<Integer> ordered = new ArrayList<>(raw.size());
        int size = def.objectives().size();
        for (int idx : raw) {
            if (idx >= 0 && idx < size && !ordered.contains(idx)) {
                ordered.add(idx);
            }
        }
        return Collections.unmodifiableList(ordered);
    }

    /**
     * Non-mutating readiness preview using the exact same slot-allocation solver as turn-in,
     * omitting destination container lookup (readiness may be checked away from the recipient).
     */
    public static ObjectiveSettlementPlan planPreview(ServerPlayer player, QuestDefinition def,
                                                      ActiveQuest active, List<Integer> owed) {
        return planInternal(player, def, active, null, owed, false);
    }

    /**
     * Full turn-in settlement plan covering all owed consuming objectives and destination capacity checks.
     */
    public static ObjectiveSettlementPlan planTurnIn(ServerPlayer player, QuestDefinition def,
                                                     ActiveQuest active, @Nullable Entity giver) {
        List<Integer> owed = owedIndices(player, def, active);
        return planInternal(player, def, active, giver, owed, true);
    }

    private static ObjectiveSettlementPlan planInternal(ServerPlayer player, QuestDefinition def,
                                                        ActiveQuest active, @Nullable Entity giver,
                                                        List<Integer> owed, boolean requireDestinations) {
        if (DeliveryService.isInFlight() || InventoryTransfer.isCommitting()) {
            return refused(owed, null);
        }
        if (active.isInstitutional() || active.isExternal()) {
            QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (!active.institutionalShapeMatches(current)) {
                return refused(owed, null);
            }
        } else {
            if (def.institutionalCommission()) {
                return refused(owed, null);
            }
            QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (current != null && !active.institutionalShapeMatches(current)) {
                return refused(owed, null);
            }
        }

        IntSet defaultSlots = InventoryTransfer.defaultSourceSlots(player.getInventory());
        List<QuestObjective> objectives = def.objectives();
        List<RowDemand> demands = new ArrayList<>();
        boolean requiresLiveGiver = false;

        for (int i : owed) {
            if (i < 0 || i >= objectives.size()) {
                continue;
            }
            QuestObjective obj = objectives.get(i);
            if (obj instanceof ItemDeliveryObjective delivery) {
                if (!delivery.consume() && !delivery.destination().isTransfer()) {
                    continue; // proof-only row
                }
                int outstanding = delivery.outstandingUnits(active.progress(i));
                if (outstanding <= 0) {
                    continue; // already credited via earlier deposit
                }
                Container destination = null;
                if (requireDestinations && delivery.destination().isTransfer()) {
                    destination = delivery.destination().resolveContainer(player, giver).orElse(null);
                    if (destination == null) {
                        return refused(owed, delivery);
                    }
                    if (giver != null) {
                        requiresLiveGiver = true;
                    }
                }
                demands.add(new RowDemand(
                        i, RowKind.ITEM_DELIVERY, delivery, outstanding,
                        stack -> stack.is(delivery.item()),
                        delivery.item(), true, false, true, true,
                        destination, defaultSlots, stack -> null));
            } else if (obj instanceof CraftCommissionObjective craft) {
                if (!craft.consume()) {
                    continue; // proof-only commission
                }
                int outstanding = Math.max(0, craft.required() - active.settledUnits(i));
                if (outstanding <= 0) {
                    continue; // already settled before an interrupted turn-in
                }
                demands.add(new RowDemand(
                        i, RowKind.CRAFT_COMMISSION, craft, outstanding,
                        stack -> craft.matchesCandidate(player, stack),
                        null, false, craft.trackAsHeirloom(),
                        craft.target().item().isPresent(), false,
                        null, defaultSlots,
                        stack -> ItemQualityRegistry.inspectProvenance(stack).artifactUuid()));
            } else if (obj instanceof ProfessionCommissionObjective prof) {
                if (!prof.consume()) {
                    continue; // proof-only commission
                }
                int outstanding = Math.max(0, prof.required() - active.settledUnits(i));
                if (outstanding <= 0) {
                    continue; // already settled before an interrupted turn-in
                }
                demands.add(new RowDemand(
                        i, RowKind.PROFESSION_COMMISSION, prof, outstanding,
                        stack -> prof.matchesCandidate(player, stack),
                        null, false, false,
                        prof.target().item().isPresent(), false,
                        null, defaultSlots, stack -> null));
            }
        }

        final boolean checkGiver = requiresLiveGiver;
        final UUID expectedGiverId = giver == null ? null : giver.getUUID();
        BooleanSupplier revalidator = requireDestinations ? () -> {
            if (!player.isAlive() || player.isRemoved()) {
                return false;
            }
            MinecraftServer server = player.getServer();
            if (server == null || !server.isSameThread()) {
                return false;
            }
            PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
            if (data == null || !data.active().contains(active) || active.transactionFault().isPresent()) {
                return false;
            }
            if (checkGiver && (giver == null || !giver.isAlive() || giver.isRemoved()
                    || (expectedGiverId != null && !expectedGiverId.equals(giver.getUUID())))) {
                return false;
            }
            return true;
        } : null;

        ObjectiveSettlementPlan planned = planForDemands(
                player.getInventory(), player, owed, demands, revalidator);
        if (!planned.isPlanned() || !requireDestinations) {
            return planned;
        }

        // Wrap revalidator with heirloom genuineness verification for every captured heirloom stack.
        List<ItemStack> heirloomChecks = new ArrayList<>();
        for (RowCharge charge : planned.charges()) {
            if (charge.kind() == RowKind.CRAFT_COMMISSION
                    && charge.objective() instanceof CraftCommissionObjective craft
                    && craft.trackAsHeirloom()) {
                heirloomChecks.addAll(charge.capturedStacks());
            }
        }
        if (heirloomChecks.isEmpty()) {
            return planned;
        }
        BooleanSupplier fullRevalidator = () -> {
            if (revalidator != null && !revalidator.getAsBoolean()) {
                return false;
            }
            MinecraftServer server = player.getServer();
            if (server == null) {
                return false;
            }
            HeirloomLedgerSavedData heirlooms = HeirloomLedgerSavedData.get(server);
            for (ItemStack stack : heirloomChecks) {
                UUID artifact = ItemQualityRegistry.inspectProvenance(stack).artifactUuid();
                if (artifact != null && !heirlooms.verifyGenuineArtifact(stack, false)) {
                    return false;
                }
            }
            return true;
        };
        return new ObjectiveSettlementPlan(planned.owedIndices, planned.plan, planned.charges,
                planned.refusedDestination, fullRevalidator);
    }

    /**
     * Pure container-level planner shared by production turn-in and unit tests.
     * Tries plain-stock preference for {@code preferPlain} delivery rows first, then falls back to
     * full authorized stock so named/enchanted items are spared whenever ordinary stock covers the batch.
     */
    public static ObjectiveSettlementPlan planForDemands(Container source,
                                                         @Nullable Player purseOwner,
                                                         List<Integer> owedIndices,
                                                         List<RowDemand> demands,
                                                         @Nullable BooleanSupplier commitRevalidator) {
        if (demands.isEmpty()) {
            return new ObjectiveSettlementPlan(owedIndices, new InventoryTransfer.Plan(source, purseOwner),
                    List.of(), null, commitRevalidator);
        }
        boolean anyPreferPlain = demands.stream().anyMatch(RowDemand::preferPlain);
        if (anyPreferPlain) {
            ObjectiveSettlementPlan preferred = tryBuildPlan(source, purseOwner, owedIndices, demands,
                    true, commitRevalidator);
            if (preferred.isPlanned()) {
                return preferred;
            }
        }
        return tryBuildPlan(source, purseOwner, owedIndices, demands, false, commitRevalidator);
    }

    private static ObjectiveSettlementPlan tryBuildPlan(Container source,
                                                        @Nullable Player purseOwner,
                                                        List<Integer> owedIndices,
                                                        List<RowDemand> demands,
                                                        boolean plainOnlyForDeliveries,
                                                        @Nullable BooleanSupplier commitRevalidator) {
        AllocationResult allocation = solveAllocation(source, demands, plainOnlyForDeliveries);
        if (!allocation.ok()) {
            return refused(owedIndices, null);
        }
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source, purseOwner);
        List<RowCharge> charges = new ArrayList<>(demands.size());
        for (RowDemand demand : demands) {
            List<SlotTake> takes = allocation.slotTakes().getOrDefault(demand.index(), List.of());
            List<ItemStack> captured = new ArrayList<>();
            int takenTotal = 0;
            for (SlotTake take : takes) {
                ItemStack sourceStack = source.getItem(take.slot());
                ItemStack copy = sourceStack.copy();
                copy.setCount(take.count());
                captured.add(copy);
                if (!plan.reserveExactSlot(take.slot(), take.count(), demand.destination())) {
                    ItemDeliveryObjective destRefusal = (!plainOnlyForDeliveries
                            && demand.destination() != null
                            && demand.objective() instanceof ItemDeliveryObjective d) ? d : null;
                    return refused(owedIndices, destRefusal);
                }
                takenTotal += take.count();
            }
            int purseUnits = allocation.purseTakes().getOrDefault(demand.index(), 0);
            if (purseUnits > 0) {
                if (!plan.reservePurse(demand.coinItem(), purseUnits, demand.destination())) {
                    ItemDeliveryObjective destRefusal = (!plainOnlyForDeliveries
                            && demand.destination() != null
                            && demand.objective() instanceof ItemDeliveryObjective d) ? d : null;
                    return refused(owedIndices, destRefusal);
                }
                takenTotal += purseUnits;
            }
            if (takenTotal != demand.units()) {
                return refused(owedIndices, null);
            }
            charges.add(new RowCharge(demand.index(), demand.kind(), demand.objective(), demand.units(),
                    List.copyOf(captured)));
        }
        return new ObjectiveSettlementPlan(owedIndices, plan, charges, null, commitRevalidator);
    }

    /**
     * Exact constrained-first + augmenting-path (Edmonds-Karp) slot allocation across overlapping
     * predicates, tags, and heirloom artifact UUIDs.
     */
    public static AllocationResult solveAllocation(Container source, List<RowDemand> demands,
                                                   boolean plainOnlyForDeliveries) {
        if (demands.isEmpty()) {
            return new AllocationResult(true, Map.of(), Map.of());
        }
        int slotCount = source.getContainerSize();
        int demandCount = demands.size();

        // Compute effective allowed slots and candidate unit counts per demand for constrained-first ordering.
        IntSet[] effectiveSlots = new IntSet[demandCount];
        int[] candidateUnits = new int[demandCount];
        for (int d = 0; d < demandCount; d++) {
            RowDemand demand = demands.get(d);
            IntSet slots = new IntOpenHashSet();
            int units = 0;
            for (int s = 0; s < slotCount; s++) {
                if (demand.allowedSlots() != null && !demand.allowedSlots().contains(s)) {
                    continue;
                }
                ItemStack stack = source.getItem(s);
                if (stack.isEmpty() || !demand.matcher().test(stack)) {
                    continue;
                }
                if (plainOnlyForDeliveries && demand.preferPlain() && !InventoryTransfer.isPlain(stack)) {
                    continue;
                }
                if (demand.uniqueHeirloomArtifact() && stack.getCount() != 1) {
                    continue;
                }
                slots.add(s);
                units += stack.getCount();
            }
            effectiveSlots[d] = slots;
            candidateUnits[d] = units;
        }

        Integer[] order = new Integer[demandCount];
        for (int i = 0; i < demandCount; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator
                .comparing((Integer d) -> !demands.get(d).uniqueHeirloomArtifact())
                .thenComparing(d -> demands.get(d).allowPurse())
                .thenComparingInt(d -> candidateUnits[d])
                .thenComparing(d -> !demands.get(d).specificItem())
                .thenComparingInt(d -> demands.get(d).index()));

        // Collect unique heirloom artifact UUIDs across heirloom-demanding slots.
        Map<UUID, Integer> artifactIds = new LinkedHashMap<>();
        @SuppressWarnings("unchecked")
        Map<Integer, UUID>[] slotHeirloomArtifacts = new Map[demandCount];
        for (int k = 0; k < demandCount; k++) {
            int d = order[k];
            RowDemand demand = demands.get(d);
            if (!demand.uniqueHeirloomArtifact()) {
                continue;
            }
            Map<Integer, UUID> map = new HashMap<>();
            effectiveSlots[d].forEach((int s) -> {
                UUID artifact = demand.artifactUuidExtractor().apply(source.getItem(s));
                if (artifact != null) {
                    artifactIds.computeIfAbsent(artifact, ignored -> artifactIds.size());
                    map.put(s, artifact);
                }
            });
            slotHeirloomArtifacts[k] = map;
        }

        int artifactCount = artifactIds.size();
        int sourceNode = 0;
        int demandStart = 1;
        int artifactInStart = demandStart + demandCount;
        int artifactOutStart = artifactInStart + artifactCount;
        int slotStart = artifactOutStart + artifactCount;
        int sinkNode = slotStart + slotCount;
        int nodeCount = sinkNode + 1;

        FlowGraph graph = new FlowGraph(nodeCount);

        // Track edges for extracting exact slot allocations afterward.
        List<EdgeRef>[] directDemandEdges = new List[demandCount];
        List<ArtifactDemandEdge>[] heirloomDemandEdges = new List[demandCount];
        Map<Integer, List<EdgeRef>> artifactOutEdges = new HashMap<>();
        boolean[] artifactOutSlotAdded = new boolean[artifactCount * Math.max(1, slotCount)];

        // Add artifactIn -> artifactOut (cap 1) so each distinct heirloom UUID is claimed at most once globally.
        for (int a = 0; a < artifactCount; a++) {
            graph.addEdge(artifactInStart + a, artifactOutStart + a, 1);
        }

        // Add slot -> SINK edges.
        for (int s = 0; s < slotCount; s++) {
            ItemStack stack = source.getItem(s);
            if (!stack.isEmpty()) {
                graph.addEdge(slotStart + s, sinkNode, stack.getCount());
            }
        }

        // Wire demand -> slot (or demand -> artifactIn -> artifactOut -> slot) edges in ascending slot order.
        for (int k = 0; k < demandCount; k++) {
            int d = order[k];
            RowDemand demand = demands.get(d);
            int dNode = demandStart + k;
            directDemandEdges[k] = new ArrayList<>();
            heirloomDemandEdges[k] = new ArrayList<>();
            Map<Integer, UUID> heirloomMap = slotHeirloomArtifacts[k];
            Set<Integer> linkedArtifactsForDemand = new java.util.HashSet<>();

            for (int s = 0; s < slotCount; s++) {
                if (!effectiveSlots[d].contains(s)) {
                    continue;
                }
                ItemStack stack = source.getItem(s);
                UUID artifact = heirloomMap == null ? null : heirloomMap.get(s);
                if (artifact != null) {
                    int aIdx = artifactIds.get(artifact);
                    if (linkedArtifactsForDemand.add(aIdx)) {
                        FlowGraph.Edge e = graph.addEdge(dNode, artifactInStart + aIdx, 1);
                        heirloomDemandEdges[k].add(new ArtifactDemandEdge(aIdx, e));
                    }
                    int key = aIdx * slotCount + s;
                    if (!artifactOutSlotAdded[key]) {
                        artifactOutSlotAdded[key] = true;
                        FlowGraph.Edge outEdge = graph.addEdge(artifactOutStart + aIdx, slotStart + s, 1);
                        artifactOutEdges.computeIfAbsent(aIdx, ignored -> new ArrayList<>())
                                .add(new EdgeRef(s, outEdge));
                    }
                } else {
                    int cap = demand.uniqueHeirloomArtifact() ? 1 : Math.min(demand.units(), stack.getCount());
                    FlowGraph.Edge e = graph.addEdge(dNode, slotStart + s, cap);
                    directDemandEdges[k].add(new EdgeRef(s, e));
                }
            }
        }

        // Phase 1: satisfy all non-purse demands strictly from physical slots.
        FlowGraph.Edge[] sourceEdges = new FlowGraph.Edge[demandCount];
        int nonPurseNeeded = 0;
        for (int k = 0; k < demandCount; k++) {
            RowDemand demand = demands.get(order[k]);
            if (!demand.allowPurse()) {
                sourceEdges[k] = graph.addEdge(sourceNode, demandStart + k, demand.units());
                nonPurseNeeded += demand.units();
            }
        }
        int nonPurseFlow = graph.maxFlow(sourceNode, sinkNode);
        if (nonPurseFlow < nonPurseNeeded) {
            return AllocationResult.failed();
        }

        // Phase 2: satisfy purse-eligible demands from remaining physical slots (with augmenting reassignment!).
        for (int k = 0; k < demandCount; k++) {
            RowDemand demand = demands.get(order[k]);
            if (demand.allowPurse()) {
                sourceEdges[k] = graph.addEdge(sourceNode, demandStart + k, demand.units());
            }
        }
        graph.maxFlow(sourceNode, sinkNode);

        // Extract per-demand slot takes and residual purse takes.
        Map<Integer, List<SlotTake>> slotTakes = new LinkedHashMap<>();
        Map<Integer, Integer> purseTakes = new LinkedHashMap<>();
        for (int k = 0; k < demandCount; k++) {
            RowDemand demand = demands.get(order[k]);
            List<SlotTake> takes = new ArrayList<>();
            int physicalTaken = 0;
            for (EdgeRef ref : directDemandEdges[k]) {
                int used = ref.edge().flow();
                if (used > 0) {
                    takes.add(new SlotTake(ref.slot(), used));
                    physicalTaken += used;
                }
            }
            for (ArtifactDemandEdge ade : heirloomDemandEdges[k]) {
                if (ade.edge().flow() > 0) {
                    for (EdgeRef outRef : artifactOutEdges.getOrDefault(ade.artifactIndex(), List.of())) {
                        if (outRef.edge().flow() > 0) {
                            takes.add(new SlotTake(outRef.slot(), 1));
                            physicalTaken += 1;
                            break;
                        }
                    }
                }
            }
            takes.sort(Comparator.comparingInt(SlotTake::slot));
            slotTakes.put(demand.index(), List.copyOf(takes));
            int shortfall = demand.units() - physicalTaken;
            if (shortfall > 0) {
                if (!demand.allowPurse() || demand.coinItem() == null) {
                    return AllocationResult.failed();
                }
                purseTakes.put(demand.index(), shortfall);
            }
        }
        return new AllocationResult(true, Collections.unmodifiableMap(slotTakes),
                Collections.unmodifiableMap(purseTakes));
    }

    /**
     * Records verified post-commit ledger updates, settled non-delivery receipts, external receipts,
     * and heirloom custody provenance. Call ONLY after {@link #commit()} returned {@code true}.
     */
    public void creditAfterCommit(ServerPlayer player, ActiveQuest active) {
        for (RowCharge charge : charges) {
            if (charge.kind() == RowKind.ITEM_DELIVERY
                    && charge.objective() instanceof ItemDeliveryObjective delivery) {
                ObjectiveProgress progress = active.progress(charge.index());
                DeliveryLedger.credit(progress, DeliveryLedger.fingerprintOf(delivery),
                        charge.units(), delivery.count());
                DeliveryLedger.mirrorLegacyMarkers(delivery, progress);
                if (player != null && active.isExternal() && charge.units() > 0) {
                    dev.otectus.mcaquests.quest.external.ExternalContracts.delivered(
                            player, active, charge.index(), delivery.item(), charge.units());
                }
            } else if (charge.kind() == RowKind.CRAFT_COMMISSION
                    && charge.objective() instanceof CraftCommissionObjective craft) {
                int updated = active.settledUnits(charge.index()) + charge.units();
                active.recordSettledRow(charge.index(), updated, UUID.randomUUID());
                if (player != null) {
                    craft.recordHeirloomAfterCommit(player, charge.capturedStacks(),
                            active.villagerUuid(), active.villagerName().getString());
                }
            } else if (charge.kind() == RowKind.PROFESSION_COMMISSION) {
                int updated = active.settledUnits(charge.index()) + charge.units();
                active.recordSettledRow(charge.index(), updated, UUID.randomUUID());
            }
        }
    }

    /**
     * Executes non-inventory turn-in effects ONLY for owed objective indices, suppressing any second
     * consumption pass for deliveries and commissions already settled by this plan.
     */
    public void applyOwedNonInventoryEffects(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        List<QuestObjective> objectives = def.objectives();
        for (int i : owedIndices) {
            if (i < 0 || i >= objectives.size()) {
                continue;
            }
            QuestObjective objective = objectives.get(i);
            if (objective instanceof ItemDeliveryObjective
                    || objective instanceof CraftCommissionObjective
                    || objective instanceof ProfessionCommissionObjective) {
                continue; // already planned, committed, and credited atomically above
            }
            if (active.hasSettledRow(i)) {
                continue; // already applied before an interrupted turn-in retry
            }
            if (objective instanceof InstallAtSiteObjective install) {
                install.applySiteEffect(player, active, active.progress(i));
                active.recordSettledRow(i, install.required(), UUID.randomUUID());
            } else {
                objective.consumeOnTurnIn(player, active.progress(i));
            }
        }
    }

    private record EdgeRef(int slot, FlowGraph.Edge edge) {
    }

    private record ArtifactDemandEdge(int artifactIndex, FlowGraph.Edge edge) {
    }

    /** Minimal deterministic Edmonds-Karp residual flow graph sized for a single player inventory. */
    private static final class FlowGraph {
        static final class Edge {
            final int to;
            final int rev;
            final int initialCap;
            int cap;

            Edge(int to, int rev, int cap) {
                this.to = to;
                this.rev = rev;
                this.initialCap = cap;
                this.cap = cap;
            }

            int flow() {
                return initialCap - cap;
            }
        }

        private final List<Edge>[] adj;

        @SuppressWarnings("unchecked")
        FlowGraph(int n) {
            this.adj = new List[n];
            for (int i = 0; i < n; i++) {
                adj[i] = new ArrayList<>();
            }
        }

        Edge addEdge(int from, int to, int cap) {
            Edge forward = new Edge(to, adj[to].size(), cap);
            Edge backward = new Edge(from, adj[from].size(), 0);
            adj[from].add(forward);
            adj[to].add(backward);
            return forward;
        }

        int maxFlow(int s, int t) {
            int total = 0;
            int n = adj.length;
            int[] parentNode = new int[n];
            int[] parentEdge = new int[n];
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            while (true) {
                Arrays.fill(parentNode, -1);
                parentNode[s] = s;
                queue.clear();
                queue.add(s);
                while (!queue.isEmpty() && parentNode[t] == -1) {
                    int u = queue.poll();
                    List<Edge> edges = adj[u];
                    for (int i = 0; i < edges.size(); i++) {
                        Edge e = edges.get(i);
                        if (parentNode[e.to] == -1 && e.cap > 0) {
                            parentNode[e.to] = u;
                            parentEdge[e.to] = i;
                            queue.add(e.to);
                        }
                    }
                }
                if (parentNode[t] == -1) {
                    break;
                }
                int push = Integer.MAX_VALUE;
                for (int v = t; v != s; v = parentNode[v]) {
                    Edge e = adj[parentNode[v]].get(parentEdge[v]);
                    push = Math.min(push, e.cap);
                }
                for (int v = t; v != s; v = parentNode[v]) {
                    Edge e = adj[parentNode[v]].get(parentEdge[v]);
                    e.cap -= push;
                    adj[v].get(e.rev).cap += push;
                }
                total += push;
            }
            return total;
        }
    }
}
