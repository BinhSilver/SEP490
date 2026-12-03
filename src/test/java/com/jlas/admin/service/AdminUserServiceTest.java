package com.jlas.admin.service;

import com.jlas.admin.enums.SystemConfigKey;
import com.jlas.admin.repository.AdminUserRepository;
import com.jlas.auth.entity.AuthToken;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.Role;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.AuthTokenRepository;
import com.jlas.auth.repository.PremiumPlanRepository;
import com.jlas.auth.repository.RoleRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.notification.service.UserNotificationPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {
    @Mock AdminUserRepository users;
    @Mock AuthTokenRepository tokens;
    @Mock RoleRepository roles;
    @Mock PremiumPlanRepository plans;
    @Mock AdminAuditService audit;
    @Mock UserNotificationPort notifications;
    @Mock SystemConfigService config;
    AdminUserService service;
    User target;

    @BeforeEach
    void setUp() {
        service = new AdminUserService(users, tokens, roles, plans, audit, notifications, config);
        target = User.builder().id(7L).email("user@example.com")
                .role(Role.builder().name("LEARNER").build()).isVerified(true).build();
    }

    @Test
    void invalidPageStatusAndReasonAreRejectedBeforeRepositoryAccess() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, "SUSPENDED", null, 0, 10));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, null, null, -1, 10));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.lock(1L, 7L, "bad"));
        verifyNoInteractions(users);
    }

    @Test
    void detailMissingUserReturnsNotFound() {
        assertCode(ErrorCode.NOT_FOUND, () -> service.detail(7L));
    }

    @Test
    void lockRevokesActiveRefreshTokensAndAuditsTransition() {
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        AuthToken token = AuthToken.builder().build();
        when(tokens.findByUser_IdAndTokenTypeAndUsedAtIsNullAndRevokedAtIsNull(7L, "REFRESH"))
                .thenReturn(List.of(token));
        var view = service.lock(1L, 7L, "  Abuse report  ");
        assertThat(view.isLocked()).isTrue();
        assertThat(target.getLockedReason()).isEqualTo("Abuse report");
        assertThat(token.getRevokedAt()).isNotNull();
        verify(audit).record(eq(1L), eq("USER_LOCK"), eq("USER"), eq("7"), eq("Abuse report"),
                eq("SUCCESS"), anyMap());
    }

    @Test
    void selfLockAndLastAdminLockAreRejectedAndAudited() {
        assertCode(ErrorCode.CONFLICT, () -> service.lock(7L, 7L, "Valid reason"));
        target.setRole(Role.builder().name("ADMIN").build());
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        when(users.countByRole_NameAndLockedAtIsNull("ADMIN")).thenReturn(1L);
        assertCode(ErrorCode.CONFLICT, () -> service.lock(1L, 7L, "Valid reason"));
        verify(audit, times(2)).recordRejected(anyLong(), eq("USER_LOCK"), eq("USER"), eq("7"), anyString(), anyMap());
        assertThat(target.getLockedAt()).isNull();
    }

    @Test
    void unlockClearsLockAndReason() {
        target.setLockedAt(LocalDateTime.now());
        target.setLockedReason("old reason");
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        var view = service.unlock(1L, 7L, "Appeal accepted");
        assertThat(view.isLocked()).isFalse();
        assertThat(target.getLockedReason()).isNull();
        verify(audit).record(eq(1L), eq("USER_UNLOCK"), anyString(), eq("7"), anyString(), eq("SUCCESS"), anyMap());
    }

    @Test
    void roleChangeRejectsSelfAndLastAdminDemotion() {
        assertCode(ErrorCode.CONFLICT, () -> service.changeRole(7L, 7L, "MODERATOR", "Valid reason"));
        target.setRole(Role.builder().name("ADMIN").build());
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        when(users.countByRole_NameAndLockedAtIsNull("ADMIN")).thenReturn(1L);
        assertCode(ErrorCode.CONFLICT, () -> service.changeRole(1L, 7L, "LEARNER", "Valid reason"));
        verify(roles, never()).findByName(anyString());
    }

    @Test
    void roleChangeAppliesAllowedRoleAndAudits() {
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        when(roles.findByName("MODERATOR")).thenReturn(Optional.of(Role.builder().name("MODERATOR").build()));
        var view = service.changeRole(1L, 7L, "MODERATOR", "Valid reason");
        assertThat(view.getRole()).isEqualTo("MODERATOR");
        verify(audit).record(eq(1L), eq("USER_ROLE_CHANGE"), anyString(), eq("7"), anyString(), eq("SUCCESS"), anyMap());
    }

    @Test
    void birthDateChangeAndClearAreAuditedWithNullSafeSnapshots() {
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        LocalDate date = LocalDate.of(2000, 1, 1);
        service.changeBirthDate(1L, 7L, date, "Date correction");
        assertThat(target.getDateOfBirth()).isEqualTo(date);
        service.changeBirthDate(1L, 7L, null, "Clear date");
        assertThat(target.getDateOfBirth()).isNull();
        verify(audit, times(2)).record(eq(1L), eq("USER_BIRTH_DATE_CHANGE"), anyString(), eq("7"), anyString(), eq("SUCCESS"), anyMap());
        assertCode(ErrorCode.BAD_REQUEST, () -> service.changeBirthDate(1L, 7L, null, "Same date"));
    }

    @Test
    void premiumGrantStacksOnActiveExpirationAndNotifiesUser() {
        when(config.intValue(SystemConfigKey.PREMIUM_MAX_MANUAL_GRANT_DAYS)).thenReturn(365);
        PremiumPlan plan = PremiumPlan.builder().id(3L).name("PREMIUM").isActive(true).build();
        when(plans.findById(3L)).thenReturn(Optional.of(plan));
        when(users.findForUpdate(7L)).thenReturn(Optional.of(target));
        LocalDateTime oldExpiry = LocalDateTime.now().plusDays(10);
        target.setPremiumPlan(plan);
        target.setPremiumExpiredAt(oldExpiry);
        service.grantPremium(1L, 7L, 3L, 30, "Manual grant");
        assertThat(target.getPremiumExpiredAt()).isEqualTo(oldExpiry.plusDays(30));
        verify(notifications).notifyUser(eq(7L), eq("PREMIUM"), anyString(), anyString(), eq("/profile"), startsWith("PREMIUM_GRANT_"));
        verify(audit).record(eq(1L), eq("PREMIUM_GRANT"), anyString(), eq("7"), anyString(), eq("SUCCESS"),
                argThat(map -> Boolean.TRUE.equals(map.get("stacked"))));
    }

    @Test
    void premiumGrantRejectsDurationFreePlanAndSelfGrant() {
        when(config.intValue(SystemConfigKey.PREMIUM_MAX_MANUAL_GRANT_DAYS)).thenReturn(30);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.grantPremium(1L, 7L, 3L, 31, "Valid reason"));
        when(plans.findById(3L)).thenReturn(Optional.of(PremiumPlan.builder().id(3L).name("FREE").isActive(true).build()));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.grantPremium(1L, 7L, 3L, 1, "Valid reason"));
        when(plans.findById(3L)).thenReturn(Optional.of(PremiumPlan.builder().id(3L).name("PREMIUM").isActive(true).build()));
        assertCode(ErrorCode.CONFLICT, () -> service.grantPremium(7L, 7L, 3L, 1, "Valid reason"));
        verify(users, never()).findForUpdate(anyLong());
    }

    private static void assertCode(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
