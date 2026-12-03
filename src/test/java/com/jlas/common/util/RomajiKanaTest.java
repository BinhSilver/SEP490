package com.jlas.common.util;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RomajiKanaTest {
    @Test void transliteratesHepburnKunreiAndImeForms() {
        assertThat(RomajiKana.toHiragana("GAKKOU")).isEqualTo("がっこう");
        assertThat(RomajiKana.toHiragana("sushi")).isEqualTo("すし");
        assertThat(RomajiKana.toHiragana("susi")).isEqualTo("すし");
        assertThat(RomajiKana.toHiragana("matcha")).isEqualTo("まっちゃ");
        assertThat(RomajiKana.toHiragana("kin'youbi")).isEqualTo("きんようび");
        assertThat(RomajiKana.toHiragana("nni")).isEqualTo("んに");
        assertThat(RomajiKana.toHiragana("nn")).isEqualTo("ん");
    }

    @Test void preservesUnknownAndHandlesEmptyInput() {
        assertThat(RomajiKana.toHiragana("")).isEmpty();
        assertThat(RomajiKana.toHiragana("abc? 123")).contains("? 123");
        assertThat(RomajiKana.toHiragana("ka-na")).isEqualTo("かーな");
        assertThatThrownBy(() -> RomajiKana.toHiragana(null)).isInstanceOf(NullPointerException.class);
    }
}
