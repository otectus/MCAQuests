package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One line of the completion archive (1.8.2): a quest the player has completed, and how many times.
 *
 * @param archiveKey the line's durable key -- the quest id the completion history is keyed on, never a title or
 *                   a row position, both of which change under it
 */
public record ClientArchiveView(String archiveKey, ResourceLocation questId, Component title, int completions) {
}
