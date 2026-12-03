package com.jlas.game.runtime;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class GameSchedulerTest {
    @Test void runsPastDueAndDelayedTasksAndSurvivesTaskException() throws Exception {
        var scheduler = new GameScheduler();
        try {
            var latch = new CountDownLatch(3);
            var calls = new AtomicInteger();
            scheduler.at(Instant.EPOCH, latch::countDown);
            scheduler.after(-1, () -> { calls.incrementAndGet(); latch.countDown(); });
            var repeating = scheduler.every(10, () -> {
                if (calls.incrementAndGet() == 2) throw new IllegalStateException("expected");
                latch.countDown();
            });
            assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(calls.get()).isGreaterThanOrEqualTo(3);
            repeating.cancel(false);
        } finally {
            scheduler.destroy();
        }
    }
}
