package com.jlas.assessment.service.impl;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.jlas.assessment.service.impl.SmartTestAdaptivePolicy.*;

class SmartTestAdaptivePolicyTest {
    private final SmartTestAdaptivePolicy policy = new SmartTestAdaptivePolicy();
    private BatchScore batch(int number, String level, int correct) { return new BatchScore(number, level, correct); }

    @Test void movesAtScoreBoundariesAndStopsAtLevelBoundaries() {
        assertThat(policy.decide(List.of(batch(1, "N4", 2))).nextLevel()).isEqualTo("N5");
        assertThat(policy.decide(List.of(batch(1, "N4", 3))).reason()).isEqualTo("NEEDS_SAME_LEVEL_CONFIRMATION");
        assertThat(policy.decide(List.of(batch(1, "N4", 4))).nextLevel()).isEqualTo("N3");
        assertThat(policy.decide(List.of(batch(1, "N5", 0))).reason()).isEqualTo("LEVEL_BOUNDARY_REACHED");
        assertThat(policy.decide(List.of(batch(1, "N3", 5)), "N3").estimatedLevel()).isEqualTo("N3");
    }

    @Test void confirmationAndProbesNeverAwardUntestedLevel() {
        assertThat(policy.decide(List.of(batch(1, "N4", 3), batch(2, "N4", 2))).reason()).isEqualTo("CONFIRMED_SAME_LEVEL");
        assertThat(policy.decide(List.of(batch(1, "N4", 3), batch(2, "N4", 3), batch(3, "N3", 3))).estimatedLevel()).isEqualTo("N4");
        assertThat(policy.decide(List.of(batch(1, "N4", 3), batch(2, "N4", 3), batch(3, "N3", 4))).estimatedLevel()).isEqualTo("N3");
        assertThat(policy.decide(List.of(batch(1, "N4", 3), batch(2, "N4", 3), batch(3, "N5", 4))).reason()).isEqualTo("POST_CONFIRMATION_DOWNWARD_PROBE_FINISHED");
    }

    @Test void reversalsAndQuestionCapFinishAtTestedLevel() {
        assertThat(policy.decide(List.of(batch(1, "N4", 4), batch(2, "N3", 2))).reason()).isEqualTo("ABILITY_RANGE_STABLE");
        assertThat(policy.decide(List.of(batch(1,"N4",4), batch(2,"N3",4), batch(3,"N2",4), batch(4,"N1",4), batch(5,"N1",3))).reason()).isEqualTo("MAX_QUESTIONS_REACHED");
    }

    @Test void rejectsMissingHistoryAndUnknownLevels() {
        assertThatThrownBy(() -> policy.decide(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.decide(List.of(batch(1, "N5", 3)), "N0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.decide(List.of(batch(1, "N0", 4)))).isInstanceOf(IllegalArgumentException.class);
    }
}
