package dev.otectus.mcaquests.narrative.director;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NarrativeDirectorRegressionTest {
    @Test
    void preservesBoundaryValues() {
        assertTrue(NarrativeDirector.cycleDue(Long.MIN_VALUE, 100, 200));
        assertFalse(NarrativeDirector.cycleDue(100, 299, 200));
        assertTrue(NarrativeDirector.cycleDue(100, 300, 200));
    }
}
