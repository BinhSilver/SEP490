package com.jlas.dictionary.util;

import com.jlas.dictionary.util.DictionaryUtil.SearchMode;
import com.jlas.jlptpath.entity.JpathGrammar;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/** DictionaryUtil and GrammarText. */
class DictionaryTextUtilsTest {
    @Test void normalizationAppliesNfkcWhitespaceAndKatakanaToHiragana() {
        assertThat(DictionaryUtil.normalizeText("  ｶﾀｶﾅ　 abc  ")).isEqualTo("カタカナ abc");
        assertThat(DictionaryUtil.normalizeReading("コーヒー")).isEqualTo("こーひー");
        assertThat(DictionaryUtil.normalizeReading("ヽヾ")).isEqualTo("ゝゞ");
        assertThat(DictionaryUtil.normalizeText(null)).isEmpty();
    }

    @Test void classifyPrefersKanjiThenKanaThenRomajiElseVietnamese() {
        assertThat(DictionaryUtil.classify("食べる")).isEqualTo(SearchMode.KANJI);
        assertThat(DictionaryUtil.classify("たべる")).isEqualTo(SearchMode.HIRAGANA);
        assertThat(DictionaryUtil.classify("テレビ")).isEqualTo(SearchMode.KATAKANA);
        assertThat(DictionaryUtil.classify("taberu")).isEqualTo(SearchMode.ROMAJI);
        assertThat(DictionaryUtil.classify("ăn cơm")).isEqualTo(SearchMode.VIETNAMESE);
        assertThat(DictionaryUtil.isKanjiCodepoint("𠮟".codePointAt(0))).isTrue();
        assertThat(DictionaryUtil.isAllHiragana("")).isFalse();
    }

    @Test void grammarNormalizeDropsPlaceholdersAndSeparators() {
        assertThat(GrammarText.normalize("N + について")).isEqualTo("について");
        assertThat(GrammarText.normalize("V ＋ ながら")).isEqualTo("ながら");
        assertThat(GrammarText.normalize("～ても いい")).isEqualTo("てもいい");
        assertThat(GrammarText.normalize(null)).isEmpty();
        assertThat(GrammarText.core("Vて + しまう", "てしまう")).isEqualTo("てしまう");
    }

    @Test void rankOrdersExactPrefixContainsAndMeaningMatches() {
        var grammar = new JpathGrammar();
        ReflectionTestUtils.setField(grammar, "pattern", "～について");
        ReflectionTestUtils.setField(grammar, "familyKey", "について");
        ReflectionTestUtils.setField(grammar, "meaningVi", "về, liên quan đến");
        assertThat(GrammarText.rank(grammar, List.of(), "について")).isZero();
        assertThat(GrammarText.rank(grammar, List.of(), "につい")).isEqualTo(1);
        assertThat(GrammarText.rank(grammar, List.of(), "つい")).isEqualTo(2);
        assertThat(GrammarText.rank(grammar, List.of(), "liên quan")).isEqualTo(3);
        assertThat(GrammarText.rank(grammar, List.of(), "xyz")).isEqualTo(Integer.MAX_VALUE);
        assertThat(GrammarText.rank(grammar, List.of(), " ")).isEqualTo(Integer.MAX_VALUE);
    }

    @Test void furiganaTokensSplitMarkedReadings() {
        assertThat(GrammarText.furiganaTokens("私(わたし)は学生(がくせい)です", null)).containsExactly(
                new GrammarText.Token("私", "わたし"), new GrammarText.Token("は", null),
                new GrammarText.Token("学生", "がくせい"), new GrammarText.Token("です", null));
        assertThat(GrammarText.furiganaTokens(" ", "ねこ")).containsExactly(new GrammarText.Token("ねこ", null));
        assertThat(GrammarText.furiganaTokens(null, null)).isEmpty();
    }
}
