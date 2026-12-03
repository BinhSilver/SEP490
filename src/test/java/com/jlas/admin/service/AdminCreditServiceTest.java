package com.jlas.admin.service;

import com.jlas.admin.repository.AdminUserRepository;
import com.jlas.auth.entity.Role;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.moderation.credit.service.UserCreditService.CreditResult;
import com.jlas.notification.service.UserNotificationPort;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminCreditServiceTest {
    @Mock AdminUserRepository users;
    @Mock UserRepository userRepository;
    @Mock UserCreditService credits;
    @Mock AdminAuditService audit;
    @Mock UserNotificationPort notifications;
    @Mock PlatformTransactionManager transactions;
    AdminCreditService service;
    User user;

    @BeforeEach void setUp() {
        service = new AdminCreditService(users, userRepository, credits, audit, notifications, transactions);
        user = User.builder().id(7L).email("u@test.vn").creditBalance(100)
                .role(Role.builder().name("LEARNER").build()).build();
        when(userRepository.findForCreditUpdate(7L)).thenReturn(Optional.of(user));
        when(users.findById(7L)).thenReturn(Optional.of(user));
    }

    private void assertRejected(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void reasonAndAmountAreValidatedAndRejectionsAudited() {
        assertRejected(ErrorCode.BAD_REQUEST, () -> service.adjust(9L, 7L, 10, "abc"));
        assertRejected(ErrorCode.BAD_REQUEST, () -> service.adjust(9L, 7L, 10, "x".repeat(501)));
        assertRejected(ErrorCode.BAD_REQUEST, () -> service.adjust(9L, 7L, 0, "Thưởng sự kiện"));
        assertRejected(ErrorCode.BAD_REQUEST, () -> service.adjust(9L, 7L, 100_001, "Thưởng sự kiện"));
        assertRejected(ErrorCode.BAD_REQUEST, () -> service.adjust(9L, 7L, null, "Thưởng sự kiện"));
        // an invalid reason is rejected before the audit try block; invalid amounts are audited
        verify(audit, org.mockito.Mockito.times(3)).recordRejected(eq(9L), eq("USER_CREDIT_ADJUST"), eq("USER"), eq("7"),
                eq("Thưởng sự kiện"), anyMap());
        verify(credits, never()).earn(any(), anyInt(), any(), any(), any(), any());
    }

    @Test void grantEarnsCreditsAuditsAndNotifies() {
        when(credits.earn(7L, 50, CreditReason.ADMIN_GRANT, "ADMIN_ADJUST", null, "Quản trị viên điều chỉnh CP"))
                .thenReturn(new CreditResult(true, 150, 50));
        assertThat(service.adjust(9L, 7L, 50, "Thưởng sự kiện")).isNotNull();
        verify(users).lockAdminRole();
        verify(audit).record(eq(9L), eq("USER_CREDIT_ADJUST"), eq("USER"), eq("7"), eq("Thưởng sự kiện"),
                eq("SUCCESS"), eq(java.util.Map.of("amount", 50, "before", 100L, "after", 150L)));
        verify(notifications).notifyUser(eq(7L), eq("CREDIT"), eq("Đã cộng 50 CP"), anyString(), eq("/credit-history"),
                startsWith("ADMIN_CREDIT_"));
    }

    @Test void deductionCannotExceedBalance() {
        assertRejected(ErrorCode.CONFLICT, () -> service.adjust(9L, 7L, -101, "Thu hồi CP lỗi"));
        verify(credits, never()).spend(any(), anyInt(), any(), any(), any(), any());
        verify(audit).recordRejected(eq(9L), eq("USER_CREDIT_ADJUST"), eq("USER"), eq("7"), eq("Thu hồi CP lỗi"), anyMap());

        when(credits.spend(7L, 100, CreditReason.ADMIN_DEDUCT, "ADMIN_ADJUST", null, "Quản trị viên điều chỉnh CP"))
                .thenReturn(new CreditResult(true, 0, 100));
        service.adjust(9L, 7L, -100, "Thu hồi CP lỗi");
        verify(notifications).notifyUser(eq(7L), eq("CREDIT"), eq("Đã trừ 100 CP"), anyString(), anyString(), anyString());
    }

    @Test void unknownUserIsNotFound() {
        when(userRepository.findForCreditUpdate(8L)).thenReturn(Optional.empty());
        assertRejected(ErrorCode.NOT_FOUND, () -> service.adjust(9L, 8L, 10, "Thưởng sự kiện"));
    }
}
