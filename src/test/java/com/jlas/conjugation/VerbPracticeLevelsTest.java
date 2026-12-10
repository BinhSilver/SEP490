package com.jlas.conjugation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VerbPracticeLevelsTest {
    @Test void acceptsLegacyAndMultipleLevels() {
        for (String level : new String[]{"ALL", "N5", "N1,N5", "N1,N2,N3,N4,N5"})
            assertTrue(VerbPracticeService.validLevels(level), level);
    }
    @Test void rejectsInvalidOrEmptySelections() {
        for (String level : new String[]{"", "N0", "N6", "N5,", "ALL,N1", "N1,,N5", "N1,N2,N3,N4,N5,N5"})
            assertFalse(VerbPracticeService.validLevels(level), level);
        assertFalse(VerbPracticeService.validLevels(null));
    }
}
