package com.jlas.learning.service.impl.text;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** GeneratedFurigana, GeneratedWordType, ReviewedWordType and JapaneseTokenizer run on the real Kuromoji dictionary. */
class TextHelpersTest {
    @Test void tokenizerSplitsJapaneseText() {
        assertThat(JapaneseTokenizer.tokenize("私は学生です")).extracting(t -> t.getSurface())
                .containsExactly("私", "は", "学生", "です");
    }

    @Test void furiganaMarksKanjiWordsAndKeepsOkurigana() {
        assertThat(GeneratedFurigana.markup("学生です")).isEqualTo("{学生|がくせい}です");
        assertThat(GeneratedFurigana.markup("食べる")).isEqualTo("{食|た}べる");
        assertThat(GeneratedFurigana.markup("ひらがなだけ")).isNull();
        assertThat(GeneratedFurigana.markup(null)).isNull();
        assertThat(GeneratedFurigana.toHiragana("ガクセイ")).isEqualTo("がくせい");
    }

    @Test void furiganaReadsVerbKuruBeforeNounsAndLeavesDigitCountersPlain() {
        assertThat(GeneratedFurigana.markup("来る人")).startsWith("{来|く}る");
        assertThat(GeneratedFurigana.markup("10月")).isNull();
    }

    @Test void furiganaReadsKanjiNumberWithCounterTogether() {
        assertThat(GeneratedFurigana.markup("三階")).isEqualTo("{三階|さんがい}");
    }

    @Test void generatedWordTypeLabelsCommonPartsOfSpeech() {
        assertThat(GeneratedWordType.labelFor("学生")).isEqualTo("Danh từ");
        assertThat(GeneratedWordType.labelFor("書く")).isEqualTo("Động từ nhóm I");
        assertThat(GeneratedWordType.labelFor("食べる")).isEqualTo("Động từ nhóm II");
        assertThat(GeneratedWordType.labelFor("勉強する")).isEqualTo("Động từ nhóm III");
        assertThat(GeneratedWordType.labelFor("高い")).isEqualTo("Tính từ đuôi い");
        assertThat(GeneratedWordType.labelFor("げんき［な］")).isEqualTo("Tính từ đuôi な");
        assertThat(GeneratedWordType.labelFor("～さん")).isEqualTo("Hậu tố");
        assertThat(GeneratedWordType.labelFor("本を読む")).isEqualTo(GeneratedWordType.PHRASE);
        assertThat(GeneratedWordType.labelFor(" ")).isNull();
        assertThat(GeneratedWordType.labelFor("（）")).isNull();
    }

    @Test void reviewedWordTypePrefersReviewedTablesThenSourceCodesThenGenerator() {
        assertThat(ReviewedWordType.labelFor("あさごはん", null)).isEqualTo("Danh từ");
        assertThat(ReviewedWordType.labelFor("x", "a-na")).isEqualTo("Tính từ đuôi な");
        // a plain verb source code is refined to its group from the expression
        assertThat(ReviewedWordType.labelFor("書く", "v")).isEqualTo("Động từ nhóm I");
        assertThat(ReviewedWordType.labelFor("x", " custom ")).isEqualTo("custom");
        assertThat(ReviewedWordType.labelFor("食べる", null)).isEqualTo("Động từ nhóm II");
        assertThat(ReviewedWordType.labelFor(null, null)).isNull();
    }
}
