package com.jlas.flashcard.util;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SrsUtilTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 14, 0);

    @Test void newCardPassesThroughOneSixAndMultipliedIntervals() {
        var first = SrsUtil.review(SrsUtil.State.of(null, null, null, null), 5, NOW);
        assertThat(first.repetitions()).isEqualTo(1);
        assertThat(first.intervalDays()).isEqualTo(1);
        assertThat(first.nextReviewAt()).isEqualTo(LocalDateTime.of(2026, 12, 3, 0, 0));
        var second = SrsUtil.review(new SrsUtil.State(1, 1, first.easiness(), first.nextReviewAt()), 5, first.nextReviewAt());
        assertThat(second.intervalDays()).isEqualTo(6);
        var third = SrsUtil.review(new SrsUtil.State(2, 6, second.easiness(), second.nextReviewAt()), 5, second.nextReviewAt());
        assertThat(third.status()).isEqualTo("MASTERED");
        assertThat(third.intervalDays()).isGreaterThan(6);
    }

    @Test void earlyPassKeepsScheduleButFailureResetsIt() {
        var state = new SrsUtil.State(3, 6, new BigDecimal("2.50"), NOW.plusDays(2));
        assertThat(SrsUtil.review(state, 3, NOW).scheduled()).isFalse();
        var failed = SrsUtil.review(state, 2, NOW);
        assertThat(failed.repetitions()).isZero();
        assertThat(failed.intervalDays()).isEqualTo(1);
        assertThat(failed.easiness()).isLessThan(state.easiness());
        assertThat(SrsUtil.review(new SrsUtil.State(0, 0, new BigDecimal("1.30"), null), 0, NOW).easiness()).isEqualByComparingTo("1.30");
    }

    @Test void clampsInputsAndPreviewsSixChoices() {
        assertThat(SrsUtil.clampQuality(-2)).isZero();
        assertThat(SrsUtil.clampQuality(8)).isEqualTo(5);
        assertThat(SrsUtil.State.of(-1, 999999, null, null).intervalDays()).isEqualTo(SrsUtil.MAX_INTERVAL_DAYS);
        assertThat(SrsUtil.isDue(NOW, NOW)).isTrue();
        assertThat(SrsUtil.isDue(NOW.plusSeconds(1), NOW)).isFalse();
        assertThat(SrsUtil.preview(SrsUtil.State.of(null, null, null, null), NOW)).containsEntry(0, 1).containsEntry(5, 1).hasSize(6);
    }
}
