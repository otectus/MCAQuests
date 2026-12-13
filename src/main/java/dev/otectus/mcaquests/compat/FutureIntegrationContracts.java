package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Registers honest {@code contract_only} {@link CompatProvider} status entries for planned or future
 * companion systems whose stable SPIs exist in {@code dev.otectus.mcaquests.api.integration.*} even
 * when their external mods are absent (never claiming active gameplay integration until present).
 */
public final class FutureIntegrationContracts {

    private FutureIntegrationContracts() {
    }

    public static void registerAll(CompatRegistry registry) {
        registry.register(contract("mca_activities", "mcaactivities",
                () -> !IntegrationContracts.socialProviders().isEmpty(),
                "SocialActivityProvider SPI (contract_only when absent)"));
        registry.register(contract("mca_commerce", "mcacommerce",
                () -> !IntegrationContracts.commerceProviders().isEmpty(),
                "CommerceContractProvider + EconomyAccountingProvider SPI (contract_only when absent)"));
        registry.register(contract("mca_guilds", "mcaguilds",
                () -> !IntegrationContracts.guildProviders().isEmpty(),
                "GuildOrganizationProvider SPI (fulfilled by Kingdoms OrganizationApi or future MCA: Guilds)"));
        registry.register(contract("mca_traditions", "mcatraditions",
                () -> !IntegrationContracts.traditionProviders().isEmpty(),
                "CulturalTraditionProvider SPI (contract_only when absent)"));
        registry.register(contract("runic_roots", "runic_roots",
                () -> !IntegrationContracts.culturalProviders().isEmpty(),
                "CulturalIdentityProvider SPI (Townstead Roots live; standalone Java Runic Roots contract_only)"));
        registry.register(contract("runic_chronicles", "runic_chronicles",
                () -> !IntegrationContracts.chronicleProviders().isEmpty(),
                "WorldChronicleProvider SPI (Townstead Chronicles live; standalone Runic Chronicles contract_only)"));
        registry.register(contract("lorecraft", "lorecraft",
                () -> ReflectiveEvents.isModLoaded("rpg_lore") || !IntegrationContracts.itemQualityAdapters().isEmpty(),
                "ItemQualityAdapter SPI (rpg_lore codex live; standalone Lorecraft quality contract_only)"));
        registry.register(contract("runecraft_core", "runecraftcore",
                () -> !IntegrationContracts.packRulesProviders().isEmpty(),
                "PackRulesProvider SPI (contract_only when absent)"));
        registry.register(contract("immersive_apotheosis", "immersive_apotheosis",
                () -> ReflectiveEvents.isModLoaded("immersive_apotheosis"),
                "Assist mod present when installed; completion events contract_only"));
        registry.register(contract("immersive_spellcraft", "immersive_spellcraft",
                () -> ReflectiveEvents.isModLoaded("immersive_spellcraft"),
                "Present when installed; arcane quest events contract_only"));
    }

    private static CompatProvider contract(String providerId, String modId,
                                           BooleanSupplier activePredicate, String detail) {
        return new CompatProvider() {
            @Override
            public String id() {
                return providerId;
            }

            @Override
            public Component displayName() {
                return Component.translatable("mcaquests.compat." + providerId + ".name");
            }

            @Override
            public Set<String> namespaces() {
                return Set.of(modId);
            }

            @Override
            public CompatStatus status() {
                boolean spiActive = activePredicate.getAsBoolean();
                if (ReflectiveEvents.isModLoaded(modId)) {
                    return spiActive ? CompatStatus.FULL : CompatStatus.PARTIAL;
                }
                return spiActive ? CompatStatus.PARTIAL : CompatStatus.ABSENT;
            }

            @Override
            public List<CompatCapability> capabilities() {
                return List.of(new CompatCapability("contract", activePredicate.getAsBoolean(),
                        CapabilityEvidence.ADAPTER_CONFIRMED, detail));
            }

            @Override
            public void reprobe(@Nullable RegistryAccess access) {
            }
        };
    }
}
