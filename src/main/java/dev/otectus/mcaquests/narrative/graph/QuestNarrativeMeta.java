package dev.otectus.mcaquests.narrative.graph;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Optional 2.0.0 emergent narrative and Runecraft v2 metadata attached to a {@code QuestDefinition}.
 * Supports both nested {@code "narrative": { ... }} and top-level Runecraft v2 keys seamlessly.
 */
public record QuestNarrativeMeta(
        Optional<ResourceLocation> archetypeId,
        String circumstanceCategory,
        List<String> lifestyleTags,
        boolean allowRandomDirectOffer,
        boolean allowEmergentOpportunity,
        String ownership,
        String discoveryChannel,
        boolean informalInvitation,
        String explorationPromptKey,
        Optional<QuestGraphDefinition> graph,
        RunecraftV2Meta v2) {

    public record HysteresisSpec(int openBelow, int restoreTarget, int cooldownDays) {
        public static final HysteresisSpec DEFAULT = new HysteresisSpec(12, 24, 1);
        public static final Codec<HysteresisSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.INT, "open_below", 12).forGetter(HysteresisSpec::openBelow),
                StrictCodecs.strictOptional(Codec.INT, "restore_target", 24).forGetter(HysteresisSpec::restoreTarget),
                StrictCodecs.strictOptional(Codec.INT, "cooldown_days", 1).forGetter(HysteresisSpec::cooldownDays)
        ).apply(instance, HysteresisSpec::new));
    }

    public record CauseSpec(
            String category,
            boolean deduplicateBySettlement,
            HysteresisSpec hysteresis,
            String suppressedByMitigation) {
        public static final CauseSpec NONE = new CauseSpec("", true, HysteresisSpec.DEFAULT, "");
        public static final Codec<CauseSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "category", "").forGetter(CauseSpec::category),
                StrictCodecs.strictOptional(Codec.BOOL, "deduplicate_by_settlement", true).forGetter(CauseSpec::deduplicateBySettlement),
                StrictCodecs.strictOptional(HysteresisSpec.CODEC, "hysteresis", HysteresisSpec.DEFAULT).forGetter(CauseSpec::hysteresis),
                StrictCodecs.strictOptional(Codec.STRING, "suppressed_by_mitigation", "").forGetter(CauseSpec::suppressedByMitigation)
        ).apply(instance, CauseSpec::new));
    }

    public record ContractedSplit(int sourceSettlement, int carrier) {
        public static final ContractedSplit NONE = new ContractedSplit(0, 0);
        public static final Codec<ContractedSplit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.INT, "source_settlement", 0).forGetter(ContractedSplit::sourceSettlement),
                StrictCodecs.strictOptional(Codec.INT, "carrier", 0).forGetter(ContractedSplit::carrier)
        ).apply(instance, ContractedSplit::new));
    }

    public record EconomicBindingSpec(
            String commodityTag,
            int maxUnits,
            boolean allowPartialShare,
            boolean allowZeroMenuSpotDelivery,
            int unitPayoutDirect,
            ContractedSplit contractedSplit,
            long autonomousDispatchOffsetTicks,
            long reservationExpiryTicks,
            String contractClass,
            String lossBearer) {
        public static final EconomicBindingSpec NONE = new EconomicBindingSpec(
                "", 0, true, false, 0, ContractedSplit.NONE, 0L, 72000L, "one_off", "settlement");
        public static final Codec<EconomicBindingSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "commodity_tag", "").forGetter(EconomicBindingSpec::commodityTag),
                StrictCodecs.strictOptional(Codec.INT, "max_units", 0).forGetter(EconomicBindingSpec::maxUnits),
                StrictCodecs.strictOptional(Codec.BOOL, "allow_partial_share", true).forGetter(EconomicBindingSpec::allowPartialShare),
                StrictCodecs.strictOptional(Codec.BOOL, "allow_zero_menu_spot_delivery", false).forGetter(EconomicBindingSpec::allowZeroMenuSpotDelivery),
                StrictCodecs.strictOptional(Codec.INT, "unit_payout_direct", 0).forGetter(EconomicBindingSpec::unitPayoutDirect),
                StrictCodecs.strictOptional(ContractedSplit.CODEC, "contracted_split", ContractedSplit.NONE).forGetter(EconomicBindingSpec::contractedSplit),
                StrictCodecs.strictOptional(Codec.LONG, "autonomous_dispatch_offset_ticks", 0L).forGetter(EconomicBindingSpec::autonomousDispatchOffsetTicks),
                StrictCodecs.strictOptional(Codec.LONG, "reservation_expiry_ticks", 72000L).forGetter(EconomicBindingSpec::reservationExpiryTicks),
                StrictCodecs.strictOptional(Codec.STRING, "contract_class", "one_off").forGetter(EconomicBindingSpec::contractClass),
                StrictCodecs.strictOptional(Codec.STRING, "loss_bearer", "settlement").forGetter(EconomicBindingSpec::lossBearer)
        ).apply(instance, EconomicBindingSpec::new));
    }

    public record ReceiverPolicySpec(String primaryRole, String deputyFallback, String onBothAbsent) {
        public static final ReceiverPolicySpec NONE = new ReceiverPolicySpec("", "", "suspend_clock");
        public static final Codec<ReceiverPolicySpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "primary_role", "").forGetter(ReceiverPolicySpec::primaryRole),
                StrictCodecs.strictOptional(Codec.STRING, "deputy_fallback", "").forGetter(ReceiverPolicySpec::deputyFallback),
                StrictCodecs.strictOptional(Codec.STRING, "on_both_absent", "suspend_clock").forGetter(ReceiverPolicySpec::onBothAbsent)
        ).apply(instance, ReceiverPolicySpec::new));
    }

    public record PremiumBonusSpec(String minGrade, int extraCurrency) {
        public static final PremiumBonusSpec NONE = new PremiumBonusSpec("", 0);
        public static final Codec<PremiumBonusSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "min_grade", "").forGetter(PremiumBonusSpec::minGrade),
                StrictCodecs.strictOptional(Codec.INT, "extra_currency", 0).forGetter(PremiumBonusSpec::extraCurrency)
        ).apply(instance, PremiumBonusSpec::new));
    }

    public record CraftSpec(
            List<String> approvedMaterials,
            String minQualityGrade,
            PremiumBonusSpec premiumBonus,
            boolean rejectFaultyNonDestructively,
            boolean requireProvenanceTracking,
            boolean requiresSiteInstallation,
            String requiredFinish,
            List<String> requiredHideTraits) {
        public static final CraftSpec NONE = new CraftSpec(
                List.of(), "", PremiumBonusSpec.NONE, true, false, false, "", List.of());
        public static final Codec<CraftSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "approved_materials", List.of()).forGetter(CraftSpec::approvedMaterials),
                StrictCodecs.strictOptional(Codec.STRING, "min_quality_grade", "").forGetter(CraftSpec::minQualityGrade),
                StrictCodecs.strictOptional(PremiumBonusSpec.CODEC, "premium_bonus", PremiumBonusSpec.NONE).forGetter(CraftSpec::premiumBonus),
                StrictCodecs.strictOptional(Codec.BOOL, "reject_faulty_non_destructively", true).forGetter(CraftSpec::rejectFaultyNonDestructively),
                StrictCodecs.strictOptional(Codec.BOOL, "require_provenance_tracking", false).forGetter(CraftSpec::requireProvenanceTracking),
                StrictCodecs.strictOptional(Codec.BOOL, "requires_site_installation", false).forGetter(CraftSpec::requiresSiteInstallation),
                StrictCodecs.strictOptional(Codec.STRING, "required_finish", "").forGetter(CraftSpec::requiredFinish),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "required_hide_traits", List.of()).forGetter(CraftSpec::requiredHideTraits)
        ).apply(instance, CraftSpec::new));
    }

    public record AudienceImpactSpec(String audience, int onFulfilledDelta, String requireGuarantorIfBelow) {
        public static final Codec<AudienceImpactSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("audience").forGetter(AudienceImpactSpec::audience),
                StrictCodecs.strictOptional(Codec.INT, "on_fulfilled_delta", 0).forGetter(AudienceImpactSpec::onFulfilledDelta),
                StrictCodecs.strictOptional(Codec.STRING, "require_guarantor_if_below", "").forGetter(AudienceImpactSpec::requireGuarantorIfBelow)
        ).apply(instance, AudienceImpactSpec::new));
    }

    public record EpistemicOutputSpec(String witnessFact, String publicOutcome) {
        public static final EpistemicOutputSpec NONE = new EpistemicOutputSpec("", "");
        public static final Codec<EpistemicOutputSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "witness_fact", "").forGetter(EpistemicOutputSpec::witnessFact),
                StrictCodecs.strictOptional(Codec.STRING, "public_outcome", "").forGetter(EpistemicOutputSpec::publicOutcome)
        ).apply(instance, EpistemicOutputSpec::new));
    }

    public record ChronicleSpec(
            String retentionTier,
            String grantsMitigationOnComplete,
            boolean citedCauseFromContext,
            String citedCauseId) {
        public static final ChronicleSpec NONE = new ChronicleSpec("condensed_local", "", false, "");
        public static final Codec<ChronicleSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "retention_tier", "condensed_local").forGetter(ChronicleSpec::retentionTier),
                StrictCodecs.strictOptional(Codec.STRING, "grants_mitigation_on_complete", "").forGetter(ChronicleSpec::grantsMitigationOnComplete),
                StrictCodecs.strictOptional(Codec.BOOL, "cited_cause_from_context", false).forGetter(ChronicleSpec::citedCauseFromContext),
                StrictCodecs.strictOptional(Codec.STRING, "cited_cause_id", "").forGetter(ChronicleSpec::citedCauseId)
        ).apply(instance, ChronicleSpec::new));
    }

    public record RunecraftV2Meta(
            String workForm,
            Optional<CauseSpec> cause,
            String ownershipMode,
            List<String> channels,
            Optional<EconomicBindingSpec> economicBinding,
            Optional<ReceiverPolicySpec> receiverPolicy,
            String obligationAnchor,
            Optional<CraftSpec> craftSpecification,
            List<AudienceImpactSpec> audiences,
            Optional<EpistemicOutputSpec> epistemicOutput,
            Optional<ChronicleSpec> chronicle,
            String fallbackLearningPath,
            boolean mentorTaught) {

        public static final RunecraftV2Meta NONE = new RunecraftV2Meta(
                "", Optional.empty(), "", List.of(), Optional.empty(), Optional.empty(),
                "", Optional.empty(), List.of(), Optional.empty(), Optional.empty(), "", false);

        public static final MapCodec<RunecraftV2Meta> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.STRING, "work_form", "").forGetter(RunecraftV2Meta::workForm),
                StrictCodecs.strictOptional(CauseSpec.CODEC, "cause").forGetter(RunecraftV2Meta::cause),
                StrictCodecs.strictOptional(Codec.STRING, "ownership_mode", "").forGetter(RunecraftV2Meta::ownershipMode),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "channels", List.of()).forGetter(RunecraftV2Meta::channels),
                StrictCodecs.strictOptional(EconomicBindingSpec.CODEC, "economic_binding").forGetter(RunecraftV2Meta::economicBinding),
                StrictCodecs.strictOptional(ReceiverPolicySpec.CODEC, "receiver_policy").forGetter(RunecraftV2Meta::receiverPolicy),
                StrictCodecs.strictOptional(Codec.STRING, "obligation_anchor", "").forGetter(RunecraftV2Meta::obligationAnchor),
                StrictCodecs.strictOptional(CraftSpec.CODEC, "craft_specification").forGetter(RunecraftV2Meta::craftSpecification),
                StrictCodecs.strictOptional(AudienceImpactSpec.CODEC.listOf(), "audiences", List.of()).forGetter(RunecraftV2Meta::audiences),
                StrictCodecs.strictOptional(EpistemicOutputSpec.CODEC, "epistemic_output").forGetter(RunecraftV2Meta::epistemicOutput),
                StrictCodecs.strictOptional(ChronicleSpec.CODEC, "chronicle").forGetter(RunecraftV2Meta::chronicle),
                StrictCodecs.strictOptional(Codec.STRING, "fallback_learning_path", "").forGetter(RunecraftV2Meta::fallbackLearningPath),
                StrictCodecs.strictOptional(Codec.BOOL, "mentor_taught", false).forGetter(RunecraftV2Meta::mentorTaught)
        ).apply(instance, RunecraftV2Meta::new));

        public boolean isEmpty() {
            return workForm.isBlank()
                    && cause.isEmpty()
                    && ownershipMode.isBlank()
                    && channels.isEmpty()
                    && economicBinding.isEmpty()
                    && receiverPolicy.isEmpty()
                    && obligationAnchor.isBlank()
                    && craftSpecification.isEmpty()
                    && audiences.isEmpty()
                    && epistemicOutput.isEmpty()
                    && chronicle.isEmpty()
                    && fallbackLearningPath.isBlank()
                    && !mentorTaught;
        }

        public RunecraftV2Meta mergeOver(RunecraftV2Meta base) {
            if (base == null || base.isEmpty()) {
                return this;
            }
            if (this.isEmpty()) {
                return base;
            }
            return new RunecraftV2Meta(
                    !workForm.isBlank() ? workForm : base.workForm,
                    cause.isPresent() ? cause : base.cause,
                    !ownershipMode.isBlank() ? ownershipMode : base.ownershipMode,
                    !channels.isEmpty() ? channels : base.channels,
                    economicBinding.isPresent() ? economicBinding : base.economicBinding,
                    receiverPolicy.isPresent() ? receiverPolicy : base.receiverPolicy,
                    !obligationAnchor.isBlank() ? obligationAnchor : base.obligationAnchor,
                    craftSpecification.isPresent() ? craftSpecification : base.craftSpecification,
                    !audiences.isEmpty() ? audiences : base.audiences,
                    epistemicOutput.isPresent() ? epistemicOutput : base.epistemicOutput,
                    chronicle.isPresent() ? chronicle : base.chronicle,
                    !fallbackLearningPath.isBlank() ? fallbackLearningPath : base.fallbackLearningPath,
                    mentorTaught || base.mentorTaught
            );
        }
    }

    public static final QuestNarrativeMeta NONE = new QuestNarrativeMeta(
            Optional.empty(), "", List.of(), true, true, "personal", "direct_offer",
            false, "", Optional.empty(), RunecraftV2Meta.NONE);

    /** Backward-compatible 10-argument constructor. */
    public QuestNarrativeMeta(
            Optional<ResourceLocation> archetypeId,
            String circumstanceCategory,
            List<String> lifestyleTags,
            boolean allowRandomDirectOffer,
            boolean allowEmergentOpportunity,
            String ownership,
            String discoveryChannel,
            boolean informalInvitation,
            String explorationPromptKey,
            Optional<QuestGraphDefinition> graph) {
        this(archetypeId, circumstanceCategory, lifestyleTags, allowRandomDirectOffer,
                allowEmergentOpportunity, ownership, discoveryChannel, informalInvitation,
                explorationPromptKey, graph, RunecraftV2Meta.NONE);
    }

    public String workForm() {
        return v2 == null ? "" : v2.workForm();
    }

    public String resolvedOwnership() {
        if (v2 != null && !v2.ownershipMode().isBlank()) {
            return v2.ownershipMode();
        }
        return ownership;
    }

    public List<String> resolvedChannels() {
        if (v2 != null && !v2.channels().isEmpty()) {
            return v2.channels();
        }
        return discoveryChannel == null || discoveryChannel.isBlank() ? List.of() : List.of(discoveryChannel);
    }

    public QuestNarrativeMeta mergeTopLevel(RunecraftV2Meta topLevel) {
        if (topLevel == null || topLevel.isEmpty()) {
            return this;
        }
        RunecraftV2Meta merged = topLevel.mergeOver(this.v2);
        String resolvedOwn = !topLevel.ownershipMode().isBlank() ? topLevel.ownershipMode() : this.ownership;
        String resolvedCh = !topLevel.channels().isEmpty() ? topLevel.channels().get(0) : this.discoveryChannel;
        return new QuestNarrativeMeta(
                archetypeId, circumstanceCategory, lifestyleTags, allowRandomDirectOffer,
                allowEmergentOpportunity, resolvedOwn, resolvedCh, informalInvitation,
                explorationPromptKey, graph, merged);
    }

    public static final Codec<QuestNarrativeMeta> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "archetype").forGetter(QuestNarrativeMeta::archetypeId),
            StrictCodecs.strictOptional(Codec.STRING, "circumstance_category", "")
                    .forGetter(QuestNarrativeMeta::circumstanceCategory),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "lifestyle_tags", List.of())
                    .forGetter(QuestNarrativeMeta::lifestyleTags),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_random_direct_offer", true)
                    .forGetter(QuestNarrativeMeta::allowRandomDirectOffer),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_emergent_opportunity", true)
                    .forGetter(QuestNarrativeMeta::allowEmergentOpportunity),
            StrictCodecs.strictOptional(Codec.STRING, "ownership", "personal")
                    .forGetter(QuestNarrativeMeta::ownership),
            StrictCodecs.strictOptional(Codec.STRING, "discovery_channel", "direct_offer")
                    .forGetter(QuestNarrativeMeta::discoveryChannel),
            StrictCodecs.strictOptional(Codec.BOOL, "informal_invitation", false)
                    .forGetter(QuestNarrativeMeta::informalInvitation),
            StrictCodecs.strictOptional(Codec.STRING, "exploration_prompt_key", "")
                    .forGetter(QuestNarrativeMeta::explorationPromptKey),
            StrictCodecs.strictOptional(QuestGraphDefinition.CODEC, "graph").forGetter(QuestNarrativeMeta::graph),
            RunecraftV2Meta.MAP_CODEC.forGetter(meta -> meta.v2 == null ? RunecraftV2Meta.NONE : meta.v2)
    ).apply(instance, QuestNarrativeMeta::new));
}
