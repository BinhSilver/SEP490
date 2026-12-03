package com.jlas.learning.pace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathSettingsService;
import com.jlas.mypaths.MyPathsService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.jdbc.core.JdbcTemplate;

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

class LearningPaceServiceTest {
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 2);
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final JpathClock clock = mock(JpathClock.class);
    private final MyPathsService myPaths = mock(MyPathsService.class);
    private final LearningPaceService service = new LearningPaceService(db, clock, mock(JpathSettingsService.class), myPaths,
            new ObjectMapper());

    @BeforeEach void setUp() {
        when(clock.today(7L)).thenReturn(WEDNESDAY);
        Map<String, Object> row = new HashMap<>(Map.of("id", 5L, "pace", 2, "daily_minutes", 30,
                "created_at", LocalDateTime.of(2026, 11, 1, 8, 0)));
        row.put("rest_days", "SUN");
        when(db.queryForList(contains("FROM cpath_user_path"), eq(7L), eq("TRAVEL"))).thenReturn(List.of(row));
        when(myPaths.overview(7L)).thenReturn(Map.of("totalMinutes", 50, "freeMinutes", 60,
                "paths", List.of(Map.of("key", "COMM:TRAVEL", "minutesPerDay", 30))));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void invalidKeyOrMissingPathAreRejected() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.suggestion(7L, "OTHER"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.suggestion(7L, null));
        when(db.queryForList(contains("FROM cpath_user_path"), eq(7L), eq("BA"))).thenReturn(List.of());
        assertCode(ErrorCode.NOT_FOUND, () -> service.suggestion(7L, "COMM:BA"));
    }

    @Test void unfinishedWeekKeepsThePaceAndOffersNoChange() {
        when(db.queryForList(contains("FROM learning_pace_week"), eq("COMM"), eq(5L), eq(MONDAY)))
                .thenReturn(List.of(Map.of("first_score", 95)));
        var advice = service.suggestion(7L, "COMM:TRAVEL");
        assertThat(advice).containsEntry("weekStart", "2026-11-30").containsEntry("weekComplete", false)
                .containsEntry("direction", "KEEP").containsEntry("proposed", 2).containsEntry("available", false)
                .containsEntry("minutesPerDay", 30).containsEntry("totalMinutes", 50).containsEntry("overFreeTime", false)
                .containsEntry("focus", null);
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.decide(7L, "COMM:TRAVEL", true));
        verify(db, never()).update(contains("UPDATE learning_pace_week"), any(Object[].class));
    }

    @Test void lowFirstScoreNamesTheTopicToFocusOn() {
        when(db.queryForList(contains("FROM learning_pace_week"), eq("COMM"), eq(5L), eq(MONDAY)))
                .thenReturn(List.of(Map.of("first_score", 70)));
        when(db.queryForList(contains("cpath_user_week_miss"), eq(String.class), eq(5L), any(), any()))
                .thenReturn(List.of("Mua sắm"));
        assertThat(service.suggestion(7L, "COMM:TRAVEL")).containsEntry("focus", "Ưu tiên ôn chủ đề Mua sắm");
    }

    @Test void manualChangeRecordsTheWeekDecision() {
        service.manualChange(7L, "COMM:TRAVEL");
        verify(db).update(contains("INSERT INTO learning_pace_week"), eq("COMM"), eq(5L), eq(MONDAY));
        verify(db, never()).update(contains("cpath_user_path SET daily_situations"), any(Object[].class));
        verify(db, never()).queryForList(contains("jpath_user_path"), anyString());
    }
}
