package com.jlas.dictionary.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.kanjimap.KanjiNotebookStudyContent;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotebookStudyServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final NotebookStudyService service = new NotebookStudyService(jdbc, mock(KanjiNotebookStudyContent.class));

    @BeforeEach @SuppressWarnings("unchecked")
    void setUp() {
        when(jdbc.queryForObject(contains("notebook_type IN ('PERSONAL','CUSTOM','WEAKNESS')"), eq(Integer.class), eq(3L), eq(7L)))
                .thenReturn(1);
        when(jdbc.query(contains("user_notebook_study_setting"), any(RowMapper.class), eq(3L))).thenReturn(List.of(10));
    }

    private void count(String sqlPart, int value) {
        when(jdbc.queryForObject(contains(sqlPart), eq(Integer.class), any(Object[].class))).thenReturn(value);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void notebookMustBelongToLoggedInUser() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> service.next(null, 3L));
        when(jdbc.queryForObject(contains("notebook_type IN"), eq(Integer.class), eq(4L), eq(7L))).thenReturn(0);
        assertCode(ErrorCode.NOT_FOUND, () -> service.next(7L, 4L));
    }

    @Test void dailyNewLimitAcceptsOnlyOfferedOptions() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.updateDailyNewLimit(7L, 3L, 15));
        assertThat(service.updateDailyNewLimit(7L, 3L, 50)).isEqualTo(50);
        verify(jdbc).update(contains("user_notebook_study_setting"), eq(3L), eq(50));
    }

    @Test void ratingValidatesRatingAndMembership() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.rate(7L, 3L, 5L, "MAYBE"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.rate(7L, 3L, 5L, null));
        count("FROM user_notebook_entry WHERE notebook_id=? AND vocabulary_id=?", 0);
        assertCode(ErrorCode.NOT_FOUND, () -> service.rate(7L, 3L, 5L, "GOOD"));
    }

    @Test @SuppressWarnings("unchecked")
    void newCardIsRefusedOnceTheDailyAllowanceIsUsed() {
        count("FROM user_notebook_entry WHERE notebook_id=? AND vocabulary_id=?", 1);
        when(jdbc.query(contains("FROM user_notebook_review WHERE notebook_id=? AND vocabulary_id=?"), any(RowMapper.class),
                eq(3L), eq(5L))).thenReturn(List.of());
        count("user_notebook_review WHERE notebook_id=? AND first_seen_at>=?", 6);
        count("user_notebook_kanji WHERE notebook_id=? AND first_seen_at>=?", 4);
        assertCode(ErrorCode.CONFLICT, () -> service.rate(7L, 3L, 5L, "GOOD"));
        verify(jdbc, never()).update(contains("INSERT INTO user_notebook_review"), any(Object[].class));
    }

    @Test @SuppressWarnings("unchecked")
    void firstRatingOfANewCardSchedulesIt() {
        count("FROM user_notebook_entry WHERE notebook_id=? AND vocabulary_id=?", 1);
        when(jdbc.query(contains("FROM user_notebook_review WHERE notebook_id=? AND vocabulary_id=?"), any(RowMapper.class),
                eq(3L), eq(5L))).thenReturn(List.of());
        count("first_seen_at>=?", 0);
        var schedule = service.rate(7L, 3L, 5L, "EASY");
        assertThat(schedule.rating()).isEqualTo("EASY");
        assertThat(schedule.intervalDays()).isEqualTo(1);
        verify(jdbc).update(contains("INSERT INTO user_notebook_review"), eq(3L), eq(5L), any(), any());
        verify(jdbc).update(contains("UPDATE user_notebook_review SET"), any(Object[].class));
    }

    @Test @SuppressWarnings("unchecked")
    void missingKanjiCannotBeRated() {
        when(jdbc.query(contains("FROM user_notebook_kanji WHERE notebook_id=? AND kanji_character=?"), any(RowMapper.class),
                eq(3L), eq("日"))).thenReturn(List.of());
        assertCode(ErrorCode.NOT_FOUND, () -> service.rateKanji(7L, 3L, "日", "GOOD"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
