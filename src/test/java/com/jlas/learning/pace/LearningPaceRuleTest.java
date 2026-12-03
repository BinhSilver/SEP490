package com.jlas.learning.pace;

import com.jlas.learning.pace.LearningPaceRule.Direction;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LearningPaceRuleTest {
    @Test void weeklyDirectionUsesNinetyAndEightyThresholdsOnlyForCompleteWeeks() {
        assertThat(LearningPaceRule.weekly(95, false)).isEqualTo(Direction.KEEP);
        assertThat(LearningPaceRule.weekly(90, true)).isEqualTo(Direction.INCREASE);
        assertThat(LearningPaceRule.weekly(89, true)).isEqualTo(Direction.KEEP);
        assertThat(LearningPaceRule.weekly(80, true)).isEqualTo(Direction.KEEP);
        assertThat(LearningPaceRule.weekly(79, true)).isEqualTo(Direction.DECREASE);
    }

    @Test void proposalsMoveByOneStepWithinBounds() {
        assertThat(LearningPaceRule.proposedJlptWords(20, Direction.INCREASE)).isEqualTo(22);
        assertThat(LearningPaceRule.proposedJlptWords(50, Direction.INCREASE)).isEqualTo(50);
        assertThat(LearningPaceRule.proposedJlptWords(6, Direction.DECREASE)).isEqualTo(5);
        assertThat(LearningPaceRule.proposedCommSituations(4, Direction.INCREASE)).isEqualTo(4);
        assertThat(LearningPaceRule.proposedCommSituations(1, Direction.DECREASE)).isEqualTo(1);
        assertThat(LearningPaceRule.proposedCommSituations(2, Direction.KEEP)).isEqualTo(2);
    }

    @Test void initialPaceIgnoresSmartTestButShiftsCommBySelfLevel() {
        assertThat(LearningPaceRule.initialJlptWords(80, 1, 1, 1)).isEqualTo(50);
        assertThat(LearningPaceRule.initialJlptWords(2, null, null, null)).isEqualTo(5);
        assertThat(LearningPaceRule.initialCommSituations(2, "BEGINNER")).isEqualTo(1);
        assertThat(LearningPaceRule.initialCommSituations(4, "INTERMEDIATE")).isEqualTo(4);
        assertThat(LearningPaceRule.initialCommSituations(2, null)).isEqualTo(2);
    }
}
