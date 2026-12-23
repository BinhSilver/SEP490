package com.jlas.assessment.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class JlptFuriganaServiceImplTest {

    private final JlptFuriganaServiceImpl service = new JlptFuriganaServiceImpl();

    private String annotate(String text) {
        return service.annotate(List.of(text)).get(0);
    }

    @Test
    void keepsOkuriganaOutsideTheRuby() {
        String html = annotate("木のいすを作ります。");
        assertThat(html).contains("<ruby>作<rt>つく</rt></ruby>り");
        assertThat(html).doesNotContain("<rt>つくり</rt>");
        assertThat(com.jlas.learning.service.impl.text.GeneratedFurigana.markup("作ります")).isEqualTo("{作|つく}ります");
        assertThat(com.jlas.learning.service.impl.text.GeneratedFurigana.markup("ひらがな")).isNull();
    }

    @Test
    void readsKanjiNumberWithItsCounterTogether() {
        String html = annotate("五月十日は町のお祭りです。");
        assertThat(html).doesNotContain("<ruby>十<rt>じゅう</rt></ruby>");
        assertThat(html).doesNotContain("<rt>にち</rt>");
    }

    @Test
    void escapesHtmlAndDropsOldRuby() {
        assertThat(annotate("<ruby>画家<rt>がか</rt></ruby>")).isEqualTo("<ruby>画家<rt>がか</rt></ruby>");
        assertThat(annotate("a&b")).isEqualTo("a&amp;b");
        assertThat(annotate("<u>本</u>")).isEqualTo("<u><ruby>本<rt>ほん</rt></ruby></u>");
    }
}
