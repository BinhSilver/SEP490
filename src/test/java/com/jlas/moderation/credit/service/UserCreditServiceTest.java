package com.jlas.moderation.credit.service;

import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.event.CreditEarned;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.entity.UserCreditTransaction;
import com.jlas.moderation.repository.UserCreditTransactionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserCreditServiceTest {
    @Mock UserCreditTransactionRepository transactions;
    @Mock UserRepository users;
    @Mock ApplicationEventPublisher events;
    UserCreditService service;
    User user;

    @BeforeEach void setUp() {
        var caps = new CreditEarnCapProperties(40, 50, List.of("STUDY_REWARD"), List.of("PACKAGE"));
        service = new UserCreditService(transactions, users, events, caps);
        user = User.builder().id(7L).creditBalance(100).build();
        when(users.findForCreditUpdate(7L)).thenReturn(Optional.of(user));
        when(users.findById(7L)).thenReturn(Optional.of(user));
    }

    private void earnedToday(long amount) {
        when(transactions.earnedBetween(eq(7L), anyList(), anyList(), any(), any())).thenReturn(amount);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void earnAddsCreditsWritesLedgerAndPublishesEvent() {
        var result = service.earn(7L, 30, CreditReason.ADMIN_GRANT, "ADMIN", 1L, "thưởng");
        assertThat(result).isEqualTo(new UserCreditService.CreditResult(true, 130, 30));
        var row = ArgumentCaptor.forClass(UserCreditTransaction.class);
        verify(transactions).save(row.capture());
        assertThat(row.getValue().getAmount()).isEqualTo(30);
        assertThat(row.getValue().getReason()).isEqualTo("ADMIN_GRANT");
        var event = ArgumentCaptor.forClass(CreditEarned.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().balance()).isEqualTo(130);
    }

    @Test void sameReferenceIsAppliedOnlyOnce() {
        when(transactions.existsByUserIdAndReasonAndReferenceTypeAndReferenceId(7L, "ADMIN_GRANT", "ADMIN", 1L)).thenReturn(true);
        assertThat(service.earn(7L, 30, CreditReason.ADMIN_GRANT, "ADMIN", 1L, "x"))
                .isEqualTo(new UserCreditService.CreditResult(false, 100, 0));
        verify(transactions, never()).save(any());
        verify(events, never()).publishEvent(any());
    }

    @Test void studyRewardsAreCutToWhatIsLeftOfTodaysCap() {
        earnedToday(35);
        assertThat(service.earn(7L, 10, CreditReason.STUDY_REWARD, "LESSON", 2L, "x").amount()).isEqualTo(5);
        assertThat(user.getCreditBalance()).isEqualTo(105);
        earnedToday(40);
        var none = service.earn(7L, 10, CreditReason.STUDY_REWARD, "LESSON", 3L, "x");
        assertThat(none.applied()).isTrue();
        assertThat(none.amount()).isZero();
        // exempt reference type is not capped
        assertThat(service.earn(7L, 10, CreditReason.STUDY_REWARD, "PACKAGE", 4L, "x").amount()).isEqualTo(10);
    }

    @Test void premiumUsersHaveTheHigherCap() {
        user.setPremiumPlan(PremiumPlan.builder().name("PRO").build());
        user.setPremiumExpiredAt(LocalDateTime.now().plusDays(5));
        earnedToday(40);
        assertThat(service.earn(7L, 20, CreditReason.STUDY_REWARD, "LESSON", 5L, "x").amount()).isEqualTo(10);
        assertThat(service.earnCapStatus(7L).dailyCap()).isEqualTo(50);
    }

    @Test void spendNeedsEnoughBalanceAndPositiveAmount() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.spend(7L, 0, CreditReason.ADMIN_GRANT, null, null, null));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.earn(7L, -1, CreditReason.ADMIN_GRANT, null, null, null));
        assertCode(ErrorCode.INSUFFICIENT_CREDIT, () -> service.spend(7L, 101, CreditReason.ADMIN_GRANT, "SHOP", 1L, "x"));
        var spent = service.spend(7L, 100, CreditReason.ADMIN_GRANT, "SHOP", 1L, "x");
        assertThat(spent).isEqualTo(new UserCreditService.CreditResult(true, 0, -100));
        assertCode(ErrorCode.NOT_FOUND, () -> service.spend(8L, 1, CreditReason.ADMIN_GRANT, null, null, null));
    }

    @Test void settleMovesNetCreditToTargetButNeverBelowZero() {
        when(transactions.netAmount(7L, "WORD_CONTRIBUTION", 9L)).thenReturn(10L);
        assertThat(service.settle(7L, 0, CreditReason.WORD_CONTRIBUTION_REWARD, CreditReason.WORD_CONTRIBUTION_REVOKED,
                "WORD_CONTRIBUTION", 9L, 50L, "gỡ")).isEqualTo(-10);
        assertThat(user.getCreditBalance()).isEqualTo(90);

        user.setCreditBalance(4);
        assertThat(service.settle(7L, 0, CreditReason.WORD_CONTRIBUTION_REWARD, CreditReason.WORD_CONTRIBUTION_REVOKED,
                "WORD_CONTRIBUTION", 9L, 51L, "gỡ")).isEqualTo(-4);
        assertThat(user.getCreditBalance()).isZero();

        when(transactions.netAmount(7L, "WORD_CONTRIBUTION", 9L)).thenReturn(0L);
        assertThat(service.settle(7L, 0, CreditReason.WORD_CONTRIBUTION_REWARD, CreditReason.WORD_CONTRIBUTION_REVOKED,
                "WORD_CONTRIBUTION", 9L, 52L, "x")).isZero();
        assertThatThrownBy(() -> service.settle(7L, 0, CreditReason.WORD_CONTRIBUTION_REWARD,
                CreditReason.WORD_CONTRIBUTION_REVOKED, "WORD_CONTRIBUTION", 9L, null, "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void repeatedRevisionIsNotSettledTwice() {
        when(transactions.existsByUserIdAndReasonAndReferenceTypeAndReferenceId(7L, "WORD_CONTRIBUTION_REWARD",
                "MODERATION_REVISION", 50L)).thenReturn(true);
        assertThat(service.settle(7L, 10, CreditReason.WORD_CONTRIBUTION_REWARD, CreditReason.WORD_CONTRIBUTION_REVOKED,
                "WORD_CONTRIBUTION", 9L, 50L, "x")).isZero();
        verify(transactions, never()).save(any());
    }

    @Test void balanceOfUnknownUserIsZero() {
        when(users.findById(8L)).thenReturn(Optional.empty());
        assertThat(service.balance(8L)).isZero();
        assertThat(service.balance(7L)).isEqualTo(100);
    }
}
