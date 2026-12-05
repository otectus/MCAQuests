package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;

/**
 * What became of a client action (1.8.2). {@code ok} means the request was sent or the screen opened; the
 * server's answer to a tracking request still arrives as the next log sync, which the revision token reports.
 */
public record ClientActionResult(boolean ok, Component message) {

    public static ClientActionResult ok(Component message) {
        return new ClientActionResult(true, message);
    }

    public static ClientActionResult refused(Component message) {
        return new ClientActionResult(false, message);
    }
}
