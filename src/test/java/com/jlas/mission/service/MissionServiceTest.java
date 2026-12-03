package com.jlas.mission.service;

import com.jlas.mission.config.MissionClock;
import com.jlas.mission.dto.DailyGoalProgress;
import com.jlas.mission.dto.StreakResponse;
import com.jlas.mission.repository.RewardCelebrationRepository;
import com.jlas.moderation.credit.service.UserCreditService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MissionServiceTest {
    private static final long USER = 7L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Mock DailyGoalService goals;
    @Mock DailyMissionService missions;
    @Mock StreakService streaks;
    @Mock CreditAwardService awards;
    @Mock UserCreditService credits;
    @Mock RewardCelebrationRepository celebrations;
    @Mock UserZoneService zones;
    MissionService service;

    @BeforeEach
    void setUp() {
        service = new MissionService(goals, missions, streaks, awards, credits, celebrations, zones,
                new MissionClock(Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZONE)));
        lenient().when(zones.zoneOf(USER)).thenReturn(ZONE);
    }

    @Test
    void dashboardRefreshesYesterdayAndTodayThenAppliesAwardsBeforeReadingBalance() {
        DailyGoalProgress goal = mock(DailyGoalProgress.class);
        StreakResponse streak = mock(StreakResponse.class);
        when(goals.progress(USER, TODAY)).thenReturn(goal);
        when(streaks.refresh(USER)).thenReturn(streak);
        when(credits.earnCapStatus(USER)).thenReturn(new UserCreditService.EarnCapStatus(12, 100));
        when(credits.balance(USER)).thenReturn(42L);
        when(missions.list(USER, TODAY)).thenReturn(List.of());
        when(awards.openAwards(USER)).thenReturn(2);

        var result = service.dashboard(USER);

        assertThat(result.today()).isEqualTo(TODAY);
        assertThat(result.zoneId()).isEqualTo(ZONE.getId());
        assertThat(result.creditBalance()).isEqualTo(42);
        assertThat(result.dailyGoal()).isSameAs(goal);
        assertThat(result.streak()).isSameAs(streak);
        assertThat(result.pendingRewards()).isEqualTo(2);
        assertThat(result.earnedToday()).isEqualTo(12);
        assertThat(result.dailyEarnCap()).isEqualTo(100);
        InOrder order = inOrder(goals, awards, credits);
        order.verify(goals).refresh(USER, TODAY.minusDays(1));
        order.verify(goals).refresh(USER, TODAY);
        order.verify(awards).applyOpenAwards(USER);
        order.verify(credits).balance(USER);
    }

    @Test
    void summaryAppliesAwardsOnlyWhenEitherDayCompletes() {
        StreakResponse streak = mock(StreakResponse.class);
        when(streak.currentStreak()).thenReturn(3);
        when(streak.longestStreak()).thenReturn(8);
        when(streak.week()).thenReturn(List.of());
        when(streaks.refresh(USER)).thenReturn(streak);
        when(credits.balance(USER)).thenReturn(25L);
        when(goals.refresh(USER, TODAY.minusDays(1))).thenReturn(true);

        var result = service.summary(USER);

        assertThat(result.creditBalance()).isEqualTo(25);
        assertThat(result.currentStreak()).isEqualTo(3);
        assertThat(result.longestStreak()).isEqualTo(8);
        verify(goals).refresh(USER, TODAY);
        verify(awards).applyOpenAwards(USER);
    }

    @Test
    void failedGoalRefreshDoesNotBreakSummaryOrSkipToday() {
        when(goals.refresh(USER, TODAY.minusDays(1))).thenThrow(new IllegalStateException("unavailable"));
        when(goals.refresh(USER, TODAY)).thenReturn(true);
        when(streaks.refresh(USER)).thenReturn(mock(StreakResponse.class));

        service.summary(USER);

        verify(goals).refresh(USER, TODAY);
        verify(awards).applyOpenAwards(USER);
    }

    @Test
    void summaryWithNoNewGoalDoesNotApplyAwards() {
        when(streaks.refresh(USER)).thenReturn(mock(StreakResponse.class));

        service.summary(USER);

        verify(awards, never()).applyOpenAwards(USER);
    }

    @Test
    void celebrationsAreLimitedAndAcknowledgementIsScopedToUser() {
        when(celebrations.findUnseen(USER, 30)).thenReturn(List.of());
        when(celebrations.markSeen(USER, List.of(1L, 2L))).thenReturn(2);

        assertThat(service.celebrations(USER)).isEmpty();
        assertThat(service.acknowledge(USER, List.of(1L, 2L))).isEqualTo(2);
        verify(celebrations).findUnseen(USER, 30);
        verify(celebrations).markSeen(USER, List.of(1L, 2L));
    }
}
