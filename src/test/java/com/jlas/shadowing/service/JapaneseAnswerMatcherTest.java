package com.jlas.shadowing.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class JapaneseAnswerMatcherTest {
    @Test
    void exactSurfaceIgnoresPunctuationWidthAndSpacing() {
        var result = JapaneseAnswerMatcher.matchSentence("日本、です。", null, "  日本です  ");
        assertThat(result.kind()).isEqualTo(JapaneseAnswerMatcher.MatchKind.EXACT_SURFACE);
        assertThat(result.score()).isEqualTo(100);
        assertThat(result.feedback()).isEmpty();
    }

    @Test
    void approvedFuriganaAcceptsKanaAndRomaji() {
        var kana = JapaneseAnswerMatcher.matchSentence("日本", "日本(にほん)", "ニホン");
        var romaji = JapaneseAnswerMatcher.matchSentence("日本", "日本(にほん)", "nihon");
        assertThat(kana.kind()).isEqualTo(JapaneseAnswerMatcher.MatchKind.EQUIVALENT);
        assertThat(romaji.kind()).isEqualTo(JapaneseAnswerMatcher.MatchKind.EQUIVALENT);
        assertThat(kana.score()).isEqualTo(100);
    }

    @Test
    void unrelatedHomophonousKanjiAndUnapprovedReadingAreRejected() {
        assertThat(JapaneseAnswerMatcher.matchSentence("橋", "橋(はし)", "箸").isCorrect()).isFalse();
        assertThat(JapaneseAnswerMatcher.matchSentence("日本", null, "にほん").isCorrect()).isFalse();
        assertThat(JapaneseAnswerMatcher.sentenceReading("日本", null)).isNull();
    }

    @Test
    void sentenceReadingUsesApprovedAnnotations() {
        assertThat(JapaneseAnswerMatcher.sentenceReading("日本です", "日本(にほん)です")).isEqualTo("にほんです");
    }

    @Test
    void clozeUsesSelectedOccurrenceAndExplicitReadingFallback() {
        assertThat(JapaneseAnswerMatcher.clozeReading("日本と日本", "日本(にほん)と日本(にっぽん)", "日本", 2))
                .isEqualTo("にっぽん");
        assertThat(JapaneseAnswerMatcher.matchCloze("日本", null, "日本", "にほん", 0, "にほん").isCorrect())
                .isTrue();
        assertThat(JapaneseAnswerMatcher.matchCloze("日本", null, "日本", null, 0, "にほん").isCorrect())
                .isFalse();
    }

    @Test
    void partialFeedbackShowsOnlyMatchedExpectedSpan() {
        var result = JapaneseAnswerMatcher.matchSentence("日本語", "日本(にほん)語(ご)", "にほんx");
        assertThat(result.kind()).isEqualTo(JapaneseAnswerMatcher.MatchKind.NONE);
        assertThat(result.score()).isBetween(1, 99);
        assertThat(result.feedback()).anySatisfy(part -> {
            assertThat(part.matched()).isTrue();
            assertThat(part.text()).contains("日本");
        });
        assertThat(result.feedback()).anySatisfy(part -> assertThat(part.matched()).isFalse());
    }
}
