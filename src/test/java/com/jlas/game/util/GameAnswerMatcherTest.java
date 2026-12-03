package com.jlas.game.util;

import com.jlas.game.enums.DeckField;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class GameAnswerMatcherTest {
    @Test void acceptsKanaRomajiAndLongVowelVariants() {
        assertThat(GameAnswerMatcher.matches(DeckField.HIRAGANA, "がっこう", "gakkou")).isTrue();
        assertThat(GameAnswerMatcher.matches(DeckField.HIRAGANA, "ガッコウ", "がっこ")).isTrue();
        assertThat(GameAnswerMatcher.matches(DeckField.KANJI, "学校", "学校")).isTrue();
        assertThat(GameAnswerMatcher.matches(DeckField.KANJI, "学校", "gakkou")).isFalse();
        assertThat(GameAnswerMatcher.matches(DeckField.HIRAGANA, "ねこ", "いぬ")).isFalse();
    }

    @Test void acceptsVietnameseAccentsAndListedVariants() {
        assertThat(GameAnswerMatcher.matches(DeckField.MEANING, "con mèo (động vật); mèo nhà", "con meo")).isTrue();
        assertThat(GameAnswerMatcher.matches(DeckField.MEANING, "con mèo; mèo nhà", "MÈO NHÀ!")).isTrue();
        assertThat(GameAnswerMatcher.matches(DeckField.HAN_VIET, "đại học", "dai hoc")).isTrue();
        assertThat(GameAnswerMatcher.matches(DeckField.MEANING, "mèo", "chó")).isFalse();
    }

    @Test void rejectsBlankInputs() {
        assertThat(GameAnswerMatcher.matches(DeckField.HIRAGANA, null, "neko")).isFalse();
        assertThat(GameAnswerMatcher.matches(DeckField.HIRAGANA, "ねこ", null)).isFalse();
        assertThat(GameAnswerMatcher.matches(DeckField.HIRAGANA, "ねこ", "  ")).isFalse();
        assertThat(GameAnswerMatcher.variants("a / b (note)")).contains("a", "b");
    }
}
