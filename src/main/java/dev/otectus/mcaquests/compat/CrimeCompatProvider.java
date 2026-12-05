package dev.otectus.mcaquests.compat;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * MCA: Crime, expressed as a {@link CompatProvider} (1.7.1), so {@code /mcaquests compat} can say whether
 * the wanted-player refusal and the {@code crime_status} condition are live, and so content in the
 * {@code mcacrime} namespace (its bounty board quest) is attributed to the right mod.
 *
 * <p>Read-only over {@link CrimeBridge}; it never binds anything itself and names no Crime type.
 */
public final class CrimeCompatProvider implements CompatProvider {

    private static final String WANTED = "wanted";
    private static final String CUSTODY = "custody";

    @Override
    public String id() {
        return "mcacrime";
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.mcacrime.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of("mcacrime");
    }

    @Override
    public CompatStatus status() {
        if (!ModList.get().isLoaded("mcacrime")) {
            return CompatStatus.ABSENT;
        }
        if (!CrimeBridge.isAvailable()) {
            return CompatStatus.DISABLED;
        }
        return CrimeBridge.hasWantedCapability() && CrimeBridge.hasCustodyCapability()
                ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        return List.of(
                new CompatCapability(WANTED, CrimeBridge.hasWantedCapability(), CapabilityEvidence.ADAPTER_CONFIRMED),
                new CompatCapability(CUSTODY, CrimeBridge.hasCustodyCapability(), CapabilityEvidence.ADAPTER_CONFIRMED));
    }

    /** A no-op: the bridge binds once at common setup, and the set of installed mods cannot change. */
    @Override
    public void reprobe(@Nullable RegistryAccess access) {
    }

    @Override
    public List<Component> diagnostics() {
        return List.of(Component.literal(CrimeBridge.status()));
    }
}
