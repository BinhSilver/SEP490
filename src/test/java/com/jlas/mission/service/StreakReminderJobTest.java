package com.jlas.mission.service;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class StreakReminderJobTest {
    @Test
    void scansOneBoundedBatch() {
        StreakService streaks = mock(StreakService.class);
        new StreakReminderJob(streaks).remind();
        verify(streaks).remindAtRiskStreaks(500);
    }
}
