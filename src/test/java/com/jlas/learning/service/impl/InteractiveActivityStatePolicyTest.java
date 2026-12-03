package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.learning.entity.UserLearningPathItem;
import com.jlas.learning.enums.LearningActivityState;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InteractiveActivityStatePolicyTest {
    @Test void lockedActivityCannotBeLearned() {
        var item = UserLearningPathItem.builder().activityState(LearningActivityState.LOCKED).build();
        assertThatThrownBy(() -> InteractiveActivityStatePolicy.requireUnlocked(item))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        org.assertj.core.api.Assertions.assertThat(ex.getErrorCode())
                                .isEqualTo(ErrorCode.PREREQUISITE_NOT_MET));
    }

    @Test void everyNonLockedStatePassesTheUnlockGuard() {
        for (var state : LearningActivityState.values()) {
            if (state == LearningActivityState.LOCKED) continue;
            var item = UserLearningPathItem.builder().activityState(state).build();
            assertThatCode(() -> InteractiveActivityStatePolicy.requireUnlocked(item)).doesNotThrowAnyException();
        }
    }
}
