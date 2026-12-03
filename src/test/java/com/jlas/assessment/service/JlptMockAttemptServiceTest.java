package com.jlas.assessment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.assessment.dto.JlptExamResponse;
import com.jlas.assessment.dto.JlptMockSubmissionRequest;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JlptMockAttemptServiceTest {
    @Mock JlptService exams;
    @Mock JdbcTemplate jdbc;
    private JlptMockAttemptService service() { return new JlptMockAttemptService(exams, jdbc, new ObjectMapper()); }

    private JlptExamResponse exam(String level, int count) {
        List<JlptExamResponse.Question> questions = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            questions.add(new JlptExamResponse.Question(i, i, "Question " + i, null, null,
                    "KANJI_READING", 1, null, null, null, null, null, null, List.of(), List.of(), null));
        }
        var mondai = new JlptExamResponse.Mondai(1L, 1, "", "", null, questions, List.of());
        var part = new JlptExamResponse.Part(1L, "vocabulary", "Vocabulary", 30, List.of(mondai));
        return new JlptExamResponse("MOCK", "Mock", level, null, null, null, List.of(part));
    }

    private void generatedId() {
        when(jdbc.update(any(PreparedStatementCreator.class), any(KeyHolder.class))).thenAnswer(invocation -> {
            KeyHolder holder = invocation.getArgument(1);
            holder.getKeyList().add(Map.of("id", 44L));
            return 1;
        });
    }

    @Test void refusesExamWithNoGradableQuestions() {
        when(exams.getExam("MOCK")).thenReturn(exam("N5", 0));
        assertThatThrownBy(() -> service().submit(7L, new JlptMockSubmissionRequest("MOCK", Map.of())))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BLOCKED_CONTENT));
        verifyNoInteractions(jdbc);
    }

    @Test void gradesAgainstServerKeysAndAppliesN5PassingBoundary() {
        when(exams.getExam("MOCK")).thenReturn(exam("N5", 9));
        generatedId();
        Map<Long, Integer> justBelow = new HashMap<>();
        Map<Long, Integer> at = new HashMap<>();
        for (long id = 1; id <= 9; id++) {
            justBelow.put(id, id <= 3 ? 1 : 2);
            at.put(id, id <= 4 ? 1 : 2);
        }
        var failed = service().submit(7L, new JlptMockSubmissionRequest("MOCK", justBelow));
        var passed = service().submit(7L, new JlptMockSubmissionRequest("MOCK", at));
        assertThat(failed.correctCount()).isEqualTo(3);
        assertThat(failed.passed()).isFalse();
        assertThat(passed.correctCount()).isEqualTo(4);
        assertThat(passed.passed()).isTrue();
        assertThat(passed.sections().get("vocabulary").passed()).isTrue();
        verify(jdbc, times(2)).update(contains("INSERT INTO jlpt_mock_attempt"), eq(44L), eq("MOCK"), eq("N5"),
                anyString(), anyInt(), eq(9), anyInt(), anyBoolean(), anyString(), anyString());
    }

    @Test void latestPassingEvidenceRequiresLatestSubmissionToPass() {
        // The lookup is owner and level scoped; an absent latest attempt does not qualify.
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.ResultSetExtractor.class), eq(7L), eq("N5")))
                .thenReturn(null);
        assertThat(service().hasPassingAttempt(7L, "N5")).isFalse();
    }
}
