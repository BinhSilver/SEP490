package com.jlas.assessment.service.impl;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JlptFuriganaServiceImplTest {
    private final JlptFuriganaServiceImpl service = new JlptFuriganaServiceImpl();

    @Test void annotatesKanjiWithHiraganaRuby() {
        assertThat(service.annotate(List.of("学生です"))).containsExactly("<ruby>学生<rt>がくせい</rt></ruby>です");
        assertThat(service.annotate(List.of("ひらがな"))).containsExactly("ひらがな");
    }

    @Test void existingRubyIsReplacedInsteadOfNested() {
        assertThat(service.annotate(List.of("<ruby>学生<rp>(</rp><rt>がくせい</rt><rp>)</rp></ruby>")))
                .containsExactly("<ruby>学生<rt>がくせい</rt></ruby>");
    }

    @Test void keepsOnlySafeFormattingTagsAndEscapesText() {
        assertThat(service.annotate(List.of("<U>ねこ</U><br /><script>x</script>&")))
                .containsExactly("<u>ねこ</u><br/>x&amp;");
        assertThat(service.annotate(List.of("a  <b>b</b>"))).containsExactly("a  <b>b</b>");
    }

    @Test void annotatesEachFragmentIndependently() {
        assertThat(service.annotate(List.of("", "\"'"))).containsExactly("", "&quot;&#39;");
    }
}
