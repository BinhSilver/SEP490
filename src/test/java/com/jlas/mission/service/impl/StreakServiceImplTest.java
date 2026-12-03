package com.jlas.mission.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.config.MissionProperties;
import com.jlas.mission.entity.MissionDefinition;
import com.jlas.mission.entity.UserStreaks;
import com.jlas.mission.enums.FreezeDayStatus;
import com.jlas.mission.repository.*;
import com.jlas.mission.repository.StreakFreezeDayRepository.FreezeDay;
import com.jlas.mission.service.CreditAwardService;
import com.jlas.mission.service.DailyMissionService;
import com.jlas.mission.service.StreakService;
import com.jlas.mission.service.UserZoneService;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.notification.service.UserNotificationPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StreakServiceImplTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    @Mock UserStreaksRepository streaks;
    @Mock StreakFreezeDayRepository freezes;
    @Mock UserDailyProgressRepository progress;
    @Mock MissionJdbcRepository jdbc;
    @Mock RewardCelebrationRepository celebrations;
    @Mock DailyMissionService missions;
    @Mock CreditAwardService awards;
    @Mock UserCreditService credits;
    @Mock UserNotificationPort notifications;
    @Mock UserZoneService zones;
    StreakServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StreakServiceImpl(streaks, freezes, progress, jdbc, celebrations, missions, awards, credits,
                notifications, zones, new MissionClock(Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZONE)),
                new MissionProperties("Asia/Ho_Chi_Minh", 5, 50, 2, 7, 60000, false));
    }

    @Test
    void completionStartsStreakAndIgnoresRepeatedOrOlderDay() {
        UserStreaks row = UserStreaks.builder().userId(7L).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        service.recordCompletion(7L, TODAY);
        assertThat(row.getCurrentStreak()).isEqualTo(1);
        assertThat(row.getLongestStreak()).isEqualTo(1);
        verify(celebrations).add(eq(7L), eq("streak:" + TODAY), eq("STREAK_EXTENDED"), anyString(), eq(0), eq(1));
        service.recordCompletion(7L, TODAY);
        service.recordCompletion(7L, TODAY.minusDays(1));
        verify(streaks, times(1)).save(row);
    }

    @Test
    void frozenGapContinuesStreakAndMilestoneAwardsOnce() {
        UserStreaks row = UserStreaks.builder().userId(7L).currentStreak(6).longestStreak(6)
                .lastCompletedDate(TODAY.minusDays(2)).freezeCount(0).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        when(freezes.findUsedBetween(7L, TODAY.minusDays(1), TODAY.minusDays(1)))
                .thenReturn(Set.of(TODAY.minusDays(1)));
        MissionDefinition milestone = MissionDefinition.builder().id(17L).title("Seven days")
                .targetCount(7).rewardCredits(50).build();
        when(missions.activeStreakMilestones()).thenReturn(List.of(milestone));
        when(missions.completeLifetime(7L, milestone)).thenReturn(true);
        service.recordCompletion(7L, TODAY);
        assertThat(row.getCurrentStreak()).isEqualTo(7);
        assertThat(row.getFreezeCount()).isEqualTo(1);
        verify(awards).enqueue(eq(7L), eq(50), eq(CreditReason.STREAK_MILESTONE_REWARD),
                eq("STREAK_MILESTONE"), eq(17L), anyString(), eq("STREAK_MILESTONE"), anyString(), eq(7));
    }

    @Test
    void oneMissedDayOffersFreezeBeforeRestartingStreak() {
        UserStreaks row = UserStreaks.builder().userId(7L).currentStreak(4).longestStreak(4)
                .lastCompletedDate(TODAY.minusDays(2)).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        when(freezes.offer(7L, TODAY.minusDays(1), 4)).thenReturn(true);
        service.recordCompletion(7L, TODAY);
        assertThat(row.getCurrentStreak()).isEqualTo(1);
        assertThat(row.getLongestStreak()).isEqualTo(4);
        verify(notifications).notifyUser(eq(7L), eq("STREAK"), anyString(), anyString(),
                eq("/goals?freeze=" + TODAY.minusDays(1)), eq("streak-freeze:" + TODAY.minusDays(1)));
    }

    @Test
    void refreshShowsOfferForYesterdayAndExpiresOlderGaps() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        UserStreaks row = UserStreaks.builder().userId(7L).currentStreak(4).longestStreak(4)
                .lastCompletedDate(TODAY.minusDays(2)).freezeCount(1).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        when(freezes.offer(7L, TODAY.minusDays(1), 4)).thenReturn(true);
        when(freezes.find(7L, TODAY.minusDays(1)))
                .thenReturn(Optional.of(new FreezeDay(TODAY.minusDays(1), FreezeDayStatus.OFFERED, 4, null)));
        when(credits.balance(7L)).thenReturn(60L);
        var result = service.refresh(7L);
        assertThat(result.status()).isEqualTo("AT_RISK");
        assertThat(result.freezeOffer().canUseOwned()).isTrue();
        assertThat(result.freezeOffer().canBuy()).isTrue();
        assertThat(result.week()).hasSize(7);
        row.setLastCompletedDate(TODAY.minusDays(3));
        service.refresh(7L);
        assertThat(row.getCurrentStreak()).isZero();
        verify(streaks).save(row);
    }

    @Test
    void ownedFreezeRestoresStreakWithoutSpendingCredits() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        UserStreaks row = UserStreaks.builder().userId(7L).currentStreak(1).longestStreak(4)
                .lastCompletedDate(TODAY).freezeCount(1).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        FreezeDay offered = new FreezeDay(TODAY.minusDays(1), FreezeDayStatus.OFFERED, 4, null);
        when(freezes.find(7L, TODAY.minusDays(1))).thenReturn(Optional.of(offered));
        when(freezes.lock(7L, TODAY.minusDays(1))).thenReturn(Optional.of(offered));
        var result = service.useFreeze(7L, false);
        assertThat(result.creditsSpent()).isZero();
        assertThat(row.getCurrentStreak()).isEqualTo(5);
        assertThat(row.getFreezeCount()).isZero();
        assertThat(row.getLastFreezeUsedDate()).isEqualTo(TODAY.minusDays(1));
        verify(freezes).decide(7L, TODAY.minusDays(1), FreezeDayStatus.USED, "INVENTORY");
        verify(credits, never()).spend(anyLong(), anyInt(), any(), anyString(), anyLong(), anyString());
    }

    @Test
    void purchasingFreezeChargesConfiguredPriceAndIdempotentRetryDoesNotCharge() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        UserStreaks row = UserStreaks.builder().userId(7L).currentStreak(4).longestStreak(4)
                .lastCompletedDate(TODAY.minusDays(2)).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        FreezeDay offered = new FreezeDay(TODAY.minusDays(1), FreezeDayStatus.OFFERED, 4, null);
        when(freezes.find(7L, TODAY.minusDays(1))).thenReturn(Optional.of(offered));
        when(freezes.lock(7L, TODAY.minusDays(1))).thenReturn(Optional.of(offered));
        assertThat(service.useFreeze(7L, true).creditsSpent()).isEqualTo(50);
        verify(credits).spend(eq(7L), eq(50), eq(CreditReason.STREAK_FREEZE), eq("STREAK_FREEZE_DAY"),
                eq(TODAY.minusDays(1).toEpochDay()), anyString());
        verify(freezes).decide(7L, TODAY.minusDays(1), FreezeDayStatus.USED, "PURCHASE");
        when(freezes.lock(7L, TODAY.minusDays(1)))
                .thenReturn(Optional.of(new FreezeDay(TODAY.minusDays(1), FreezeDayStatus.USED, 4, "PURCHASE")));
        service.useFreeze(7L, true);
        verify(credits, times(1)).spend(anyLong(), anyInt(), any(), anyString(), anyLong(), anyString());
    }

    @Test
    void freezeWithoutStreakOrOfferIsConflict() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        assertCode(ErrorCode.CONFLICT, () -> service.useFreeze(7L, false));
        UserStreaks row = UserStreaks.builder().userId(7L).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        assertCode(ErrorCode.CONFLICT, () -> service.useFreeze(7L, false));
    }

    @Test
    void declineFreezeEndsAtRiskStreakWithoutCharging() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        UserStreaks row = UserStreaks.builder().userId(7L).currentStreak(4).longestStreak(4)
                .lastCompletedDate(TODAY.minusDays(2)).build();
        when(streaks.findForUpdate(7L)).thenReturn(Optional.of(row));
        when(freezes.find(7L, TODAY.minusDays(1)))
                .thenReturn(Optional.of(new FreezeDay(TODAY.minusDays(1), FreezeDayStatus.OFFERED, 4, null)));
        var result = service.declineFreeze(7L);
        assertThat(result.streak().status()).isEqualTo("NONE");
        assertThat(row.getCurrentStreak()).isZero();
        verify(freezes).decide(7L, TODAY.minusDays(1), FreezeDayStatus.DECLINED, null);
        verify(credits, never()).spend(anyLong(), anyInt(), any(), anyString(), anyLong(), anyString());
    }

    @Test
    void refreshWithoutStreakReturnsEmptySevenDayView() {
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        var result = service.refresh(7L);
        assertThat(result.status()).isEqualTo("NONE");
        assertThat(result.currentStreak()).isZero();
        assertThat(result.week()).hasSize(7);
        verify(streaks, never()).save(any());
    }

    private static void assertCode(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
