package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * One community project the player takes part in (1.8.2). Immutable.
 *
 * @param instanceKey the live project instance's own key, which names its village scope as well as its id
 * @param pausedReason why the project is paused, when it is
 */
public record ClientProjectView(String instanceKey, ResourceLocation projectId, Component title,
                                Component phaseLabel, Component scopeLabel, Optional<Component> pausedReason,
                                List<Line> objectives) {

    public ClientProjectView {
        pausedReason = pausedReason == null ? Optional.empty() : pausedReason;
        objectives = List.copyOf(objectives);
    }

    /**
     * One objective of the current phase.
     *
     * @param status the objective's status id, lowercase, as MCA: Quests names it ({@code satisfied},
     *               {@code in_progress}, {@code unavailable}, ...)
     */
    public record Line(Component label, int current, int required, int yourContribution, String status) {
    }
}
