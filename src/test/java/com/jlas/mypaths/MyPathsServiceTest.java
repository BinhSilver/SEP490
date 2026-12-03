package com.jlas.mypaths;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.cpath.CpathService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathDailyPlanService;
import com.jlas.jlptpath.service.JpathPathService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MyPathsServiceTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final CpathService comm = mock(CpathService.class);
    private final JpathPathService jpath = mock(JpathPathService.class);
    private final MyPathsService service = new MyPathsService(db, comm, jpath, mock(JpathDailyPlanService.class),
            mock(MyPathsNotifier.class), mock(JpathClock.class));

    @AfterEach void clear() { MyPathsGoalFilter.clear(); }

    private void jlptStatus(String status) {
        when(db.queryForList(contains("SELECT status FROM jpath_user_path"), eq(String.class), eq(7L)))
                .thenReturn(status == null ? List.of() : List.of(status));
    }

    private static void assertNotFound(Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.MY_PATH_NOT_FOUND));
    }

    @Test void communicationShareIsOneToFourSituationsOfFifteenMinutes() {
        assertThat(MyPathsService.commShare(60, 30)).isEqualTo(2);
        assertThat(MyPathsService.commShare(30, 30)).isEqualTo(1);
        assertThat(MyPathsService.commShare(200, 0)).isEqualTo(4);
        assertThat(MyPathsService.commShare(44, -10)).isEqualTo(2);
    }

    @Test void commGoalAcceptsOnlyCommKeysWithValidGoal() {
        assertThat(MyPathsService.commGoal("COMM:travel")).isEqualTo("TRAVEL");
        assertNotFound(() -> MyPathsService.commGoal("JLPT"));
        assertNotFound(() -> MyPathsService.commGoal("COMM:bad goal"));
        assertNotFound(() -> MyPathsService.commGoal(null));
    }

    @Test void shareFreeTimeChangesCommPaceOnlyWithOneActiveCommPathAndJlpt() {
        var view = Map.<String, Object>of("freeMinutes", 60, "paths", List.of(
                Map.of("status", "ACTIVE", "kind", "JLPT", "minutesPerDay", 30),
                Map.of("status", "ACTIVE", "kind", "COMM", "minutesPerDay", 15)));
        assertThat(service.shareFreeTime(7L, view)).isTrue();
        verify(comm).setDaily(7L, Map.of("dailySituations", 2));

        var alreadyRight = Map.<String, Object>of("freeMinutes", 60, "paths", List.of(
                Map.of("status", "ACTIVE", "kind", "JLPT", "minutesPerDay", 30),
                Map.of("status", "ACTIVE", "kind", "COMM", "minutesPerDay", 30)));
        assertThat(service.shareFreeTime(7L, alreadyRight)).isFalse();
        var noJlpt = Map.<String, Object>of("freeMinutes", 60, "paths", List.of(
                Map.of("status", "ACTIVE", "kind", "COMM", "minutesPerDay", 15)));
        assertThat(service.shareFreeTime(7L, noJlpt)).isFalse();
        var noFreeTime = new java.util.HashMap<String, Object>(Map.of("paths", List.of()));
        noFreeTime.put("freeMinutes", null);
        assertThat(service.shareFreeTime(7L, noFreeTime)).isFalse();
    }

    @Test void pathCountCapsJlptAtOneAndSurvivesMissingTables() {
        when(db.queryForObject(contains("FROM jpath_user_path"), eq(Integer.class), eq(7L))).thenReturn(2);
        when(db.queryForObject(contains("FROM cpath_user_path"), eq(Integer.class), eq(7L))).thenReturn(2);
        assertThat(service.pathCount(7L)).isEqualTo(3);
        when(db.queryForObject(contains("FROM jpath_user_path"), eq(Integer.class), eq(7L)))
                .thenThrow(new QueryTimeoutException("no table"));
        assertThat(service.pathCount(7L)).isEqualTo(2);
    }

    @Test void pauseAndResumeJlptRequireMatchingStatus() {
        jlptStatus("PAUSED");
        assertNotFound(() -> service.pause(7L, "JLPT"));
        assertThat(service.resume(7L, "JLPT", "JLPT")).isEqualTo("Lộ trình JLPT");
        verify(comm).makeRoomFor(7L, null);
        verify(jpath).resumePaused(7L);

        jlptStatus("ACTIVE");
        assertThat(service.jlptActive(7L)).isTrue();
        assertThat(service.pause(7L, "JLPT")).isEqualTo("Lộ trình JLPT");
        verify(jpath).pauseForGoalChange(7L);
        assertNotFound(() -> service.resume(7L, "JLPT", null));
    }

    @Test void pauseAndResumeCommunicationPathUseGoal() {
        when(comm.pauseGoal(7L, "TRAVEL")).thenReturn(true, false);
        when(comm.myPathsRows(7L)).thenReturn(List.of(Map.of("key", "COMM:TRAVEL", "title", "Du lịch")));
        assertThat(service.pause(7L, "COMM:TRAVEL")).isEqualTo("Du lịch");
        assertNotFound(() -> service.pause(7L, "COMM:TRAVEL"));
        when(comm.resumeGoal(7L, "TRAVEL", "JLPT")).thenReturn(null);
        assertNotFound(() -> service.resume(7L, "COMM:TRAVEL", "JLPT"));
        assertThat(service.titleOf(7L, "COMM:OTHER")).isEqualTo("COMM:OTHER");
    }

    @Test void commKeyUsesBodyGoalThenRequestGoalThenNewestActivePath() {
        assertThat(service.commKey(7L, Map.of("goal", "travel"))).isEqualTo("COMM:TRAVEL");
        MyPathsGoalFilter.use("BA");
        assertThat(service.commKey(7L, null)).isEqualTo("COMM:BA");
        MyPathsGoalFilter.clear();
        when(db.queryForList(contains("FROM cpath_user_path"), eq(String.class), eq(7L))).thenReturn(List.of("DAILY_LIFE"));
        assertThat(service.commKey(7L, Map.of())).isEqualTo("COMM:DAILY_LIFE");
        when(db.queryForList(contains("FROM cpath_user_path"), eq(String.class), eq(7L))).thenReturn(List.of());
        assertThat(service.commKey(7L, null)).isNull();
        verify(comm, never()).setDaily(anyLong(), any());
        verify(db, never()).update(anyString());
    }
}
