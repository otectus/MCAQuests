package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData;
import dev.otectus.mcaquests.narrative.profession.ItemQualityRegistry;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.Set;

/**
 * Full four-dimensional commission objective ({@code mcaquests:craft_commission}, Runecraft §09).
 *
 * <p>Validates physical quality/grade bands, finish &amp; hide traits, enchant binding tier, substitute
 * reagents, maker's mark, inscription lines, and anti-copy reproduction status non-destructively
 * without confiscating rejected items, while tracking separate maker/courier/payee settlement roles
 * and upfront quotes.
 */
public record CraftCommissionObjective(
        ItemTarget target,
        int count,
        CraftSpecData spec,
        CommissionQuote upfrontQuote,
        PartyRoles partyRoles,
        boolean trackAsHeirloom,
        boolean consume,
        Optional<SourceHint> source) implements QuestObjective {

    public record CraftSpecData(
            int minQuality,
            String minGrade,
            String requiredFinish,
            List<String> requiredHideTraits,
            String requiredBindingTier,
            List<String> allowedSubstituteReagents,
            boolean requireMakersMark,
            boolean requireInscription,
            boolean allowReproduction,
            boolean rejectFaulty) {

        public static final CraftSpecData NONE = new CraftSpecData(
                0, "", "", List.of(), "", List.of(), false, false, true, true);

        public static final Codec<CraftSpecData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.INT, "min_quality", 0).forGetter(CraftSpecData::minQuality),
                StrictCodecs.strictOptional(Codec.STRING, "min_grade", "").forGetter(CraftSpecData::minGrade),
                StrictCodecs.strictOptional(Codec.STRING, "required_finish", "").forGetter(CraftSpecData::requiredFinish),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "required_hide_traits", List.of())
                        .forGetter(CraftSpecData::requiredHideTraits),
                StrictCodecs.strictOptional(Codec.STRING, "required_binding_tier", "")
                        .forGetter(CraftSpecData::requiredBindingTier),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "allowed_substitute_reagents", List.of())
                        .forGetter(CraftSpecData::allowedSubstituteReagents),
                StrictCodecs.strictOptional(Codec.BOOL, "require_makers_mark", false)
                        .forGetter(CraftSpecData::requireMakersMark),
                StrictCodecs.strictOptional(Codec.BOOL, "require_inscription", false)
                        .forGetter(CraftSpecData::requireInscription),
                StrictCodecs.strictOptional(Codec.BOOL, "allow_reproduction", true)
                        .forGetter(CraftSpecData::allowReproduction),
                StrictCodecs.strictOptional(Codec.BOOL, "reject_faulty", true)
                        .forGetter(CraftSpecData::rejectFaulty)
        ).apply(instance, CraftSpecData::new));

        public ItemQualityRegistry.CraftSpec toRegistrySpec() {
            return new ItemQualityRegistry.CraftSpec(
                    minQuality,
                    minGrade,
                    requiredFinish,
                    Set.copyOf(requiredHideTraits),
                    requiredBindingTier,
                    Set.copyOf(allowedSubstituteReagents),
                    requireMakersMark,
                    requireInscription,
                    allowReproduction,
                    rejectFaulty);
        }
    }

    public record CommissionQuote(
            long inputCost,
            long benchCost,
            long transportCost,
            long marginCost,
            long depositAmount,
            int deadlineDays,
            boolean canExtendDeadline) {

        public static final CommissionQuote ZERO = new CommissionQuote(0L, 0L, 0L, 0L, 0L, 3, true);

        public static final Codec<CommissionQuote> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.LONG, "input_cost", 0L).forGetter(CommissionQuote::inputCost),
                StrictCodecs.strictOptional(Codec.LONG, "bench_cost", 0L).forGetter(CommissionQuote::benchCost),
                StrictCodecs.strictOptional(Codec.LONG, "transport_cost", 0L).forGetter(CommissionQuote::transportCost),
                StrictCodecs.strictOptional(Codec.LONG, "margin_cost", 0L).forGetter(CommissionQuote::marginCost),
                StrictCodecs.strictOptional(Codec.LONG, "deposit_amount", 0L).forGetter(CommissionQuote::depositAmount),
                StrictCodecs.strictOptional(Codec.INT, "deadline_days", 3).forGetter(CommissionQuote::deadlineDays),
                StrictCodecs.strictOptional(Codec.BOOL, "can_extend_deadline", true)
                        .forGetter(CommissionQuote::canExtendDeadline)
        ).apply(instance, CommissionQuote::new));

        public long totalQuotedPrice() {
            return Math.max(0L, inputCost) + Math.max(0L, benchCost)
                    + Math.max(0L, transportCost) + Math.max(0L, marginCost);
        }

        public CommissionQuote extendDeadline(int extraDays) {
            if (!canExtendDeadline || extraDays <= 0) {
                return this;
            }
            return new CommissionQuote(inputCost, benchCost, transportCost, marginCost,
                    depositAmount, deadlineDays + extraDays, true);
        }
    }

    public record PartyRoles(
            String makerId,
            String courierId,
            String payeeId) {

        public static final PartyRoles SAME_PARTY = new PartyRoles("", "", "");

        public static final Codec<PartyRoles> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "maker_id", "").forGetter(PartyRoles::makerId),
                StrictCodecs.strictOptional(Codec.STRING, "courier_id", "").forGetter(PartyRoles::courierId),
                StrictCodecs.strictOptional(Codec.STRING, "payee_id", "").forGetter(PartyRoles::payeeId)
        ).apply(instance, PartyRoles::new));
    }

    public static final MapCodec<CraftCommissionObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ItemTarget.MAP_CODEC.forGetter(CraftCommissionObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1)
                    .forGetter(CraftCommissionObjective::count),
            StrictCodecs.strictOptional(CraftSpecData.CODEC, "spec", CraftSpecData.NONE)
                    .forGetter(CraftCommissionObjective::spec),
            StrictCodecs.strictOptional(CommissionQuote.CODEC, "upfront_quote", CommissionQuote.ZERO)
                    .forGetter(CraftCommissionObjective::upfrontQuote),
            StrictCodecs.strictOptional(PartyRoles.CODEC, "party_roles", PartyRoles.SAME_PARTY)
                    .forGetter(CraftCommissionObjective::partyRoles),
            StrictCodecs.strictOptional(Codec.BOOL, "track_as_heirloom", false)
                    .forGetter(CraftCommissionObjective::trackAsHeirloom),
            StrictCodecs.strictOptional(Codec.BOOL, "consume", true).forGetter(CraftCommissionObjective::consume),
            SourceHint.FIELD.forGetter(CraftCommissionObjective::source)
    ).apply(instance, CraftCommissionObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.CRAFT_COMMISSION;
    }

    @Override
    public Component describe() {
        var line = Component.translatable("mcaquests.objective.craft_commission", count, target.describe());
        if (!CommissionQuote.ZERO.equals(upfrontQuote)) {
            line.append(" · ").append(Component.translatable(upfrontQuote.canExtendDeadline()
                    ? "mcaquests.commission.quote.flexible" : "mcaquests.commission.quote.fixed",
                    upfrontQuote.totalQuotedPrice(), upfrontQuote.depositAmount(), upfrontQuote.deadlineDays()));
        }
        appendRole(line, "maker", partyRoles.makerId());
        appendRole(line, "courier", partyRoles.courierId());
        appendRole(line, "payee", partyRoles.payeeId());
        return line;
    }

    private static void appendRole(net.minecraft.network.chat.MutableComponent line, String role, String id) {
        if (id.isBlank()) return;
        Component name;
        try {
            UUID.fromString(id);
            name = Component.translatable("mcaquests.commission.assigned");
        } catch (IllegalArgumentException namedParty) {
            name = Component.literal(id);
        }
        line.append(" · ").append(Component.translatable("mcaquests.commission.party." + role, name));
    }

    @Override
    public ItemStack icon() {
        return target.icon();
    }

    @Override
    public int required() {
        return count;
    }

    public boolean matchesItemAndProvenance(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !target.matches(stack)) {
            return false;
        }
        return ItemQualityRegistry.diagnoseMismatch(stack, spec.toRegistrySpec()).isEmpty();
    }

    /**
     * Full non-mutating eligibility predicate shared between readiness, progress display, and
     * {@code ObjectiveSettlementPlan}.
     */
    public boolean matchesCandidate(@javax.annotation.Nullable ServerPlayer player, ItemStack stack) {
        if (!matchesItemAndProvenance(stack)) {
            return false;
        }
        if (trackAsHeirloom) {
            var provenance = ItemQualityRegistry.inspectProvenance(stack);
            if (stack.getCount() != 1 || provenance.reproduction()) {
                return false;
            }
            UUID artifact = provenance.artifactUuid();
            if (artifact != null && (player == null || player.getServer() == null
                    || !HeirloomLedgerSavedData.get(player.getServer()).verifyGenuineArtifact(stack, false))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Records heirloom claim/registration and custody stage ONLY after an inventory transaction has
     * committed and been verified.
     */
    public void recordHeirloomAfterCommit(ServerPlayer player, List<ItemStack> consumedStacks,
                                          @javax.annotation.Nullable UUID owner, String ownerName) {
        if (!trackAsHeirloom || player == null || player.getServer() == null || consumedStacks.isEmpty()) {
            return;
        }
        MinecraftServer server = player.getServer();
        HeirloomLedgerSavedData heirlooms = HeirloomLedgerSavedData.get(server);
        long now = server.overworld().getGameTime();
        for (ItemStack stack : consumedStacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            var snap = ItemQualityRegistry.inspectProvenance(stack);
            UUID artifact = snap.artifactUuid();
            if (artifact != null) {
                heirlooms.claimGenuineHandIn(stack);
            } else {
                artifact = heirlooms.registerCommission(stack,
                        snap.makerUuid() != null ? snap.makerUuid() : player.getUUID(),
                        snap.makerName() != null ? snap.makerName() : player.getGameProfile().getName(),
                        OptionalInt.empty(), now, snap.inscriptionLines()).artifactUuid();
            }
            if (owner != null) {
                heirlooms.recordStage(artifact, HeirloomLedgerSavedData.LifecycleStage.SERVICE,
                        owner, ownerName, OptionalInt.empty(), now, "mcaquests.heirloom.stage.custody");
            }
        }
    }

    /**
     * Non-destructive mismatch explanation for any held/carried candidate item so faulty/failed/copied
     * items are explained clearly without consuming or confiscating them.
     */
    public Optional<Component> inspectFirstMismatch(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        ItemQualityRegistry.CraftSpec regSpec = spec.toRegistrySpec();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && target.matches(stack)) {
                Optional<Component> err = ItemQualityRegistry.diagnoseMismatch(stack, regSpec);
                if (err.isPresent()) {
                    return err;
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        if (player == null) {
            return 0;
        }
        int total = 0;
        var seen = new java.util.HashSet<UUID>();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (consume && !InventoryTransfer.isDefaultSourceSlot(i)) {
                continue; // consuming commissions use the same hotbar + main-inventory policy as turn-in
            }
            ItemStack stack = inv.getItem(i);
            if (!matchesCandidate(player, stack)) {
                continue;
            }
            if (trackAsHeirloom) {
                UUID artifact = ItemQualityRegistry.inspectProvenance(stack).artifactUuid();
                if (artifact != null && !seen.add(artifact)) {
                    continue;
                }
            }
            total += stack.getCount();
            if (total >= count) {
                return count;
            }
        }
        return total;
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return current(player, progress) >= count;
    }

    @Override
    public void consumeOnTurnIn(ServerPlayer player, ObjectiveProgress progress) {
        consumeForOwner(player, progress, null, "");
    }

    public void consumeForOwner(ServerPlayer player, ObjectiveProgress progress, UUID owner, String ownerName) {
        if (player == null || !consume) {
            return;
        }
        if (!isSatisfied(player, progress)) {
            return;
        }
        Inventory inv = player.getInventory();
        java.util.List<ItemStack> takenStacks = new java.util.ArrayList<>();
        var seen = new java.util.HashSet<UUID>();
        int remaining = count;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            if (!InventoryTransfer.isDefaultSourceSlot(i)) {
                continue;
            }
            ItemStack stack = inv.getItem(i);
            if (!matchesCandidate(player, stack)) {
                continue;
            }
            if (trackAsHeirloom) {
                UUID artifact = ItemQualityRegistry.inspectProvenance(stack).artifactUuid();
                if (artifact != null && !seen.add(artifact)) {
                    continue;
                }
            }
            int take = Math.min(remaining, stack.getCount());
            ItemStack copy = stack.copy();
            copy.setCount(take);
            takenStacks.add(copy);
            stack.shrink(take);
            remaining -= take;
        }
        recordHeirloomAfterCommit(player, takenStacks, owner, ownerName);
    }

    @Override
    public Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        return source.flatMap(hint -> hint.guidance(player, active, progress, level));
    }
}
