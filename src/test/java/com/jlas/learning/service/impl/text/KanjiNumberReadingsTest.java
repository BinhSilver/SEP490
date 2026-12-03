package com.jlas.learning.service.impl.text;

import com.atilika.kuromoji.ipadic.Token;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KanjiNumberReadingsTest {
    @Test void recognizesOnlyKanjiNumeralsAndKnownSingleCharacterCounters() {
        assertThat(KanjiNumberReadings.isKanjiNumeral("二十")).isTrue();
        assertThat(KanjiNumberReadings.isKanjiNumeral("二冊")).isFalse();
        assertThat(KanjiNumberReadings.isKanjiNumeral("")).isFalse();
        assertThat(KanjiNumberReadings.isKnownNounCounter("冊")).isTrue();
        assertThat(KanjiNumberReadings.isKnownNounCounter("週間")).isFalse();
    }

    @Test void appliesIrregularReadingsForCounters() {
        assertThat(read("二十", "分", "フン")).isEqualTo("にじゅっぷん");
        assertThat(read("三", "階", "カイ")).isEqualTo("さんがい");
        assertThat(read("二", "人", "ニン")).isEqualTo("ふたり");
        assertThat(read("二十", "日", "ニチ")).isEqualTo("はつか");
        assertThat(read("四", "時", "ジ")).isEqualTo("よじ");
        assertThat(read("零", "分", "フン")).isEqualTo("れいふん");
        assertThat(read("二", "冊", "サツ")).isEqualTo("にさつ");
    }

    @Test void declinesAmbiguousOrMalformedNumbers() {
        assertThat(read("一", "日", "ニチ")).isNull();
        assertThat(read("二", "箱", "ハコ")).isNull();
        assertThat(read("二", "冊", "*")).isNull();
        assertThat(read("一十", null, null)).isNull();
        assertThat(read("〇", null, null)).isNull();
        assertThat(read("十", null, null)).isEqualTo("じゅう");
        assertThat(KanjiNumberReadings.read(List.of(), null)).isNull();
    }

    private static String read(String number, String counter, String reading) {
        Token numToken = mock(Token.class);
        when(numToken.getSurface()).thenReturn(number);
        Token counterToken = null;
        if (counter != null) {
            counterToken = mock(Token.class);
            when(counterToken.getSurface()).thenReturn(counter);
            when(counterToken.getReading()).thenReturn(reading);
        }
        return KanjiNumberReadings.read(List.of(numToken), counterToken);
    }
}
