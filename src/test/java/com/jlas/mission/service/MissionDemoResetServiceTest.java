package com.jlas.mission.service;

import com.jlas.mission.config.MissionClock;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MissionDemoResetServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final MissionClock clock = new MissionClock(Clock.fixed(Instant.parse("2026-12-03T00:00:00Z"), ZoneOffset.UTC));
    private final CreditAwardWorker worker = mock(CreditAwardWorker.class);
    private final MissionDemoResetService service = new MissionDemoResetService(jdbc, clock, worker);

    @Test
    void resetReversesOnlyMissionLedgerAndClearsAllMissionState() {
        when(jdbc.queryForObject(startsWith("SELECT COALESCE"), eq(Long.class), eq(7L))).thenReturn(12L);
        when(jdbc.queryForObject(startsWith("SELECT credit_balance"), eq(Long.class), eq(7L))).thenReturn(88L);
        when(jdbc.update(startsWith("DELETE FROM user_credit_transaction"), eq(7L))).thenReturn(3);
        clock.shift(Duration.ofDays(2));

        var result = service.reset(7L);

        assertThat(result).containsEntry("ledgerRowsRemoved", 3)
                .containsEntry("creditsReverted", 12L).containsEntry("creditBalance", 88L);
        verify(jdbc).queryForObject(startsWith("SELECT id FROM users"), eq(Long.class), eq(7L));
        verify(jdbc).update(startsWith("UPDATE users SET credit_balance"), eq(12L), eq(7L));
        verify(jdbc).update("DELETE FROM user_notification WHERE user_id = ? AND type = 'STREAK'", 7L);
        verify(jdbc, times(8)).update(matches("DELETE FROM (learning_event_receipt|pending_credit_award|reward_celebration|streak_freeze_day|user_mission|user_daily_progress|user_streaks|user_learning_targets) WHERE user_id = \\?"), eq(7L));
        assertThat(clock.offset()).isZero();
        verify(worker).simulateFailure(false);
    }

    @Test
    void nullLedgerAndBalanceAreReportedAsZero() {
        assertThat(service.reset(7L)).containsEntry("creditsReverted", 0L)
                .containsEntry("creditBalance", 0L);
        verify(jdbc).update(startsWith("UPDATE users SET credit_balance"), eq(0L), eq(7L));
    }
}
