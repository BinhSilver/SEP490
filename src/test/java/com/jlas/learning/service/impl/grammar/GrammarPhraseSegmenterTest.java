package com.jlas.learning.service.impl.grammar;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrammarPhraseSegmenterTest {
    @Test void keepsSeedWhitespaceTilesAndBlanksOneTile() {
        var practice = GrammarPhraseSegmenter.practice("私 は 学校 へ 行きます", "へ");
        assertThat(practice.spaced()).isTrue();
        assertThat(practice.parts()).containsExactly("私", "は", "学校", "へ", "行きます");
        assertThat(practice.prompt()).contains("_____");
        assertThat(practice.answer()).isNotBlank();
        assertThat(practice.text()).isEqualTo("私 は 学校 へ 行きます");
    }

    @Test void blanksTheLiteralPatternWithinAnUnspacedSentence() {
        var practice = GrammarPhraseSegmenter.practice("領収書をお願いします。", "〜をお願いします");
        assertThat(practice.spaced()).isFalse();
        assertThat(practice.text()).isEqualTo("領収書をお願いします。");
        assertThat(practice.answer()).isEqualTo("をお願いします");
        assertThat(practice.prompt()).isEqualTo("領収書_____。");
        assertThat(practice.parts()).hasSizeLessThanOrEqualTo(GrammarPhraseSegmenter.MAX_PARTS);
    }

    @Test void usesFirstSentenceAndCanExtractTheLongestPatternLiteral() {
        assertThat(GrammarPhraseSegmenter.patternCore("〜を担当いたします…〇〇"))
                .isEqualTo("を担当いたします");
        assertThat(GrammarPhraseSegmenter.withoutLeadingParticle("をお願いします"))
                .isEqualTo("お願いします");
        assertThat(GrammarPhraseSegmenter.practice("", "〜です").parts()).isEmpty();
        assertThat(GrammarPhraseSegmenter.practice("今日は晴れです。明日は雨です。", "晴れ"))
                .extracting(GrammarPhraseSegmenter.Practice::text).isEqualTo("今日は晴れです。");
    }
}
