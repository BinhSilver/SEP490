package com.jlas.mission.service.impl;

import com.jlas.mission.config.MissionClock;
import com.jlas.mission.config.MissionProperties;
import com.jlas.mission.dto.LearningTargetsRequest;
import com.jlas.mission.entity.UserDailyProgress;
import com.jlas.mission.repository.MissionJdbcRepository;
import com.jlas.mission.repository.UserDailyProgressRepository;
import com.jlas.mission.repository.UserLearningTargetsRepository;
import com.jlas.mission.service.CreditAwardService;
import com.jlas.mission.service.DailyGoalPlanPort;
import com.jlas.mission.service.StreakService;
import com.jlas.mission.service.UserZoneService;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DailyGoalServiceImplTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 3);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    @Mock UserDailyProgressRepository progress;
    @Mock UserLearningTargetsRepository targets;
    @Mock MissionJdbcRepository jdbc;
    @Mock CreditAwardService awards;
    @Mock StreakService streaks;
    @Mock UserZoneService zones;
    @Mock DailyGoalPlanPort plan;
    DailyGoalServiceImpl service;

    @BeforeEach
    void setUp() {
        MissionClock clock = new MissionClock(Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZONE));
        service = new DailyGoalServiceImpl(progress, targets, jdbc, awards, streaks, zones, clock,
                new MissionProperties("Asia/Ho_Chi_Minh", 5, 50, 2, 7, 60000, false), plan);
    }

    @Test
    void addActivityClampsNegativeValuesAndCompletesAtExactTargets() {
        UserDailyProgress row = UserDailyProgress.builder().progressDate(DAY).build();
        when(progress.findForUpdate(7L, DAY)).thenReturn(Optional.of(row));
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        service.addActivity(7L, DAY, 15, 1, 20);
        assertThat(row.getVocabularyLearned()).isEqualTo(15);
        assertThat(row.getTargetCompletedAt()).isNotNull();
        verify(awards).enqueue(eq(7L), eq(5), eq(CreditReason.DAILY_GOAL_REWARD), eq("DAILY_GOAL"),
                eq(DAY.toEpochDay()), anyString(), eq("DAILY_GOAL"), anyString(), isNull());
        verify(streaks).recordCompletion(7L, DAY);
        service.addActivity(7L, DAY, -10, -2, -5);
        assertThat(row.getVocabularyLearned()).isEqualTo(15);
        verify(awards, times(1)).enqueue(anyLong(), anyInt(), any(), anyString(), anyLong(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void incompleteActivitySavesCountersWithoutAward() {
        UserDailyProgress row = UserDailyProgress.builder().progressDate(DAY).build();
        when(progress.findForUpdate(7L, DAY)).thenReturn(Optional.of(row));
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        service.addActivity(7L, DAY, 14, 1, 20);
        assertThat(row.getVocabularyLearned()).isEqualTo(14);
        assertThat(row.getTargetCompletedAt()).isNull();
        verify(progress).save(row);
        verifyNoInteractions(awards, streaks);
    }

    @Test
    void pathActivityCompletesGoalWithoutWritingCountersToProgressRow() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        when(plan.resolve(7L)).thenReturn(Optional.of(new DailyGoalPlanPort.Targets(5, 1, 10, "PATH")));
        when(plan.activity(7L, DAY, ZONE)).thenReturn(new DailyGoalPlanPort.Activity(5, 1, 10));
        UserDailyProgress row = UserDailyProgress.builder().progressDate(DAY).build();
        when(progress.findForUpdate(7L, DAY)).thenReturn(Optional.of(row));
        assertThat(service.refresh(7L, DAY)).isTrue();
        assertThat(row.getTargetCompletedAt()).isNotNull();
        assertThat(row.getVocabularyLearned()).isZero();
        verify(jdbc).ensureDailyProgress(7L, DAY);
        verify(streaks).recordCompletion(7L, DAY);
    }

    @Test
    void refreshBeforeTargetsDoesNotCreateProgressRow() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        assertThat(service.refresh(7L, DAY)).isFalse();
        verifyNoInteractions(jdbc, awards, streaks);
    }

    @Test
    void progressAddsPathActivityAndCapsDisplayedPercentage() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        when(plan.resolve(7L)).thenReturn(Optional.of(new DailyGoalPlanPort.Targets(10, 2, 20, "PATH")));
        when(plan.activity(7L, DAY, ZONE)).thenReturn(new DailyGoalPlanPort.Activity(9, 1, 10));
        when(progress.findByUserIdAndProgressDate(7L, DAY)).thenReturn(Optional.of(UserDailyProgress.builder()
                .vocabularyLearned(5).quizzesCompleted(1).studyMinutes(10).build()));
        var result = service.progress(7L, DAY);
        assertThat(result.vocabularyDone()).isEqualTo(14);
        assertThat(result.quizDone()).isEqualTo(2);
        assertThat(result.minutesDone()).isEqualTo(20);
        assertThat(result.percent()).isEqualTo(100);
        assertThat(result.source()).isEqualTo("PATH");
    }

    @Test
    void updatingTargetsUsesLearnerLocalTodayAndCanCompleteExistingProgress() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        when(progress.findByUserIdAndProgressDate(7L, DAY)).thenReturn(Optional.of(UserDailyProgress.builder()
                .vocabularyLearned(5).quizzesCompleted(1).studyMinutes(10).build()));
        UserDailyProgress locked = UserDailyProgress.builder().progressDate(DAY)
                .vocabularyLearned(5).quizzesCompleted(1).studyMinutes(10).build();
        when(progress.findForUpdate(7L, DAY)).thenReturn(Optional.of(locked));
        service.updateTargets(7L, new LearningTargetsRequest(5, 1, 10));
        verify(jdbc).saveTargets(7L, 5, 1, 10);
        assertThat(locked.getTargetCompletedAt()).isNotNull();
        verify(streaks).recordCompletion(7L, DAY);
    }
}
