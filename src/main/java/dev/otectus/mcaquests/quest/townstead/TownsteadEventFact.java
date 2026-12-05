package dev.otectus.mcaquests.quest.townstead;

import dev.otectus.mcaquests.compat.TownsteadHangoutVisitView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * One thing Townstead reported happening, unpacked into MCA: Quests' own terms (1.8.2), for the objectives
 * credited by events rather than by polling.
 *
 * <p>Every fact carries the subject's world and, when it can be known without loading a chunk, the MCA home
 * village it belongs to: from the loaded entity's own residency, or from Townstead's resident register for one
 * that is not loaded. A village is always a world and an id together; the id alone is not unique.
 */
public sealed interface TownsteadEventFact
        permits TownsteadEventFact.Work, TownsteadEventFact.Hangout, TownsteadEventFact.Conversation {

    /** The world the subject was in. */
    ResourceLocation dimension();

    /**
     * A villager finished a unit of work. {@code careerId} is the canonical career the work was credited to,
     * {@code verb} Townstead's chronicle verb ({@code townstead:cooked}) and {@code object} what was made, when
     * Townstead knew. There is no order, worksite or event id: none is published.
     */
    record Work(UUID worker, @Nullable Entity entity, ResourceLocation dimension, OptionalInt homeVillage,
                String careerId, String verb, Optional<ResourceLocation> object) implements TownsteadEventFact {
    }

    /** A hangout visit ended. Only {@code success} says it happened; the villager may not be loaded. */
    record Hangout(UUID visitor, @Nullable Entity entity, ResourceLocation dimension, OptionalInt homeVillage,
                   TownsteadHangoutVisitView visit, boolean success) implements TownsteadEventFact {
    }

    /** Two villagers held a conversation. Never a player: player conversations are credited elsewhere. */
    record Conversation(UUID initiator, UUID responder, ResourceLocation dimension, OptionalInt initiatorVillage,
                        OptionalInt responderVillage, ResourceLocation topic, String outcome)
            implements TownsteadEventFact {

        /** True when {@code villager} took part, on either side. */
        public boolean involves(UUID villager) {
            return initiator.equals(villager) || responder.equals(villager);
        }
    }
}
