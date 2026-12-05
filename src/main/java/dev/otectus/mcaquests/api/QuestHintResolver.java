package dev.otectus.mcaquests.api;

import dev.otectus.mcaquests.api.guide.QuestHintContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Puts a villager's answer to a question about a quest into words (1.9.0).
 *
 * <p>Registered with {@link QuestDialogueHooks#addHintResolver}. The base mod always has an answer of
 * its own, the facts in plain sentences, so a resolver is an enrichment and never a requirement.
 */
@FunctionalInterface
public interface QuestHintResolver {

    /**
     * @param villager the villager being asked, or {@code null} when the answer is wanted without one
     * @param fallback the base mod's own wording of {@code context}'s facts
     * @return the answer in this resolver's voice, or {@code null} to leave it to the next resolver
     */
    @Nullable
    Component resolve(ServerPlayer player, @Nullable Entity villager, QuestHintContext context, Component fallback);
}
