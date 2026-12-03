package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.learning.service.OnyomiCourseService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OnyomiLessonAccessPolicyTest {
    @Mock OnyomiCourseService courseService;
    @InjectMocks OnyomiLessonAccessPolicy policy;

    @Test void unlockedLessonAndFinalAreAccessible() {
        assertThatCode(() -> policy.checkLesson(7L, 11L)).doesNotThrowAnyException();
        assertThatCode(() -> policy.checkUnitFinal(7L, 13L)).doesNotThrowAnyException();
        verify(courseService).isLessonLocked(7L, 11L);
        verify(courseService).isFinalLocked(7L, 13L);
    }

    @Test void lockedLessonAndFinalRejectWithForbidden() {
        when(courseService.isLessonLocked(7L, 11L)).thenReturn(true);
        when(courseService.isFinalLocked(7L, 13L)).thenReturn(true);
        assertThatThrownBy(() -> policy.checkLesson(7L, 11L))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        org.assertj.core.api.Assertions.assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatThrownBy(() -> policy.checkUnitFinal(7L, 13L))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        org.assertj.core.api.Assertions.assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    @Test void courseLessonCannotBeCompletedManually() {
        when(courseService.isCourseLesson(11L)).thenReturn(true);
        assertThatThrownBy(() -> policy.checkManualCompletion(7L, 11L))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        org.assertj.core.api.Assertions.assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatCode(() -> policy.checkManualCompletion(7L, 12L)).doesNotThrowAnyException();
        verify(courseService).isCourseLesson(12L);
    }
}
