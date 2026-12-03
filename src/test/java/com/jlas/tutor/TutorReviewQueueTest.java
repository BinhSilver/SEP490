package com.jlas.tutor;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TutorReviewQueueTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TutorReviewQueue queue = new TutorReviewQueue(jdbc);

    @Test void firstJapaneseWordGroupsQuestionsByWord() {
        assertThat(TutorReviewQueue.firstJapanese("Phân biệt 勉強 và 学習 thế nào?")).isEqualTo("勉強");
        assertThat(TutorReviewQueue.firstJapanese("từ は là gì")).isNull();
        assertThat(TutorReviewQueue.firstJapanese(null)).isNull();
    }

    @Test @SuppressWarnings("unchecked")
    void answerListFiltersBySearchAndPages() {
        when(jdbc.queryForObject(contains("FROM tutor_ai_answer"), eq(Long.class), any(Object[].class))).thenReturn(12L);
        when(jdbc.query(contains("FROM tutor_ai_answer"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        var page = queue.list(TutorReviewQueue.KIND_ANSWER, "PENDING", " 勉強 ", 2, 5);
        assertThat(page.total()).isEqualTo(12L);
        verify(jdbc).query(contains("LIMIT 5 OFFSET 10"), any(RowMapper.class), eq("PENDING"), eq("%勉強%"), eq("%勉強%"));
    }

    @Test @SuppressWarnings("unchecked")
    void antonymListUsesSuggestionTable() {
        when(jdbc.queryForObject(contains("FROM tutor_antonym_suggestion"), eq(Long.class), any(Object[].class))).thenReturn(0L);
        when(jdbc.query(contains("FROM tutor_antonym_suggestion"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        assertThat(queue.list(TutorReviewQueue.KIND_ANTONYM, "APPROVED", null, 0, 20).items()).isEmpty();
        verify(jdbc).queryForObject(contains("FROM tutor_antonym_suggestion"), eq(Long.class), eq("APPROVED"));
    }

    @Test void updatesReportWhetherARowExisted() {
        when(jdbc.update(contains("tutor_ai_answer"), eq("APPROVED"), eq(null), eq(3L))).thenReturn(1);
        assertThat(queue.updateAnswer(3L, "APPROVED", null)).isTrue();
        when(jdbc.update(contains("tutor_antonym_suggestion"), eq("REJECTED"), eq(9L), eq(4L))).thenReturn(0);
        assertThat(queue.updateAntonym(4L, "REJECTED", 9L)).isFalse();
    }

    @Test void dictionaryEntryLookupTrimsAndReturnsFirstPublishedId() {
        when(jdbc.queryForList(contains("FROM vocabulary_entry"), eq(Long.class), eq("高い"))).thenReturn(List.of(5L));
        assertThat(queue.dictionaryEntryId(" 高い ")).isEqualTo(5L);
        when(jdbc.queryForList(contains("FROM vocabulary_entry"), eq(Long.class), eq("x"))).thenReturn(List.of());
        assertThat(queue.dictionaryEntryId("x")).isNull();
    }
}
