package com.jlas.assessment.service.impl;

import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JlptCuratedStudyTest {
    @Mock JdbcTemplate jdbc;

    @Test void nullCodeDoesNotQueryDatabase() {
        assertThat(new JlptCuratedStudy(jdbc).find(null)).isEmpty();
        verifyNoInteractions(jdbc);
    }

    @Test void databaseRowsAreSeparatedByKindAndMalformedPayloadFails() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, true, false);
        when(rs.getString("item_kind")).thenReturn("GRAMMAR", "VOCABULARY");
        when(rs.getString("payload")).thenReturn("{\"pattern\":\"です\"}", "{\"word\":\"本\"}");
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq("N3_2024_07")))
                .thenAnswer(invocation -> ((ResultSetExtractor<?>) invocation.getArgument(1)).extractData(rs));
        var data = new JlptCuratedStudy(jdbc).find("N3_2024_07").orElseThrow();
        assertThat(data.path("grammar").get(0).path("pattern").asText()).isEqualTo("です");
        assertThat(data.path("vocabulary").get(0).path("word").asText()).isEqualTo("本");
    }

    @Test void missingDatabaseRowsAndUnsupportedCodeHaveNoFallback() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq("N5_2024_07")))
                .thenReturn(java.util.Optional.empty());
        assertThat(new JlptCuratedStudy(jdbc).find("N5_2024_07")).isEmpty();
    }
}
