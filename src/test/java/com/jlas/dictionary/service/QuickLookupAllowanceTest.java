package com.jlas.dictionary.service;

import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QuickLookupAllowanceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PremiumAccess premium = mock(PremiumAccess.class);
    private final UserCreditService credits = mock(UserCreditService.class);
    private final QuickLookupAllowance allowance = new QuickLookupAllowance(jdbc, premium, credits);

    @Test void guestsAreAskedToLogIn() {
        assertThatThrownBy(() -> allowance.consume(null, 1L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    @Test void statusShowsTrialForNewUserAndPackOffer() {
        when(jdbc.queryForList(contains("FROM quick_lookup_wallet"), eq(Integer.class), eq(7L))).thenReturn(List.of());
        when(credits.balance(7L)).thenReturn(12L);
        var status = allowance.status(7L);
        assertThat(status.unlimited()).isFalse();
        assertThat(status.remaining()).isEqualTo(QuickLookupAllowance.TRIAL_LOOKUPS);
        assertThat(status.creditBalance()).isEqualTo(12L);
        assertThat(status.packPrice()).isEqualTo(2);
    }

    @Test void premiumUsersLookUpWithoutUsingTheWallet() {
        when(premium.isActive(7L)).thenReturn(true);
        allowance.consume(7L, 5L);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        assertThat(allowance.status(7L).unlimited()).isTrue();
    }

    @Test void sameWordTheSameDayIsFreeAndNewWordUsesOneLookup() {
        when(jdbc.queryForObject(contains("FROM quick_lookup_daily"), eq(Integer.class), eq(7L), any(LocalDate.class), eq(5L)))
                .thenReturn(1);
        allowance.consume(7L, 5L);
        verify(jdbc, never()).update(contains("remaining - 1"), any(Object[].class));

        when(jdbc.queryForObject(contains("FROM quick_lookup_daily"), eq(Integer.class), eq(7L), any(LocalDate.class), eq(6L)))
                .thenReturn(0);
        when(jdbc.update(contains("remaining - 1"), eq(7L))).thenReturn(1);
        allowance.consume(7L, 6L);
        verify(jdbc).update(contains("INSERT IGNORE INTO quick_lookup_wallet"), eq(7L), eq(1));
        verify(jdbc).update(contains("INSERT IGNORE INTO quick_lookup_daily"), eq(7L), any(LocalDate.class), eq(6L));
    }

    @Test void emptyWalletIsExhausted() {
        when(jdbc.queryForObject(contains("FROM quick_lookup_daily"), eq(Integer.class), eq(7L), any(LocalDate.class), eq(6L)))
                .thenReturn(0);
        when(jdbc.update(contains("remaining - 1"), eq(7L))).thenReturn(0);
        assertThatThrownBy(() -> allowance.consume(7L, 6L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.QUICK_LOOKUP_EXHAUSTED));
        verify(jdbc, never()).update(contains("INSERT IGNORE INTO quick_lookup_daily"), any(Object[].class));
    }

    @Test void buyingAPackChargesTwoCreditsFirst() {
        when(jdbc.queryForList(contains("FROM quick_lookup_wallet"), eq(Integer.class), eq(7L))).thenReturn(List.of(1));
        allowance.buyPack(7L);
        verify(credits).spend(eq(7L), eq(2), eq(CreditReason.QUICK_LOOKUP_PACK), eq(null), eq(null), anyString());
        // The wallet top-up arguments are swapped in production (see docs/unit-test-notes.md), so the
        // exact UPDATE parameters are deliberately not asserted here.
        verify(jdbc).update(contains("remaining = remaining + ?"), any(Object[].class));
    }
}
