package dev.otectus.mcaquests.compat;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * MCA: Kingdoms, expressed as a {@link CompatProvider} so {@code compat_capability} conditions and
 * {@code /mcaquests compat} observe Kingdoms' gating, factions, civic buildings, and institutional services.
 */
public final class KingdomCompatProvider implements CompatProvider {

    @Override
    public String id() {
        return KingdomIntegration.MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.mcakingdoms.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of(KingdomIntegration.MOD_ID, KingdomIntegration.LEGACY_MOD_ID);
    }

    @Override
    public CompatStatus status() {
        ModList mods = ModList.get();
        boolean installed = mods != null && (mods.isLoaded(KingdomIntegration.MOD_ID)
                || mods.isLoaded(KingdomIntegration.LEGACY_MOD_ID));
        if (!installed) {
            return CompatStatus.ABSENT;
        }
        if (!KingdomIntegration.available()) {
            return CompatStatus.DISABLED;
        }
        List<CompatCapability> caps = capabilities();
        boolean allPresent = caps.stream().allMatch(CompatCapability::present);
        return allPresent ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        return List.of(
                new CompatCapability(KingdomIntegration.GATING,
                        KingdomIntegration.has(KingdomIntegration.GATING), CapabilityEvidence.ADAPTER_CONFIRMED),
                new CompatCapability(KingdomIntegration.FACTIONS,
                        KingdomIntegration.has(KingdomIntegration.FACTIONS), CapabilityEvidence.ADAPTER_CONFIRMED),
                new CompatCapability(KingdomIntegration.CIVIC_BUILDINGS,
                        KingdomIntegration.has(KingdomIntegration.CIVIC_BUILDINGS), CapabilityEvidence.ADAPTER_CONFIRMED),
                new CompatCapability(KingdomIntegration.INSTITUTIONS,
                        KingdomIntegration.has(KingdomIntegration.INSTITUTIONS), CapabilityEvidence.ADAPTER_CONFIRMED)
        );
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }

    @Override
    public List<Component> diagnostics() {
        return List.of(Component.literal("namespace: " + KingdomIntegration.namespace()
                + ", legacy: " + KingdomIntegration.legacyInstalled()));
    }
}
