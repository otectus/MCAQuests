package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * One objective of an active quest, as MCA: Quests' own log shows it (1.8.2).
 *
 * <p>An item obligation keeps its three facts apart, exactly as the server authored them: what has been
 * handed over ({@link #delivered()}), what the player is carrying in slots a hand-in may spend
 * ({@link #carried()}), and what may be done about it at the villager the log was built for
 * ({@link #handover()}). Carrying the goods is never delivering them.
 *
 * @param reason why the hand-over is not possible here, when it is not; empty otherwise
 */
public record ClientObjectiveView(Component text, int current, int required, Status status, ItemStack icon,
                                  Handover handover, int delivered, int carried, Component reason) {

    public ClientObjectiveView {
        text = text == null ? Component.empty() : text;
        status = status == null ? Status.PENDING : status;
        icon = icon == null ? ItemStack.EMPTY : icon;
        handover = handover == null ? Handover.NONE : handover;
        reason = reason == null ? Component.empty() : reason;
    }

    /** What has become of the objective. Appended to, never reordered. */
    public enum Status {
        /** Not done, and nothing is wrong. */
        PENDING,
        /** Done. */
        DONE,
        /** Paused: what it reads is unavailable. Its counter means nothing while paused. */
        UNAVAILABLE,
        /** The villager it was about has died or cannot be found. */
        LOST
    }

    /** What may be done about an item obligation. Appended to, never reordered. */
    public enum Handover {
        /** Not an item obligation. */
        NONE,
        /** Goods can be handed over to the villager the log was built for, now. */
        DELIVER_HERE,
        /** Goods are owed, but not here or not now; {@link #reason()} says why. */
        DELIVER_ELSEWHERE,
        /** Goods only need to be shown here, now; nothing is taken. */
        SHOW_HERE,
        /** Goods need showing, but not here or not now. */
        SHOW_ELSEWHERE,
        /** Everything owed has been handed over. */
        DELIVERED,
        /** The goods have been shown; nothing was taken. */
        SHOWN
    }
}
