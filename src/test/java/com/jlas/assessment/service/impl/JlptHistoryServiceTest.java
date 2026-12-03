package com.jlas.assessment.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.assessment.dto.JlptHistorySubmitRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JlptHistoryServiceTest {
    @Mock JdbcTemplate jdbc;
    @Mock JlptWeaknessNotebookService notebook;
    private JlptHistoryService service() { return new JlptHistoryService(jdbc, new ObjectMapper(), notebook); }
    private static JlptHistorySubmitRequest request(String id) {
        return new JlptHistorySubmitRequest(id, "N5_2024_07", "EXAM", null, java.util.Map.of(), java.util.Map.of());
    }

    @Test void rejectsInvalidSubmissionIdBeforeQuerying() {
        assertThatThrownBy(() -> service().save(1L, request("invalid")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(jdbc, notebook);
    }

    @Test void rejectsUnknownExam() {
        when(jdbc.queryForList(anyString(), eq("N5_2024_07"))).thenReturn(List.of());
        assertThatThrownBy(() -> service().save(1L, request("c070b388-c0c1-47eb-b0c5-285404b3527c")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test void clampsHistoryPaginationBeforeQuery() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(7L), eq(51), eq(0))).thenReturn(List.of());
        var page = service().list(7L, -3, 500);
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(50);
        assertThat(page.items()).isEmpty();
    }

    @Test void missingHistoryIsOwnerScopedAndNotFound() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(45L), eq(7L))).thenReturn(null);
        assertThatThrownBy(() -> service().detail(7L, 45L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
