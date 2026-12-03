package com.jlas.auth.service;

import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PremiumAccessTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 12, 0);

    private static User user(String plan, LocalDateTime expiresAt) {
        return User.builder().id(7L).premiumPlan(plan == null ? null : PremiumPlan.builder().name(plan).build())
                .premiumExpiredAt(expiresAt).build();
    }

    @Test void activeOnlyForPaidPlanThatHasNotExpired() {
        assertThat(PremiumAccess.isActive(user("PREMIUM", NOW.plusSeconds(1)), NOW)).isTrue();
        assertThat(PremiumAccess.isActive(user("PREMIUM", NOW), NOW)).isFalse();
        assertThat(PremiumAccess.isActive(user("PREMIUM", null), NOW)).isFalse();
        assertThat(PremiumAccess.isActive(user("free", NOW.plusDays(30)), NOW)).isFalse();
        assertThat(PremiumAccess.isActive(user(null, NOW.plusDays(30)), NOW)).isFalse();
    }

    @Test void lookupHandlesMissingUserAndNullId() {
        var users = mock(UserRepository.class);
        var access = new PremiumAccess(users);
        when(users.findById(7L)).thenReturn(Optional.of(user("PREMIUM", LocalDateTime.now().plusDays(1))));
        when(users.findById(8L)).thenReturn(Optional.empty());
        assertThat(access.isActive(7L)).isTrue();
        assertThat(access.isActive(8L)).isFalse();
        assertThat(access.isActive(null)).isFalse();
    }
}
