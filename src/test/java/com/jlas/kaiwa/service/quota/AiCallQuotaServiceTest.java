package com.jlas.kaiwa.service.quota;

import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.kaiwa.config.AiCallQuotaProperties;
import com.jlas.kaiwa.repository.AiCallUsageRepository;
import com.jlas.moderation.entity.AiUsageDaily;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiCallQuotaServiceTest {
    private final AiCallUsageRepository usage = mock(AiCallUsageRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private AiCallQuotaService quota(double premiumMonthly) {
        return new AiCallQuotaService(usage, users, new AiCallQuotaProperties(3, 15, 10, premiumMonthly, 0.2, 10));
    }
    private final LocalDate today = LocalDate.now();

    private void user(long id, boolean premium) {
        User u = User.builder().creditBalance(30).build();
        if (premium) {
            u.setPremiumPlan(PremiumPlan.builder().name("PRO").build());
            u.setPremiumExpiredAt(LocalDateTime.now().plusDays(3));
        }
        when(users.findById(id)).thenReturn(Optional.of(u));
        when(users.findForCreditUpdate(id)).thenReturn(Optional.of(u));
    }

    private AiUsageDaily used(double minutes) {
        return AiUsageDaily.builder().minutesUsed(new BigDecimal(String.valueOf(minutes))).build();
    }

    private static UserPrincipal principal(long id, String role) {
        return new UserPrincipal(id, "u", "", List.of(new SimpleGrantedAuthority(role)));
    }

    @BeforeEach void noMonthlyUsage() {
        when(usage.sumMinutesBetween(anyLong(), any(), any())).thenReturn(null);
    }

    @Test void reserveAddsMinutesWithinDailyAndMonthlyLimits() {
        user(1L, false);
        AiUsageDaily row = used(1.0);
        when(usage.lockByUserIdAndDate(1L, today)).thenReturn(Optional.of(row));
        assertThat(quota(40).tryReserve(1L, 0.2)).contains(today);
        assertThat(row.getMinutesUsed()).isEqualByComparingTo("1.2");
        verify(usage).save(row);

        AiUsageDaily full = used(2.9);
        when(usage.lockByUserIdAndDate(1L, today)).thenReturn(Optional.of(full));
        assertThat(quota(40).tryReserve(1L, 0.2)).isEmpty();
        when(usage.lockByUserIdAndDate(1L, today)).thenReturn(Optional.of(used(0)));
        when(usage.sumMinutesBetween(eq(1L), any(), any())).thenReturn(new BigDecimal("14.9"));
        assertThat(quota(40).tryReserve(1L, 0.2)).isEmpty();
        verify(usage, never()).save(full);
    }

    @Test void premiumUsersGetTheHigherDailyLimitAndNewRowsStartAtZero() {
        user(2L, true);
        when(usage.lockByUserIdAndDate(2L, today)).thenReturn(Optional.empty());
        when(users.getReferenceById(2L)).thenReturn(new User());
        assertThat(quota(40).tryReserve(2L, 5)).contains(today);
        verify(usage).save(org.mockito.ArgumentMatchers.argThat(r -> r.getMinutesUsed().compareTo(new BigDecimal("5")) == 0
                && r.getId().getUserId().equals(2L)));
    }

    @Test void releaseGivesMinutesBackNeverBelowZero() {
        user(1L, false);
        AiUsageDaily row = used(0.1);
        when(usage.lockByUserIdAndDate(1L, today)).thenReturn(Optional.of(row));
        quota(40).release(1L, today, new BigDecimal("0.2"));
        assertThat(row.getMinutesUsed()).isEqualByComparingTo("0");
        quota(40).release(1L, null, BigDecimal.ONE);
        quota(40).release(1L, today, BigDecimal.ZERO);
        verify(users).findForCreditUpdate(1L);
    }

    @Test void snapshotAndTurnsLeftReflectLimitsAndAdminsAreUnlimited() {
        user(1L, false);
        when(usage.findByUserIdAndDate(1L, today)).thenReturn(Optional.of(used(1.0)));
        when(usage.sumMinutesBetween(eq(1L), any(), any())).thenReturn(new BigDecimal("5"));
        var free = quota(40);
        assertThat(free.snapshot(principal(1L, "ROLE_USER")))
                .isEqualTo(new AiCallQuotaService.UsageSnapshot(1.0, 5.0, 3, 15, false, 30, 10));
        assertThat(free.turnsLeft(principal(1L, "ROLE_USER"))).isEqualTo(10);

        user(9L, false);
        assertThat(free.isUnlimited(principal(9L, "ROLE_ADMIN"))).isTrue();
        assertThat(free.snapshot(principal(9L, "ROLE_ADMIN")).unlimited()).isTrue();
        assertThat(free.turnsLeft(principal(9L, "ROLE_ADMIN"))).isNull();

        user(2L, true);
        var noMonthCap = quota(0).snapshot(principal(2L, "ROLE_USER"));
        assertThat(noMonthCap.monthlyLimitMin()).isEqualTo(Double.MAX_VALUE);
        assertThat(noMonthCap.unlimited()).isTrue();
        assertThat(quota(0).turnsLeft(principal(2L, "ROLE_USER"))).isEqualTo(50);
        assertThat(AiCallQuotaService.minutes(0.12345)).isEqualByComparingTo("0.123");
        assertThat(free.minutesPerTurn()).isEqualTo(0.2);
        assertThat(free.creditPerTurn()).isEqualTo(10);
    }
}
