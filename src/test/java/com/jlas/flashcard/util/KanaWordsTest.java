package com.jlas.flashcard.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KanaWordsTest {
    @Test
    void detectsHanCharactersAndKanaOnlyWords() {
        assertThat(KanaWords.hasKanji("食べる")).isTrue();
        assertThat(KanaWords.hasKanji("コーヒー")).isFalse();
        assertThat(KanaWords.hasKanji(null)).isFalse();
        assertThat(KanaWords.isKanaOnly(" コーヒー・てすと ")).isTrue();
        assertThat(KanaWords.isKanaOnly("食べる")).isFalse();
        assertThat(KanaWords.isKanaOnly("kana")).isFalse();
        assertThat(KanaWords.isKanaOnly("  ")).isFalse();
        assertThat(KanaWords.isKanaOnly(null)).isFalse();
    }

    @Test
    void importPreservesTypedReadingAndRemovesHanVietForKana() {
        var kanji = KanaWords.parseImportLine(" 食べる - たべる : eat (THỰC) ").orElseThrow();
        assertThat(kanji.front()).isEqualTo("食べる");
        assertThat(kanji.reading()).isEqualTo("たべる");
        assertThat(kanji.meaning()).isEqualTo("eat");
        assertThat(kanji.hanViet()).isEqualTo("THỰC");

        var kana = KanaWords.parseImportLine("コーヒー : coffee (ignored)").orElseThrow();
        assertThat(kana.reading()).isEmpty();
        assertThat(kana.hanViet()).isNull();
        assertThat(KanaWords.parseImportLine("食べる : eat ( )").orElseThrow().hanViet()).isNull();
    }

    @Test
    void malformedImportLinesAreRejected() {
        assertThat(KanaWords.parseImportLine(null)).isEmpty();
        assertThat(KanaWords.parseImportLine("no separator")).isEmpty();
    }
}
