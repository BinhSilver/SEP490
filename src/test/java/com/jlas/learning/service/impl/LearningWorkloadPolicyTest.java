package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.enums.LearningMemberType;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.jlas.learning.enums.LearningActivityType.*;

class LearningWorkloadPolicyTest {
    private final LearningWorkloadPolicy policy = new LearningWorkloadPolicy();

    @Test void estimatesQuizBatchesAndMemberLimits() {
        assertThat(policy.estimateMinutes(VOCABULARY, 0)).isZero();
        assertThat(policy.estimateMinutes(VOCABULARY, 1)).isEqualTo(4);
        assertThat(policy.estimateMinutes(VOCABULARY, 10)).isEqualTo(8);
        assertThat(policy.estimateMinutes(VOCABULARY, 11)).isEqualTo(12);
        assertThat(policy.estimateMinutes(KANJI, 1)).isEqualTo(4);
        assertThat(policy.estimateMinutes(GRAMMAR, 3)).isEqualTo(6);
        assertThat(policy.estimateMinutes(DIALOGUE, 3)).isEqualTo(2);
        assertThat(policy.maxMembersPerActivity(VOCABULARY, 4)).isEqualTo(2);
        assertThat(policy.maxMembersPerActivity(GRAMMAR, 6)).isEqualTo(3);
    }

    @Test void partitionsDistinctIdsEvenlyAndHonorsCap() {
        assertThat(policy.partition(VOCABULARY, List.of(1L, 2L, 2L, 3L, 4L), 10, 2))
                .containsExactly(List.of(1L, 2L), List.of(3L, 4L));
        assertThat(policy.partition(VOCABULARY, List.of(), 10)).isEmpty();
        assertThatThrownBy(() -> policy.partition(VOCABULARY, List.of(1L, 2L, 3L), 10, 2))
                .isInstanceOf(ApiException.class);
    }

    @Test void rejectsInvalidInputAndComprehensionTiming() {
        assertThatThrownBy(() -> new LearningWorkloadPolicy.ActivityPlan(null, LearningMemberType.VOCABULARY_ENTRY, List.of(1L), 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.estimateMinutes(null, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.estimateMinutes(READING, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.maxMembersPerActivity(VOCABULARY, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.partition(VOCABULARY, null, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.partition(VOCABULARY, List.of(1L), 10, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
