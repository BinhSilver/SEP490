package com.jlas.learning.service.impl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KanaAnswerMatcherTest {
    @Test void acceptsEquivalentScriptsAndLongVowels() {
        assertThat(KanaAnswerMatcher.matches("コウ", "こう")).isTrue();
        assertThat(KanaAnswerMatcher.matches("コウ", "kou")).isTrue();
        assertThat(KanaAnswerMatcher.matches("コウ", "kō")).isTrue();
        assertThat(KanaAnswerMatcher.matches("コウ", "コー")).isTrue();
        assertThat(KanaAnswerMatcher.matches("しゃ", "sha")).isTrue();
        assertThat(KanaAnswerMatcher.matches("きって", "kitte")).isTrue();
    }

    @Test void ignoresPresentationSeparatorsButRejectsDifferentOrInvalidReadings() {
        assertThat(KanaAnswerMatcher.matches("こうこう", "kou-kou")).isTrue();
        assertThat(KanaAnswerMatcher.matches("こう", "こう ")).isTrue();
        assertThat(KanaAnswerMatcher.matches("こう", "こうじ")).isFalse();
        assertThat(KanaAnswerMatcher.matches("こう", "hello!")).isFalse();
        assertThat(KanaAnswerMatcher.matches(null, "kou")).isFalse();
        assertThat(KanaAnswerMatcher.matches("こう", " ")).isFalse();
    }
}
