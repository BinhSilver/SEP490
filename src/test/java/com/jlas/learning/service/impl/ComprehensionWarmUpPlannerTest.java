package com.jlas.learning.service.impl;

import com.jlas.learning.dto.SkillScore;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class ComprehensionWarmUpPlannerTest {
    @Test void bandsAtExactCorrectnessBoundariesAndPreservesMissingEvidence() {
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 0, 0)))
                .isEqualTo(new ComprehensionWarmUpPlanner.ComprehensionBand("READING", 0, true));
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 100, 60)).lessonCount()).isEqualTo(8);
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 100, 59)).lessonCount()).isEqualTo(6);
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 100, 50)).lessonCount()).isEqualTo(6);
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 100, 49)).lessonCount()).isEqualTo(4);
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 100, 30)).lessonCount()).isEqualTo(4);
        assertThat(ComprehensionWarmUpPlanner.band(new SkillScore("READING", 100, 29)).lessonCount()).isZero();
    }

    @Test void packsBothSkillsWithinCountAndMinuteCaps() {
        var days = ComprehensionWarmUpPlanner.packIntoDays(3, 2, 2, 20, 10);
        assertThat(days).containsExactly(
                new ComprehensionWarmUpPlanner.DayAllocation(1, 1, 1),
                new ComprehensionWarmUpPlanner.DayAllocation(2, 1, 1),
                new ComprehensionWarmUpPlanner.DayAllocation(3, 1, 0));
        assertThat(days).allSatisfy(day -> assertThat(day.total()).isLessThanOrEqualTo(2));
    }

    @Test void longSingleLessonGetsItsOwnDayAndInvalidCapsFail() {
        assertThat(ComprehensionWarmUpPlanner.packIntoDays(1, 1, 2, 5, 10))
                .extracting(ComprehensionWarmUpPlanner.DayAllocation::total).containsExactly(1, 1);
        assertThat(ComprehensionWarmUpPlanner.packIntoDays(0, 0, 2, 20, 10)).isEmpty();
        assertThatIllegalArgumentException().isThrownBy(() -> ComprehensionWarmUpPlanner.packIntoDays(1, 0, 0, 20, 10));
        assertThatIllegalArgumentException().isThrownBy(() -> ComprehensionWarmUpPlanner.packIntoDays(1, 0, 2, 20, 0));
    }
}
