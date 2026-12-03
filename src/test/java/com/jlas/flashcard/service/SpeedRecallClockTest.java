package com.jlas.flashcard.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpeedRecallClockTest {
    @Test void nowUsesUtcRatherThanMachineLocalZone() {
        Instant before = Clock.systemUTC().instant();
        LocalDateTime actual = new SpeedRecallClock().now();
        Instant after = Clock.systemUTC().instant();
        assertThat(actual.toInstant(ZoneOffset.UTC)).isBetween(before, after);
    }
}
