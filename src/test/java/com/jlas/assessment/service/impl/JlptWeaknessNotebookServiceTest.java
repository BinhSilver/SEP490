package com.jlas.assessment.service.impl;

import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JlptWeaknessNotebookServiceTest {
    @Mock JdbcTemplate jdbc;
    @InjectMocks JlptWeaknessNotebookService service;

    private void question(Integer correct, Long vocabulary, String part) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("correct_option")).thenReturn(correct);
        if (correct != null) when(rs.getInt("correct_option")).thenReturn(correct);
        when(rs.getObject("target_vocabulary_id")).thenReturn(vocabulary);
        if (vocabulary != null) when(rs.getLong("target_vocabulary_id")).thenReturn(vocabulary);
        when(rs.getString("part_code")).thenReturn(part);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(99L))).thenAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        });
    }

    @Test void savesOnlyServerVerifiedWrongVocabularyAnswer() throws Exception {
        question(2, 123L, "vocabulary");
        assertThat(service.recordWrongAnswer(7L, 99L, 1)).isTrue();
        verify(jdbc).update(contains("INSERT INTO user_notebook("), eq(7L), eq(7L));
        verify(jdbc).update(contains("INSERT IGNORE INTO user_notebook_entry"), eq(123L), eq(7L));
    }

    @Test void ignoresMissingQuestion() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(99L))).thenReturn(List.of());
        assertThat(service.recordWrongAnswer(7L, 99L, 1)).isFalse();
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test void ignoresCorrectAnswerAndNonVocabularyQuestion() throws Exception {
        question(2, 123L, "vocabulary");
        assertThat(service.recordWrongAnswer(7L, 99L, 2)).isFalse();
        question(2, 123L, "grammar");
        assertThat(service.recordWrongAnswer(7L, 99L, 1)).isFalse();
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test void ignoresQuestionWithoutMappedVocabularyOrAnswerKey() throws Exception {
        question(2, null, "vocabulary");
        assertThat(service.recordWrongAnswer(7L, 99L, 1)).isFalse();
        question(null, 123L, "vocabulary");
        assertThat(service.recordWrongAnswer(7L, 99L, 1)).isFalse();
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
