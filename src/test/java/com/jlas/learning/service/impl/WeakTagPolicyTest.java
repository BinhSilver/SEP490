package com.jlas.learning.service.impl;

import com.jlas.learning.dto.SkillScore;
import com.jlas.learning.dto.WeaknessEvidence;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class WeakTagPolicyTest {
    private final WeakTagPolicy policy = new WeakTagPolicy(2, new BigDecimal("0.5"));

    @Test void perItemAndGrammarThresholds() {
        assertThat(policy.isWeak(WeaknessEvidence.item("KANJI", "KANJI:x", 1, 1))).isTrue();
        assertThat(policy.isWeak(WeaknessEvidence.item("VOCABULARY", "VOCAB:x", 1, 0))).isFalse();
        assertThat(policy.hasEnoughEvidence(WeaknessEvidence.grammar(1, null, null, 1, 1))).isFalse();
        assertThat(policy.isWeak(WeaknessEvidence.grammar(1, null, null, 2, 1))).isTrue();
        assertThat(policy.isWeak(WeaknessEvidence.grammar(1, null, null, 3, 1))).isFalse();
    }

    @Test void comprehensionRequiresFiveWithFourWrong() {
        assertThat(policy.isWeak(reading(4, 4))).isFalse();
        assertThat(policy.isWeak(reading(5, 3))).isFalse();
        assertThat(policy.isWeak(reading(5, 4))).isTrue();
        assertThat(policy.hasEnoughEvidence(reading(5, 0))).isTrue();
    }

    @Test void lessonCountUsesExactPercentageBoundaries() {
        assertThat(WeakTagPolicy.comprehensionLessonCount(new SkillScore("READING", 0, 0))).isEqualTo(-1);
        assertThat(WeakTagPolicy.comprehensionLessonCount(new SkillScore("READING", 10, 6))).isEqualTo(8);
        assertThat(WeakTagPolicy.comprehensionLessonCount(new SkillScore("READING", 10, 5))).isEqualTo(6);
        assertThat(WeakTagPolicy.comprehensionLessonCount(new SkillScore("READING", 10, 3))).isEqualTo(4);
        assertThat(WeakTagPolicy.comprehensionLessonCount(new SkillScore("READING", 10, 2))).isZero();
    }

    @Test void validatesConfiguration() {
        assertThatThrownBy(() -> new WeakTagPolicy(0, BigDecimal.ONE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WeakTagPolicy(1, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WeakTagPolicy(1, new BigDecimal("1.01"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WeakTagPolicy(1, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(policy.version()).contains("min=2", "ratio=0.5");
    }

    private WeaknessEvidence reading(int assessed, int wrong) {
        return WeaknessEvidence.comprehension("READING", assessed, wrong, null, null, List.of(), null, null, "N5");
    }
}
