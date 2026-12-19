package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JourneyActivationTest {
    static { TestBootstrap.ensureBootstrapped(); }

    @Test
    void aSecondLocalEscortLegWaitsForTheSameSubjectsFirstLeg() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mcaquests", "test_local_route");
        LocationAnchor home = new LocationAnchor(LocationAnchor.Type.HOME_VILLAGE,
                Optional.empty(), Optional.empty(), Optional.empty());
        EscortEntityObjective first = new EscortEntityObjective(VillagerTarget.SELF, home,
                6, true, false, 6, Optional.empty(), Optional.empty());
        EscortEntityObjective second = new EscortEntityObjective(VillagerTarget.SELF, home,
                6, true, false, 6, Optional.empty(), Optional.empty());
        QuestDefinition def = new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(),
                RepeatRule.DEFAULT, GiverSpec.ANY, Map.of(), List.of(first, second), List.of(),
                TurnInSpec.DEFAULT, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                new OfferShaping(Optional.empty(), List.of(), Optional.empty(), Optional.empty(), true),
                QuestReputationBlock.NONE);

        assertFalse(JourneyActivation.waiting(def, null, 0));
        assertTrue(JourneyActivation.waiting(def, null, 1));

        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("guide"), null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 0L, OptionalLong.empty(),
                OptionalInt.empty(), 2, null, null);
        assertTrue(JourneyActivation.waiting(def, active, 1));
        active.progress(0).setCount(1);
        assertFalse(JourneyActivation.waiting(def, active, 1));
    }
}
