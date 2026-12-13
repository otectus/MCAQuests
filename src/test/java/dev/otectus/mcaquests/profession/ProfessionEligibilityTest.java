package dev.otectus.mcaquests.profession;

import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.quest.GiverSpec;
import dev.otectus.mcaquests.quest.OfferShaping;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.RepeatRule;
import dev.otectus.mcaquests.quest.TurnInSpec;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.composite.AllOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.AnyOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.NotCondition;
import dev.otectus.mcaquests.quest.condition.leaf.HeartsCondition;
import dev.otectus.mcaquests.quest.condition.leaf.ProfessionCondition;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies shared giver and condition profession-eligibility rules used by both offer filtering and
 * active-quest reevaluation.
 */
class ProfessionEligibilityTest {

    private static final ResourceLocation FARMER = ResourceLocation.fromNamespaceAndPath("minecraft", "farmer");
    private static final ResourceLocation LIBRARIAN = ResourceLocation.fromNamespaceAndPath("minecraft", "librarian");
    private static final ResourceLocation MCA_FARMER = ResourceLocation.fromNamespaceAndPath("mca", "farmer");
    private static final ResourceLocation MCA_GUARD = ResourceLocation.fromNamespaceAndPath("mca", "guard");
    private static final ResourceLocation NONE = ResourceLocation.fromNamespaceAndPath("minecraft", "none");

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static QuestDefinition quest(GiverSpec giver, QuestCondition condition) {
        return new QuestDefinition(
                ResourceLocation.fromNamespaceAndPath("mcaquests", "test_quest"),
                true, 1, Optional.empty(), Optional.empty(), RepeatRule.DEFAULT,
                giver, Map.of(), List.of(), List.of(), TurnInSpec.DEFAULT,
                Optional.ofNullable(condition), Optional.empty(), Optional.empty(),
                Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE, Optional.empty());
    }

    private static GiverSpec giver(ResourceLocation... professions) {
        return new GiverSpec(List.of(professions), true, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("restricted, shared, and generic givers match expectations across profession changes and loss")
    void giverProfessions() {
        QuestDefinition farmerOnly = quest(giver(FARMER), null);
        QuestDefinition shared = quest(giver(FARMER, LIBRARIAN), null);
        QuestDefinition generic = quest(GiverSpec.ANY, null);

        assertTrue(ProfessionEligibility.isEligible(farmerOnly, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(farmerOnly, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(farmerOnly, NONE, ProfessionMatchingMode.NORMALIZED));

        assertTrue(ProfessionEligibility.isEligible(shared, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(shared, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(shared, NONE, ProfessionMatchingMode.NORMALIZED));

        assertTrue(ProfessionEligibility.isEligible(generic, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(generic, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(generic, NONE, ProfessionMatchingMode.NORMALIZED));
    }

    @Test
    @DisplayName("ProfessionCondition inside AllOf, AnyOf, and Not preserves unknown non-profession leaves")
    void conditionCompositesUseThreeValuedLogic() {
        QuestCondition unrelatedHearts = new HeartsCondition(Optional.of(10), Optional.empty());

        QuestDefinition directCond = quest(GiverSpec.ANY, new ProfessionCondition(List.of(FARMER)));
        assertTrue(ProfessionEligibility.isEligible(directCond, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(directCond, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));

        // AllOf(Profession(farmer), Hearts >= 10): UNKNOWN hearts must NOT fail an active farmer's quest,
        // while a switch to librarian MUST fail the AllOf immediately.
        QuestDefinition allOfMixed = quest(GiverSpec.ANY,
                new AllOfCondition(List.of(new ProfessionCondition(List.of(FARMER)), unrelatedHearts)));
        assertTrue(ProfessionEligibility.isEligible(allOfMixed, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(allOfMixed, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));

        // AnyOf(Profession(farmer), Profession(librarian))
        QuestDefinition anyOfProfessions = quest(GiverSpec.ANY, new AnyOfCondition(List.of(
                new ProfessionCondition(List.of(FARMER)),
                new ProfessionCondition(List.of(LIBRARIAN)))));
        assertTrue(ProfessionEligibility.isEligible(anyOfProfessions, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(anyOfProfessions, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(anyOfProfessions, NONE, ProfessionMatchingMode.NORMALIZED));

        // AnyOf(Profession(farmer), Hearts >= 10): switching away from farmer makes Profession FALSE,
        // while Hearts stays UNKNOWN -> UNKNOWN overall -> do NOT drop active quest on profession change alone.
        QuestDefinition anyOfMixed = quest(GiverSpec.ANY,
                new AnyOfCondition(List.of(new ProfessionCondition(List.of(FARMER)), unrelatedHearts)));
        assertTrue(ProfessionEligibility.isEligible(anyOfMixed, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(anyOfMixed, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));

        // Not(Profession(librarian))
        QuestDefinition notLibrarian = quest(GiverSpec.ANY,
                new NotCondition(new ProfessionCondition(List.of(LIBRARIAN))));
        assertTrue(ProfessionEligibility.isEligible(notLibrarian, FARMER, ProfessionMatchingMode.NORMALIZED));
        assertFalse(ProfessionEligibility.isEligible(notLibrarian, LIBRARIAN, ProfessionMatchingMode.NORMALIZED));
    }

    @Test
    @DisplayName("all three ProfessionMatchingMode settings behave identically to offer matching")
    void matchingModes() {
        QuestDefinition vanillaFarmer = quest(giver(FARMER), null);
        QuestDefinition mcaGuard = quest(giver(MCA_GUARD), null);

        assertFalse(ProfessionEligibility.isEligible(vanillaFarmer, MCA_FARMER, ProfessionMatchingMode.STRICT));
        assertTrue(ProfessionEligibility.isEligible(vanillaFarmer, MCA_FARMER, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(vanillaFarmer, MCA_FARMER, ProfessionMatchingMode.LOOSE));

        assertFalse(ProfessionEligibility.isEligible(mcaGuard, NONE, ProfessionMatchingMode.STRICT));
        assertFalse(ProfessionEligibility.isEligible(mcaGuard, NONE, ProfessionMatchingMode.NORMALIZED));
        assertTrue(ProfessionEligibility.isEligible(mcaGuard, NONE, ProfessionMatchingMode.LOOSE));
    }
}
