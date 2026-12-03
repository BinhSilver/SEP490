package com.jlas.game.runtime;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArenaRateLimiterTest {
    @Test
    void limitAppliesPerUserAndActionAtBoundary() {
        var limiter = new ArenaRateLimiter();
        limiter.check(1L, "answer", 2);
        limiter.check(1L, "answer", 2);
        limiter.check(1L, "move", 2);
        limiter.check(2L, "answer", 2);

        assertThatThrownBy(() -> limiter.check(1L, "answer", 2))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS));
        assertThatCode(limiter::purge).doesNotThrowAnyException();
    }
}
