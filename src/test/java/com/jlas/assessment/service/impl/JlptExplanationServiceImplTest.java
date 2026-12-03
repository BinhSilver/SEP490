package com.jlas.assessment.service.impl;

import com.jlas.assessment.dto.JlptExplanationRequest;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JlptExplanationServiceImplTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final HttpClient http = mock(HttpClient.class);

    private JlptExplanationServiceImpl service(String key) {
        var service = new JlptExplanationServiceImpl(jdbc);
        ReflectionTestUtils.setField(service, "apiKey", key);
        ReflectionTestUtils.setField(service, "apiBaseUrl", "https://ai.test/v1/");
        ReflectionTestUtils.setField(service, "siteUrl", "http://localhost");
        ReflectionTestUtils.setField(service, "model", "m");
        ReflectionTestUtils.setField(service, "httpClient", http);
        return service;
    }

    private void question(Integer correct) {
        Map<String, Object> row = new HashMap<>(Map.of("id", 1L, "question_text", "学生は何人ですか", "mondai_id", 3L,
                "format_code", "KANJI_READING", "part_code", "VOCAB"));
        row.put("correct_option", correct);
        when(jdbc.queryForList(contains("FROM jlpt_question q"), eq(1L))).thenReturn(List.of(row));
        when(jdbc.queryForList(contains("FROM jlpt_option"), eq(1L))).thenReturn(List.of(
                Map.of("option_number", 1, "option_text", "がくせい"), Map.of("option_number", 2, "option_text", "がっこう")));
        when(jdbc.queryForList(contains("jlpt_transcript_segment"), eq(3L), eq(1L))).thenReturn(List.of());
        when(jdbc.queryForList(contains("FROM kanji"), any(Object[].class))).thenReturn(List.of(
                Map.of("kanji_character", "学", "han_viet", "HỌC")));
    }

    @SuppressWarnings("unchecked")
    private void aiReplies(int status, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    }

    @Test void unknownQuestionOrMissingAnswerKeyAreErrors() {
        when(jdbc.queryForList(contains("FROM jlpt_question q"), eq(9L))).thenReturn(List.of());
        assertThatThrownBy(() -> service("").explain(new JlptExplanationRequest(9L, 1)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        question(null);
        assertThatThrownBy(() -> service("").explain(new JlptExplanationRequest(1L, 1)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    @Test void withoutKeyGivesRuleBasedFallbackNamingTheCorrectOption() {
        question(1);
        var response = service(" ").explain(new JlptExplanationRequest(1L, 2));
        assertThat(response.aiGenerated()).isFalse();
        assertThat(response.correct()).isFalse();
        assertThat(response.correctChoice()).isEqualTo(1);
        assertThat(response.explanation()).startsWith("Đáp án đúng: 1 - がくせい.");
    }

    @Test @SuppressWarnings("unchecked")
    void aiExplanationIncludesHanVietReferenceAndIsCached() throws Exception {
        question(1);
        aiReplies(200, "{\"choices\":[{\"message\":{\"content\":\" Đáp án đúng: 1 \"}}]}");
        var service = service("sk-test");
        var first = service.explain(new JlptExplanationRequest(1L, 1));
        assertThat(first.aiGenerated()).isTrue();
        assertThat(first.correct()).isTrue();
        assertThat(first.explanation()).isEqualTo("Đáp án đúng: 1");
        assertThat(service.explain(new JlptExplanationRequest(1L, 1))).isSameAs(first);
        verify(http, times(1)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        verify(jdbc).queryForList(contains("FROM kanji"), any(Object[].class));
    }

    @Test void aiErrorFallsBackSoPracticeKeepsWorking() throws Exception {
        question(1);
        aiReplies(500, "oops");
        var response = service("sk-test").explain(new JlptExplanationRequest(1L, null));
        assertThat(response.aiGenerated()).isFalse();
        assertThat(response.correct()).isFalse();
        verify(jdbc, times(1)).queryForList(contains("FROM jlpt_option"), eq(1L));
        verify(jdbc, org.mockito.Mockito.never()).update(anyString());
    }
}
