package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * One quest the player has accepted, as synchronised to this client (1.8.2). Immutable.
 *
 * @param instanceKey   this accepted copy's key: stable while it is active, different for the same quest from
 *                      two givers and for a later repeat. The key to track, open or pin it by.
 * @param description   what the giver asked, in their words
 * @param suspensionReason the sentence a paused quest is paused with; present exactly when {@link #state()} is
 *                      {@link State#SUSPENDED}
 * @param deadlineGameTime the world game time the quest fails at, when it has a time limit; the client's game
 *                      time counts down to it, and a paused quest's deadline has already been pushed back by
 *                      every tick it was paused
 * @param help          contextual lines the quest log shows under the objectives -- the rules applied to its
 *                      positional work, and its Townstead context
 * @param rewards       the reward lines the quest card shows
 */
public record ClientQuestView(String instanceKey, ResourceLocation questId, UUID giver, Component title,
                              Component description, Component giverName, Component chainLabel, State state,
                              Optional<Component> suspensionReason, OptionalLong deadlineGameTime,
                              List<Component> help, List<ClientObjectiveView> objectives, List<Component> rewards,
                              boolean tracked) {

    public ClientQuestView {
        suspensionReason = suspensionReason == null ? Optional.empty() : suspensionReason;
        deadlineGameTime = deadlineGameTime == null ? OptionalLong.empty() : deadlineGameTime;
        help = List.copyOf(help);
        objectives = List.copyOf(objectives);
        rewards = List.copyOf(rewards);
    }

    /** Where the quest stands. Appended to, never reordered. */
    public enum State {
        /** Every objective is met; it can be handed in. */
        READY,
        /** Under way. */
        ACTIVE,
        /** Paused with its progress kept; see {@link #suspensionReason()}. */
        SUSPENDED,
        /** A villager one of its objectives is about has died or cannot be found. */
        TARGET_LOST
    }
}
