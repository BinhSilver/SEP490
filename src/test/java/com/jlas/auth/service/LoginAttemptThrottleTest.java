package com.jlas.auth.service;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class LoginAttemptThrottleTest {
    @Test void delegatesChecksAndSuccessToRequestThrottle() {
        var requests = mock(AuthRequestThrottle.class);
        var throttle = new LoginAttemptThrottle(requests);
        throttle.assertAllowed("a@test.vn", "1.2.3.4");
        throttle.recordSuccess("a@test.vn", "1.2.3.4");
        verify(requests).assertLoginAllowed("a@test.vn", "1.2.3.4");
        verify(requests).loginSucceeded("a@test.vn");
    }
}
