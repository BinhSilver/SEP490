package com.jlas.shadowing.service;

import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditPort;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.notification.service.UserNotificationPort;
import com.jlas.shadowing.model.ShadowingViewCounted;
import com.jlas.shadowing.repository.ShadowingProgressRepository;
import com.jlas.shadowing.repository.ShadowingProgressRepository.DailyScore;
import com.jlas.shadowing.repository.ShadowingProgressRepository.ListeningTotals;
import com.jlas.shadowing.repository.ShadowingProgressRepository.PronunciationTotals;
import com.jlas.shadowing.repository.VideoViewRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** ShadowingProgressService, ShadowingViewMilestoneService and ShadowingCreateQuotaService. */
class ShadowingProgressAndQuotaTest {
    @BeforeEach void noAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test void progressAveragesWeeksAndListeningAccuracy() {
        ShadowingProgressRepository repo = mock(ShadowingProgressRepository.class);
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        when(repo.pronunciationTotals(eq(1L), isNull())).thenReturn(new PronunciationTotals(12, 30, 70.0));
        when(repo.pronunciationTotals(eq(1L), any(java.time.LocalDateTime.class))).thenReturn(new PronunciationTotals(5, 9, 81.26));
        when(repo.listeningTotals(1L)).thenReturn(new ListeningTotals(4, 2, 3));
        when(repo.studiedVideos(1L)).thenReturn(6);
        when(repo.dailyScores(eq(1L), any())).thenReturn(List.of(
                new DailyScore(monday, 160, 2), new DailyScore(monday.plusDays(1), 70, 1),
                new DailyScore(monday.minusWeeks(7), 50, 1), new DailyScore(monday.minusWeeks(9), 99, 1)));
        var dto = new ShadowingProgressService(repo).forUser(1L);
        assertThat(dto.studiedVideos()).isEqualTo(6);
        assertThat(dto.practicedSentences()).isEqualTo(12);
        assertThat(dto.averageScore30d()).isEqualTo(81.3);
        assertThat(dto.listeningAccuracy()).isEqualTo(66.7);
        assertThat(dto.weeks()).hasSize(8);
        assertThat(dto.weeks().getLast().weekStart()).isEqualTo(monday);
        assertThat(dto.weeks().getLast().averageScore()).isEqualTo(76.7);
        assertThat(dto.weeks().getLast().attempts()).isEqualTo(3);
        assertThat(dto.weeks().getFirst().averageScore()).isEqualTo(50.0);
        assertThat(dto.weeks().get(1).averageScore()).isNull();

        when(repo.listeningTotals(1L)).thenReturn(new ListeningTotals(0, 0, 0));
        when(repo.pronunciationTotals(eq(1L), any(java.time.LocalDateTime.class))).thenReturn(new PronunciationTotals(0, 0, null));
        var empty = new ShadowingProgressService(repo).forUser(1L);
        assertThat(empty.listeningAccuracy()).isNull();
        assertThat(empty.averageScore30d()).isNull();
    }

    @Test void viewMilestonesNotifyEarlyAndPayCreditOncePerMilestone() {
        VideoViewRepository views = mock(VideoViewRepository.class);
        UserCreditPort credits = mock(UserCreditPort.class);
        UserNotificationPort notes = mock(UserNotificationPort.class);
        var service = new ShadowingViewMilestoneService(views, credits, notes);

        service.rewardReachedMilestones(new ShadowingViewCounted(5L, 9L, "Bài 1", 100));
        verify(notes).notifyUser(eq(9L), eq("SHADOWING_VIEW_MILESTONE"), anyString(), eq("“Bài 1” đã đạt 100 lượt xem."),
                eq("/shadowing/player/5"), eq("SHADOWING_VIEW_5_100"));
        verify(views, never()).rewardedMilestones(anyLong());

        when(views.rewardedMilestones(5L)).thenReturn(Set.of(1_000));
        when(views.recordMilestone(5L, 3_000, 9L, 15)).thenReturn(true);
        when(views.recordMilestone(5L, 5_000, 9L, 20)).thenReturn(false);
        service.rewardReachedMilestones(new ShadowingViewCounted(5L, 9L, "Bài 1", 5_200));
        verify(credits).rewardCreator(9L, 15, "SHADOWING_VIEW_3000", 5L, "Video Shadowing đạt 3.000 lượt xem");
        verify(credits, never()).rewardCreator(eq(9L), eq(10), anyString(), anyLong(), anyString());
        verify(credits, never()).rewardCreator(eq(9L), eq(20), anyString(), anyLong(), anyString());
        verify(notes).notifyUser(eq(9L), anyString(), anyString(), eq("“Bài 1” đã đạt 3.000 lượt xem. Bạn nhận +15 credit."),
                anyString(), eq("SHADOWING_VIEW_5_3000"));

        service.rewardReachedMilestones(new ShadowingViewCounted(5L, null, "x", 1_000));
        verify(views, never()).recordMilestone(eq(5L), eq(1_000), any(), anyInt());
    }

    @Test void billableMinutesCountOnlyAiWork() {
        assertThat(ShadowingCreateQuotaService.billableMinutes(61, true, false)).isEqualTo(2);
        assertThat(ShadowingCreateQuotaService.billableMinutes(61, true, true)).isEqualTo(6);
        assertThat(ShadowingCreateQuotaService.billableMinutes(600, false, false)).isZero();
        assertThat(ShadowingCreateQuotaService.billableMinutes(0, true, true)).isZero();
        assertThat(ShadowingCreateQuotaService.weekStart().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
    }

    @Test void createQuotaUsesWeeklyMinutesThenCreditsAndRefundsUnfinishedVideos() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PremiumAccess premium = mock(PremiumAccess.class);
        UserCreditService credits = mock(UserCreditService.class);
        var quota = new ShadowingCreateQuotaService(jdbc, premium, credits);
        LocalDate week = ShadowingCreateQuotaService.weekStart();
        when(jdbc.queryForObject(contains("FOR UPDATE"), eq(Integer.class), any(Object[].class))).thenReturn(15);

        assertThat(quota.reserve(1L, 0, false)).isEqualTo(new ShadowingCreateQuotaService.Charge(1L, null, 0, 0));
        assertThatThrownBy(() -> quota.reserve(1L, 8, false)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SHADOWING_CREATE_QUOTA_EXCEEDED);
            assertThat(e.getMessage()).contains("còn 5 phút").contains("150 CP");
        });
        var charge = quota.reserve(1L, 8, true);
        assertThat(charge).isEqualTo(new ShadowingCreateQuotaService.Charge(1L, week, 5, 150));
        verify(jdbc).update(contains("minutes_used + ?"), eq(5), eq(1L), eq(week));
        verify(credits).spend(eq(1L), eq(150), eq(CreditReason.SHADOWING_VIDEO_CREATE), any(), any(), anyString());

        when(premium.isActive(2L)).thenReturn(true);
        assertThat(quota.reserve(2L, 30, false)).isEqualTo(new ShadowingCreateQuotaService.Charge(2L, week, 30, 0));

        quota.attach(charge, 77L);
        verify(jdbc).update(contains("INSERT INTO shadowing_create_charge"), eq(77L), eq(1L), eq(week), eq(5), eq(150));
        quota.attach(ShadowingCreateQuotaService.Charge.none(1L), 78L);
        verify(jdbc, never()).update(contains("INSERT INTO shadowing_create_charge"), eq(78L), any(), any(), any(), any());

        when(jdbc.queryForList(contains("refunded_at IS NULL"), eq(77L))).thenReturn(List.of(
                Map.of("user_id", 1L, "week_start", week, "quota_minutes", 5, "credit_paid", 150)));
        quota.refundUnfinished(77L);
        verify(jdbc).update(contains("GREATEST(0"), eq(5), eq(1L), eq(week));
        verify(credits).earn(eq(1L), eq(150), eq(CreditReason.REFUND), any(), any(), anyString());
        when(jdbc.queryForList(contains("refunded_at IS NULL"), eq(78L))).thenReturn(List.of());
        quota.refundUnfinished(78L);

        when(jdbc.queryForList(contains("credit_paid FROM"), eq(Integer.class), eq(77L))).thenReturn(List.of(150));
        assertThat(quota.creditPaid(77L)).isEqualTo(150);
        when(jdbc.queryForList(contains("minutes_used FROM"), eq(Integer.class), any(Object[].class))).thenReturn(List.of());
        when(credits.balance(1L)).thenReturn(9L);
        assertThat(quota.status(1L)).isEqualTo(new ShadowingCreateQuotaService.Status(0, 20, false, false, 50, 3, 9L));
    }
}
