package com.jlas.learning.service.impl;

import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.enums.LearningMemberType;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ComprehensionWorkloadPolicyTest {
    private final ComprehensionWorkloadPolicy policy = new ComprehensionWorkloadPolicy();

    @Test void readingAndListeningKeepCanonicalOrderAndChargeThreeMinutesPerQuestion() {
        for (var type : List.of(LearningActivityType.READING, LearningActivityType.LISTENING)) {
            var plan = policy.plan(type, List.of(3L, 1L, 3L, 2L));
            assertThat(plan.activityType()).isEqualTo(type);
            assertThat(plan.memberType()).isEqualTo(LearningMemberType.COMPREHENSION_QUESTION);
            assertThat(plan.memberIds()).containsExactly(3L, 1L, 2L);
            assertThat(plan.estimatedMinutes()).isEqualTo(9);
        }
    }

    @Test void audioClipRemainsAtomicWithFifteenMinuteEstimate() {
        var plan = policy.planAudioClip(List.of(1L, 2L, 1L));
        assertThat(plan.activityType()).isEqualTo(LearningActivityType.LISTENING);
        assertThat(plan.memberIds()).containsExactly(1L, 2L);
        assertThat(plan.estimatedMinutes()).isEqualTo(15);
    }

    @Test void rejectsUnsupportedTypeAndMissingCanonicalIds() {
        assertThatThrownBy(() -> policy.plan(LearningActivityType.GRAMMAR, List.of(1L)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.plan(null, List.of(1L)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.plan(LearningActivityType.READING, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.plan(LearningActivityType.READING, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.planAudioClip(Arrays.asList(1L, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
