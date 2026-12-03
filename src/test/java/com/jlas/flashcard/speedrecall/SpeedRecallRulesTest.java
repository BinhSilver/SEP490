package com.jlas.flashcard.speedrecall;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SpeedRecallRulesTest {
    @Test void normalizesAndChecksEligibleKanjiReading() {
        assertThat(SpeedRecallRules.normalize(null)).isEmpty();
        assertThat(SpeedRecallRules.normalize("  Ａ  ")).isEqualTo("A");
        assertThat(SpeedRecallRules.eligible("学校", "ガッコウ")).isTrue();
        assertThat(SpeedRecallRules.eligible("がっこう", "がっこう")).isFalse();
        assertThat(SpeedRecallRules.eligible("学校", "gakkou")).isFalse();
        assertThat(SpeedRecallRules.eligible("漢".repeat(501), "か")).isFalse();
        assertThat(SpeedRecallRules.eligible("漢", "か".repeat(256))).isFalse();
    }

    @Test void streakThresholdsAndScoringBoundaries() {
        assertThat(SpeedRecallRules.timeLimit(4)).isEqualTo(6000);
        assertThat(SpeedRecallRules.timeLimit(5)).isEqualTo(5000);
        assertThat(SpeedRecallRules.timeLimit(10)).isEqualTo(4000);
        assertThat(SpeedRecallRules.timeLimit(20)).isEqualTo(3000);
        assertThat(SpeedRecallRules.timeLimit(20, 15)).isEqualTo(15000);
        assertThat(SpeedRecallRules.score(0, 6000, 0)).isEqualTo(155);
        assertThat(SpeedRecallRules.score(6000, 6000, 19)).isEqualTo(200);
        assertThat(SpeedRecallRules.score(7000, 6000, 0)).isEqualTo(105);
    }
}
