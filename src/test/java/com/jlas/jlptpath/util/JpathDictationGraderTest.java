package com.jlas.jlptpath.util;

import com.jlas.jlptpath.enums.JpathRetypeVerdict;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JpathDictationGraderTest {
    @Test void exactAnswersIgnoreKatakanaSpacesAndPunctuation() {
        assertThat(JpathDictationGrader.grade("わたしは がくせいです。", "わたしはがくせいです", null)).isEqualTo(JpathRetypeVerdict.EXACT);
        assertThat(JpathDictationGrader.grade("ネコ", "ねこ", List.of())).isEqualTo(JpathRetypeVerdict.EXACT);
    }

    @Test void romajiInputIsConvertedAndAlternativeFormsAccepted() {
        assertThat(JpathDictationGrader.grade("neko", "ねこ", null)).isEqualTo(JpathRetypeVerdict.EXACT);
        assertThat(JpathDictationGrader.grade("いぬ", "ねこ", List.of("いぬ"))).isEqualTo(JpathRetypeVerdict.EXACT);
    }

    @Test void emptyOrUnrelatedInputIsWrong() {
        assertThat(JpathDictationGrader.grade(" 。", "ねこ", null)).isEqualTo(JpathRetypeVerdict.WRONG);
        assertThat(JpathDictationGrader.grade(null, "ねこ", null)).isEqualTo(JpathRetypeVerdict.WRONG);
        assertThat(JpathDictationGrader.grade("さかな", "ねこ", null)).isEqualTo(JpathRetypeVerdict.WRONG);
    }

    @Test void slipMoreThanOneCharacterLongIsNotMinor() {
        var verdict = JpathDictationGrader.grade("がくせいです", "わたしはがくせいです", null);
        assertThat(verdict).isNotEqualTo(JpathRetypeVerdict.EXACT).isNotEqualTo(JpathRetypeVerdict.MINOR);
    }
}
