package dev.otectus.mcaquests.project.objective;

import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.project.state.ProjectState;
import net.minecraft.server.level.ServerLevel;

import java.util.Set;

/**
 * A polled project objective that reads Townstead state, together with the Townstead capabilities it
 * cannot work without.
 *
 * <p>Declared rather than inferred from the type id, because the loader has to decide before a project
 * is ever offered whether <em>any</em> of its phases needs Townstead ({@code IntegrationRequirements}).
 * A project whose first phase is a plain donation and whose second phase counts Townstead buildings is
 * a Townstead project, and a base installation must never offer it.
 */
public interface TownsteadProjectObjective extends PollingProjectObjective {

    /** Every Townstead capability {@link #poll} reads. */
    Set<TownsteadCapability> requiredCapabilities();

    /** The Townstead systems this objective cannot advance without (1.8.2); see {@code TownsteadObjective}. */
    default Set<String> requiredSystems() {
        return Set.of();
    }

    /** The Townstead needs whose world switch this objective reads (1.8.2). */
    default Set<String> requiredNeeds() {
        return Set.of();
    }

    /** A switched-off system or need that stops this objective in this world (1.8.2). */
    default java.util.Optional<dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.Blocker> featureBlocker() {
        return dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.blocker(requiredSystems(), requiredNeeds());
    }

    /**
     * Village-bound, every declared capability bound on the running Townstead, and -- since 1.8.2 -- every
     * system and need it reads switched on in this world. Unavailable pauses the phase and its clock with the
     * progress kept, which is what a world switching a system off mid-project should do.
     */
    @Override
    default boolean isAvailable(ServerLevel level, ProjectState state) {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (state.villageId().isEmpty() || !bridge.isAvailable()) {
            return false;
        }
        for (TownsteadCapability capability : requiredCapabilities()) {
            if (!bridge.has(capability)) {
                return false;
            }
        }
        return featureBlocker().isEmpty();
    }

    /**
     * The line a project card shows above an objective's own help when a switch stops it (1.8.2); empty when
     * nothing does. Each Townstead project objective puts it first in its {@code explain}.
     */
    default java.util.List<net.minecraft.network.chat.Component> blockerLines() {
        return featureBlocker().map(blocker -> java.util.List.of(blocker.reason())).orElse(java.util.List.of());
    }
}
