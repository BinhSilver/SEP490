package com.jlas.auth.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class AuthRequestThrottleTest {
    private final AuthRequestThrottle throttle = new AuthRequestThrottle();

    @Test
    void loginAccountLimitNormalizesEmailAndSuccessResetsOnlyAccount() {
        for (int i = 0; i < 5; i++) throttle.assertLoginAllowed(" User@Example.com ", "10.0.0.1");
        assertLimited(() -> throttle.assertLoginAllowed("user@example.com", "10.0.0.2"));
        throttle.loginSucceeded(" USER@example.com ");
        throttle.assertLoginAllowed("user@example.com", "10.0.0.2");
    }

    @Test
    void loginIpLimitIsSharedAcrossAccountsAndNotResetBySuccess() {
        for (int i = 0; i < 60; i++) throttle.assertLoginAllowed("user" + i + "@example.com", "10.0.0.1");
        throttle.loginSucceeded("user0@example.com");
        assertLimited(() -> throttle.assertLoginAllowed("new@example.com", "10.0.0.1"));
        throttle.assertLoginAllowed("new@example.com", "10.0.0.2");
    }

    @Test
    void resetSendHasOnePerAccountAndSeparateCheckAllowance() {
        throttle.assertPasswordResetSendAllowed(" User@Example.com ", "10.0.0.1");
        assertLimited(() -> throttle.assertPasswordResetSendAllowed("user@example.com", "10.0.0.2"));
        for (int i = 0; i < 20; i++) throttle.assertPasswordResetCheckAllowed("user@example.com", "10.0.0.2");
        assertLimited(() -> throttle.assertPasswordResetCheckAllowed("user@example.com", "10.0.0.3"));
    }

    @Test
    void resetSendIpLimitAppliesAcrossDifferentAccounts() {
        for (int i = 0; i < 10; i++) throttle.assertPasswordResetSendAllowed("user" + i + "@example.com", "ip");
        assertLimited(() -> throttle.assertPasswordResetSendAllowed("another@example.com", "ip"));
    }

    private static void assertLimited(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS));
    }
}
