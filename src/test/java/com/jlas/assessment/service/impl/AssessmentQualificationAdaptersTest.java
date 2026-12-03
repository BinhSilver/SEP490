package com.jlas.assessment.service.impl;

import com.jlas.assessment.entity.AssessmentAttempt;
import com.jlas.assessment.entity.SmartTestSession;
import com.jlas.assessment.repository.AssessmentAttemptRepository;
import com.jlas.assessment.repository.SmartTestSessionRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** AssessmentBrseFoundationAdapter and AssessmentJlptQualificationAdapter. */
class AssessmentQualificationAdaptersTest {
    private final AssessmentAttemptRepository attempts = mock(AssessmentAttemptRepository.class);
    private final SmartTestSessionRepository sessions = mock(SmartTestSessionRepository.class);
    private final AssessmentBrseFoundationAdapter brse = new AssessmentBrseFoundationAdapter(attempts, sessions);

    private void attempt(String type, String status) {
        when(attempts.findByIdAndUserId(5L, 7L)).thenReturn(Optional.of(
                AssessmentAttempt.builder().id(5L).attemptType(type).status(status).build()));
    }

    @Test void brseRejectsEachMissingCondition() {
        assertThat(brse.verify(null, 5L).reasonCode()).isEqualTo("ATTEMPT_NOT_FOUND");
        when(attempts.findByIdAndUserId(5L, 7L)).thenReturn(Optional.empty());
        assertThat(brse.verify(7L, 5L).reasonCode()).isEqualTo("ATTEMPT_NOT_FOUND");
        attempt("JLPT_MOCK", "SUBMITTED");
        assertThat(brse.verify(7L, 5L).reasonCode()).isEqualTo("ATTEMPT_NOT_SMART_TEST");
        attempt("SMART_TEST", "IN_PROGRESS");
        assertThat(brse.verify(7L, 5L).reasonCode()).isEqualTo("ATTEMPT_NOT_SUBMITTED");
        attempt("SMART_TEST", "SUBMITTED");
        when(sessions.findById(5L)).thenReturn(Optional.empty());
        assertThat(brse.verify(7L, 5L).reasonCode()).isEqualTo("SESSION_NOT_FOUND");
        when(sessions.findById(5L)).thenReturn(Optional.of(SmartTestSession.builder().goal("JLPT").build()));
        assertThat(brse.verify(7L, 5L).reasonCode()).isEqualTo("GOAL_MISMATCH");
        when(sessions.findById(5L)).thenReturn(Optional.of(SmartTestSession.builder().goal("BA").build()));
        assertThat(brse.verify(7L, 5L).reasonCode()).isEqualTo("ASSESSED_LEVEL_MISSING");
    }

    @Test void brseQualifiesWithEstimatedLevelOrSelfReportedFallback() {
        attempt("SMART_TEST", "SUBMITTED");
        when(sessions.findById(5L)).thenReturn(Optional.of(SmartTestSession.builder().goal("BA")
                .estimatedOverallLevel("N4").selfReportedLevel("N5").dailyStudyMinutes(30).build()));
        var result = brse.verify(7L, 5L);
        assertThat(result.qualified()).isTrue();
        assertThat(result.assessedLevel()).isEqualTo("N4");
        assertThat(result.dailyStudyMinutes()).isEqualTo(30);
        when(sessions.findById(5L)).thenReturn(Optional.of(SmartTestSession.builder().goal("BA").selfReportedLevel("N5").build()));
        assertThat(brse.verify(7L, 5L).assessedLevel()).isEqualTo("N5");
    }

    @Test void jlptQualificationIsUnavailableUntilMockResultsAreStored() {
        var jlpt = new AssessmentJlptQualificationAdapter();
        assertThat(jlpt.verify(null, 1L, "N5").reasonCode()).isEqualTo("ATTEMPT_NOT_FOUND");
        var result = jlpt.verify(7L, 1L, "N5");
        assertThat(result.qualified()).isFalse();
        assertThat(result.reasonCode()).isEqualTo(AssessmentJlptQualificationAdapter.STORE_UNAVAILABLE);
    }
}
