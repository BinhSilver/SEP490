package com.jlas.learning.service.impl;

import com.jlas.mission.service.DailyGoalPlanPort.Activity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LearningDailyGoalPlanAdapterTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 3);
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final LearningDailyGoalPlanAdapter adapter = new LearningDailyGoalPlanAdapter(db);

    private void count(String sqlPart, long value) {
        when(db.queryForObject(contains(sqlPart), eq(Number.class), any(Object[].class))).thenReturn(value);
    }

    @Test void sumsJlptAndCommunicationActivityForTheDay() {
        count("SUM(LEAST(COALESCE(elapsed_ms", 25 * 60_000L);
        count("FROM cpath_user_situation u JOIN cpath_user_path p ON p.id = u.path_id WHERE p.user_id = ? AND u.done_at", 2);
        count("action = 'FIRST_RATE'", 10);
        count("i.kind = 'PHRASE'", 6);
        count("i.kind = 'WORD'", 4);
        count("cpath_user_core", 3);
        count("jpath_check_set", 1);
        count("cpath_user_goal_test", 1);
        var activity = adapter.activity(7L, DAY, ZoneId.of("Asia/Ho_Chi_Minh"));
        assertThat(activity.vocabulary()).isEqualTo(10 + 6 + 4 + 3);
        assertThat(activity.quizzes()).isEqualTo(1 + 2 + 1);
        assertThat(activity.minutes()).isEqualTo(25 + 2 * 15);
    }

    @Test void learnerZoneShiftsTheDayWindowIntoServerTime() {
        adapter.activity(7L, DAY, ZoneId.of("UTC"));
        verify(db).queryForObject(contains("jpath_check_set"), eq(Number.class), eq(7L),
                eq(LocalDateTime.of(2026, 12, 3, 7, 0)), eq(LocalDateTime.of(2026, 12, 4, 7, 0)));
    }

    @Test void missingInputsAndFailingQueriesCountAsZero() {
        assertThat(adapter.activity(null, DAY, null)).isEqualTo(Activity.NONE);
        assertThat(adapter.activity(7L, null, null)).isEqualTo(Activity.NONE);
        when(db.queryForObject(anyString(), eq(Number.class), any(Object[].class))).thenThrow(new QueryTimeoutException("x"));
        assertThat(adapter.activity(7L, DAY, null)).isEqualTo(Activity.NONE);
        assertThat(adapter.resolve(7L)).isEmpty();
    }
}
