package dev.otectus.mcaquests.api.integration;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central SPI registry for optional and future companion-mod integration contracts.
 * All registration methods are thread-safe and idempotent by provider id.
 */
public final class IntegrationContracts {

    private static final List<WorldCircumstanceContributor> CIRCUMSTANCE_CONTRIBUTORS = new CopyOnWriteArrayList<>();
    private static final List<NarrativeEventPublisher> EVENT_PUBLISHERS = new CopyOnWriteArrayList<>();
    private static final List<NpcAutonomyDelegate> AUTONOMY_DELEGATES = new CopyOnWriteArrayList<>();
    private static final List<ProfessionSkillProvider> SKILL_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<CulturalIdentityProvider> CULTURAL_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<EconomyAccountingProvider> ECONOMY_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<SocialActivityProvider> SOCIAL_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<CommerceContractProvider> COMMERCE_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<GuildOrganizationProvider> GUILD_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<CulturalTraditionProvider> TRADITION_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<WorldChronicleProvider> CHRONICLE_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<PackRulesProvider> PACK_RULES_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<ItemQualityAdapter> ITEM_QUALITY_ADAPTERS = new CopyOnWriteArrayList<>();
    private static final List<EconomyMarketContract> MARKET_CONTRACTS = new CopyOnWriteArrayList<>();
    private static final List<ItemProvenanceContract> PROVENANCE_CONTRACTS = new CopyOnWriteArrayList<>();
    private static final List<BlockPermissionContract> BLOCK_PERMISSION_CONTRACTS = new CopyOnWriteArrayList<>();

    private IntegrationContracts() {
    }

    public static void registerCircumstanceContributor(WorldCircumstanceContributor p) {
        if (p != null) { CIRCUMSTANCE_CONTRIBUTORS.removeIf(x -> x.contributorId().equals(p.contributorId())); CIRCUMSTANCE_CONTRIBUTORS.add(p); }
    }
    public static void registerEventPublisher(NarrativeEventPublisher p) {
        if (p != null) { EVENT_PUBLISHERS.removeIf(x -> x.publisherId().equals(p.publisherId())); EVENT_PUBLISHERS.add(p); }
    }
    public static void registerAutonomyDelegate(NpcAutonomyDelegate p) {
        if (p != null) { AUTONOMY_DELEGATES.removeIf(x -> x.delegateId().equals(p.delegateId())); AUTONOMY_DELEGATES.add(p); }
    }
    public static void registerSkillProvider(ProfessionSkillProvider p) {
        if (p != null) { SKILL_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); SKILL_PROVIDERS.add(p); }
    }
    public static void registerCulturalProvider(CulturalIdentityProvider p) {
        if (p != null) { CULTURAL_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); CULTURAL_PROVIDERS.add(p); }
    }
    public static void registerEconomyProvider(EconomyAccountingProvider p) {
        if (p != null) { ECONOMY_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); ECONOMY_PROVIDERS.add(p); }
    }
    public static void registerSocialActivityProvider(SocialActivityProvider p) {
        if (p != null) { SOCIAL_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); SOCIAL_PROVIDERS.add(p); }
    }
    public static void registerCommerceProvider(CommerceContractProvider p) {
        if (p != null) { COMMERCE_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); COMMERCE_PROVIDERS.add(p); }
    }
    public static void registerGuildProvider(GuildOrganizationProvider p) {
        if (p != null) { GUILD_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); GUILD_PROVIDERS.add(p); }
    }
    public static void registerTraditionProvider(CulturalTraditionProvider p) {
        if (p != null) { TRADITION_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); TRADITION_PROVIDERS.add(p); }
    }
    public static void registerChronicleProvider(WorldChronicleProvider p) {
        if (p != null) { CHRONICLE_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); CHRONICLE_PROVIDERS.add(p); }
    }
    public static void registerPackRulesProvider(PackRulesProvider p) {
        if (p != null) { PACK_RULES_PROVIDERS.removeIf(x -> x.providerId().equals(p.providerId())); PACK_RULES_PROVIDERS.add(p); }
    }
    public static void registerItemQualityAdapter(ItemQualityAdapter p) {
        if (p != null) { ITEM_QUALITY_ADAPTERS.removeIf(x -> x.adapterId().equals(p.adapterId())); ITEM_QUALITY_ADAPTERS.add(p); }
    }
    public static void registerMarketContract(EconomyMarketContract p) {
        if (p != null) { MARKET_CONTRACTS.removeIf(x -> x.providerId().equals(p.providerId())); MARKET_CONTRACTS.add(p); }
    }
    public static void registerProvenanceContract(ItemProvenanceContract p) {
        if (p != null) { PROVENANCE_CONTRACTS.removeIf(x -> x.contractId().equals(p.contractId())); PROVENANCE_CONTRACTS.add(p); }
    }
    public static void registerBlockPermissionContract(BlockPermissionContract p) {
        if (p != null) { BLOCK_PERMISSION_CONTRACTS.removeIf(x -> x.providerId().equals(p.providerId())); BLOCK_PERMISSION_CONTRACTS.add(p); }
    }

    public static Collection<WorldCircumstanceContributor> circumstanceContributors() { return List.copyOf(CIRCUMSTANCE_CONTRIBUTORS); }
    public static Collection<NarrativeEventPublisher> eventPublishers() { return List.copyOf(EVENT_PUBLISHERS); }
    public static Collection<NpcAutonomyDelegate> autonomyDelegates() { return List.copyOf(AUTONOMY_DELEGATES); }
    public static Collection<ProfessionSkillProvider> skillProviders() { return List.copyOf(SKILL_PROVIDERS); }
    public static Collection<CulturalIdentityProvider> culturalProviders() { return List.copyOf(CULTURAL_PROVIDERS); }
    public static Collection<EconomyAccountingProvider> economyProviders() { return List.copyOf(ECONOMY_PROVIDERS); }
    public static Collection<SocialActivityProvider> socialProviders() { return List.copyOf(SOCIAL_PROVIDERS); }
    public static Collection<CommerceContractProvider> commerceProviders() { return List.copyOf(COMMERCE_PROVIDERS); }
    public static Collection<GuildOrganizationProvider> guildProviders() { return List.copyOf(GUILD_PROVIDERS); }
    public static Collection<CulturalTraditionProvider> traditionProviders() { return List.copyOf(TRADITION_PROVIDERS); }
    public static Collection<WorldChronicleProvider> chronicleProviders() { return List.copyOf(CHRONICLE_PROVIDERS); }
    public static Collection<PackRulesProvider> packRulesProviders() { return List.copyOf(PACK_RULES_PROVIDERS); }
    public static Collection<ItemQualityAdapter> itemQualityAdapters() { return List.copyOf(ITEM_QUALITY_ADAPTERS); }
    public static Collection<EconomyMarketContract> marketContracts() { return List.copyOf(MARKET_CONTRACTS); }
    public static Collection<ItemProvenanceContract> provenanceContracts() { return List.copyOf(PROVENANCE_CONTRACTS); }
    public static Collection<BlockPermissionContract> blockPermissionContracts() { return List.copyOf(BLOCK_PERMISSION_CONTRACTS); }

    public static Map<String, Integer> registeredCounts() {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("circumstance_contributors", CIRCUMSTANCE_CONTRIBUTORS.size());
        map.put("event_publishers", EVENT_PUBLISHERS.size());
        map.put("autonomy_delegates", AUTONOMY_DELEGATES.size());
        map.put("skill_providers", SKILL_PROVIDERS.size());
        map.put("cultural_providers", CULTURAL_PROVIDERS.size());
        map.put("economy_providers", ECONOMY_PROVIDERS.size());
        map.put("social_providers", SOCIAL_PROVIDERS.size());
        map.put("commerce_providers", COMMERCE_PROVIDERS.size());
        map.put("guild_providers", GUILD_PROVIDERS.size());
        map.put("tradition_providers", TRADITION_PROVIDERS.size());
        map.put("chronicle_providers", CHRONICLE_PROVIDERS.size());
        map.put("pack_rules_providers", PACK_RULES_PROVIDERS.size());
        map.put("item_quality_adapters", ITEM_QUALITY_ADAPTERS.size());
        map.put("market_contracts", MARKET_CONTRACTS.size());
        map.put("provenance_contracts", PROVENANCE_CONTRACTS.size());
        map.put("block_permission_contracts", BLOCK_PERMISSION_CONTRACTS.size());
        return Collections.unmodifiableMap(map);
    }
}
