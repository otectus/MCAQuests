package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceStatus;
import dev.otectus.mcaquests.narrative.dialogue.KnowledgeScope;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueComposer;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueContext;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NarrativeDialogueComposerTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static Circumstance sampleCircumstance() {
        Circumstance c = new Circumstance(
                UUID.randomUUID(),
                ResourceLocation.fromNamespaceAndPath("mcaquests", "food_shortage"),
                CircumstanceCategory.FOOD_SUPPLY,
                CircumstanceProvenance.OBSERVED_WORLD,
                CircumstanceScope.SETTLEMENT,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                OptionalInt.of(1),
                60,
                75,
                0L,
                24000L,
                "mcaquests",
                "shortage:1");
        c.setStatus(CircumstanceStatus.ACTIVE, 1L);
        return c;
    }

    @Test
    @DisplayName("unknown knowledge returns epistemic inquiry without leaking circumstance state")
    void epistemicBoundaryPreventsLeakage() {
        NarrativeDialogueContext unknown = NarrativeDialogueContext.forCircumstance(
                UUID.randomUUID(), "Alden", ResourceLocation.fromNamespaceAndPath("mca", "farmer"),
                "Oakvale", sampleCircumstance(), KnowledgeScope.UNKNOWN, 10, false);
        Component out = NarrativeDialogueComposer.compose(unknown);
        assertTrue(out.getContents() instanceof TranslatableContents);
        assertEquals("mcaquests.dialogue.narrative.unknown_inquiry",
                ((TranslatableContents) out.getContents()).getKey());
    }

    @Test
    @DisplayName("hearsay frames dialogue as rumor while direct witness and roles produce distinct lines")
    void roleDifferentiationAndRumorFraming() {
        Circumstance circ = sampleCircumstance();
        NarrativeDialogueContext rumorCtx = NarrativeDialogueContext.forCircumstance(
                UUID.randomUUID(), "Mira", ResourceLocation.fromNamespaceAndPath("mca", "guard"),
                "Oakvale", circ, KnowledgeScope.RUMOR_HEARSAY, 0, false);
        Component rumorLine = NarrativeDialogueComposer.compose(rumorCtx);
        assertEquals("mcaquests.dialogue.narrative.rumor_frame",
                ((TranslatableContents) rumorLine.getContents()).getKey());

        NarrativeDialogueContext guardWitness = NarrativeDialogueContext.forCircumstance(
                UUID.randomUUID(), "Garrick", ResourceLocation.fromNamespaceAndPath("mca", "guard"),
                "Oakvale", circ, KnowledgeScope.DIRECT_WITNESS, 20, false);
        NarrativeDialogueContext farmerWitness = NarrativeDialogueContext.forCircumstance(
                UUID.randomUUID(), "Elise", ResourceLocation.fromNamespaceAndPath("mca", "farmer"),
                "Oakvale", circ, KnowledgeScope.DIRECT_WITNESS, 20, false);

        String guardKey = ((TranslatableContents) NarrativeDialogueComposer.compose(guardWitness).getContents()).getKey();
        String farmerKey = ((TranslatableContents) NarrativeDialogueComposer.compose(farmerWitness).getContents()).getKey();
        assertNotEquals(guardKey, farmerKey);
        assertEquals("mcaquests.dialogue.narrative.role.guard.food_supply", guardKey);
        assertEquals("mcaquests.dialogue.narrative.role.producer.food_supply", farmerKey);
    }
}
