package com.jlas.auth.service;

import com.jlas.auth.entity.Payment;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.PaymentRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.entity.UserDailyProgress;
import com.jlas.mission.entity.UserLearningTargets;
import com.jlas.mission.entity.UserStreaks;
import com.jlas.mission.repository.UserDailyProgressRepository;
import com.jlas.mission.repository.UserLearningTargetsRepository;
import com.jlas.mission.repository.UserStreaksRepository;
import com.jlas.mission.service.UserZoneService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProfileDashboardServiceTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private final UserRepository users = mock(UserRepository.class);
    private final UserStreaksRepository streaks = mock(UserStreaksRepository.class);
    private final UserLearningTargetsRepository targets = mock(UserLearningTargetsRepository.class);
    private final UserDailyProgressRepository progress = mock(UserDailyProgressRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final UserZoneService zones = mock(UserZoneService.class);
    private ProfileDashboardService service;

    @BeforeEach void setUp() {
        var clock = new MissionClock(Clock.fixed(Instant.parse("2026-12-03T05:00:00Z"), ZONE));
        service = new ProfileDashboardService(users, streaks, targets, progress, payments, zones, clock);
        when(zones.zoneOf(7L)).thenReturn(ZONE);
        when(payments.findTop20ByUser_IdOrderByCreatedAtDesc(7L)).thenReturn(List.of());
    }

    @Test void newFreeUserGetsZeroProgressAndDefaultTargets() {
        when(users.findById(7L)).thenReturn(Optional.of(User.builder().id(7L).build()));
        var dashboard = service.get(7L);
        assertThat(dashboard.date()).isEqualTo(TODAY);
        assertThat(dashboard.learning().currentStreak()).isZero();
        assertThat(dashboard.learning().dailyVocabTarget()).isEqualTo(15);
        assertThat(dashboard.learning().dailyQuizTarget()).isEqualTo(1);
        assertThat(dashboard.learning().dailyStudyMinutes()).isEqualTo(20);
        assertThat(dashboard.plan().status()).isEqualTo("FREE");
        assertThat(dashboard.plan().name()).isEqualTo("Miễn phí");
    }

    @Test void premiumStatusAndTodayProgressAreReported() {
        var plan = PremiumPlan.builder().id(2L).name("Monthly").price(new BigDecimal("99000")).durationDays(30).build();
        when(users.findById(7L)).thenReturn(Optional.of(User.builder().id(7L).premiumPlan(plan)
                .premiumExpiredAt(LocalDateTime.now().plusDays(3)).build()));
        when(streaks.findById(7L)).thenReturn(Optional.of(UserStreaks.builder().currentStreak(4).longestStreak(9).build()));
        when(targets.findById(7L)).thenReturn(Optional.of(UserLearningTargets.builder().dailyVocabTarget(30)
                .dailyQuizTarget(2).dailyStudyMinutes(45).build()));
        when(progress.findByUserIdAndProgressDate(7L, TODAY)).thenReturn(Optional.of(UserDailyProgress.builder()
                .vocabularyLearned(12).quizzesCompleted(1).studyMinutes(25).build()));
        when(payments.findTop20ByUser_IdOrderByCreatedAtDesc(7L)).thenReturn(List.of(Payment.builder().id(5L)
                .planNameSnapshot("Monthly").provider("PAYOS").status("PAID").build()));
        var dashboard = service.get(7L);
        assertThat(dashboard.plan().status()).isEqualTo("ACTIVE");
        assertThat(dashboard.learning().longestStreak()).isEqualTo(9);
        assertThat(dashboard.learning().vocabularyLearned()).isEqualTo(12);
        assertThat(dashboard.learning().dailyStudyMinutes()).isEqualTo(45);
        assertThat(dashboard.payments()).singleElement().satisfies(p -> assertThat(p.planName()).isEqualTo("Monthly"));
    }

    @Test void expiredPremiumAndMissingUser() {
        var plan = PremiumPlan.builder().id(2L).name("Monthly").build();
        when(users.findById(7L)).thenReturn(Optional.of(User.builder().id(7L).premiumPlan(plan)
                .premiumExpiredAt(LocalDateTime.now().minusDays(1)).build()));
        assertThat(service.get(7L).plan().status()).isEqualTo("EXPIRED");
        when(users.findById(8L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(8L)).isInstanceOf(ResponseStatusException.class);
    }
}
