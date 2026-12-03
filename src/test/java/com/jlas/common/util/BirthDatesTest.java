package com.jlas.common.util;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BirthDatesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Test void ageCountsOnlyCompletedBirthdays() {
        assertThat(BirthDates.ageOn(LocalDate.of(2000, 12, 3), TODAY)).isEqualTo(26);
        assertThat(BirthDates.ageOn(LocalDate.of(2000, 12, 4), TODAY)).isEqualTo(25);
    }

    @Test void plausibleAgeIsSixToOneHundredTwentyInclusive() {
        assertThat(BirthDates.isPlausible(TODAY.minusYears(6), TODAY)).isTrue();
        assertThat(BirthDates.isPlausible(TODAY.minusYears(6).plusDays(1), TODAY)).isFalse();
        assertThat(BirthDates.isPlausible(TODAY.minusYears(120), TODAY)).isTrue();
        assertThat(BirthDates.isPlausible(TODAY.minusYears(121), TODAY)).isFalse();
        assertThat(BirthDates.isPlausible(TODAY.plusDays(1), TODAY)).isFalse();
        assertThat(BirthDates.isPlausible(null, TODAY)).isFalse();
        assertThat(BirthDates.today()).isEqualTo(LocalDate.now(BirthDates.ZONE));
    }
}
