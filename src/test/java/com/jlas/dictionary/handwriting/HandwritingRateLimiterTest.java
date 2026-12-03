package com.jlas.dictionary.handwriting;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HandwritingRateLimiterTest {
    private final AtomicLong millis = new AtomicLong(1_000_000);
    private final Clock clock = new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis.get()); }
    };

    @Test void slidingWindowOfOneMinutePerClient() {
        var limiter = new HandwritingRateLimiter(2, clock);
        limiter.check("ip:1");
        millis.addAndGet(30_000);
        limiter.check("ip:1");
        assertThatThrownBy(() -> limiter.check("ip:1")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS));
        assertThatCode(() -> limiter.check("ip:2")).doesNotThrowAnyException();
        // exactly 60 s after the first request it leaves the window
        millis.addAndGet(30_000);
        assertThatCode(() -> limiter.check("ip:1")).doesNotThrowAnyException();
    }

    @Test void rejectedRequestDoesNotExtendTheWindow() {
        var limiter = new HandwritingRateLimiter(1, clock);
        limiter.check("ip:1");
        millis.addAndGet(59_999);
        assertThatThrownBy(() -> limiter.check("ip:1")).isInstanceOf(ApiException.class);
        millis.addAndGet(1);
        assertThatCode(() -> limiter.check("ip:1")).doesNotThrowAnyException();
    }

    @Test void zeroLimitDisablesLimiting() {
        var limiter = new HandwritingRateLimiter(0, clock);
        for (int i = 0; i < 500; i++) limiter.check("ip:1");
    }
}
