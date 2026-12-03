package com.jlas.assessment.service.impl;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JlptServiceImplTest {
    @Mock JdbcTemplate jdbc;
    @Mock JlptLocalAudio localAudio;
    private JlptServiceImpl service() { return new JlptServiceImpl(jdbc, localAudio); }

    @Test void mapsPracticeTypesToTheirSections() {
        assertThat(JlptServiceImpl.sectionForType("LISTENING_QUICK_RESPONSE")).isEqualTo("listening");
        assertThat(JlptServiceImpl.sectionForType("READING_SHORT")).isEqualTo("reading");
        assertThat(JlptServiceImpl.sectionForType("INFO_RETRIEVAL")).isEqualTo("reading");
        assertThat(JlptServiceImpl.sectionForType("SENTENCE_COMPOSITION")).isEqualTo("grammar");
        assertThat(JlptServiceImpl.sectionForType("KANJI_READING")).isEqualTo("vocabulary");
    }

    @Test void rejectsPracticeTypeOutsideRequestedSectionBeforeQuery() {
        assertThatThrownBy(() -> service().practiceQuestions("N5", "grammar", "READING_SHORT", 10))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(jdbc, localAudio);
    }

    @Test void rejectsDisabledPracticeType() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("N5"), eq("GRAMMAR_FORM")))
                .thenReturn(false);
        assertThatThrownBy(() -> service().practiceQuestions("N5", "grammar", "GRAMMAR_FORM", 10))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test void rejectsMissingExamByCode() {
        when(jdbc.queryForList(anyString(), eq("N5_2024_07"))).thenReturn(List.of());
        assertThatThrownBy(() -> service().getExam("N5_2024_07"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
