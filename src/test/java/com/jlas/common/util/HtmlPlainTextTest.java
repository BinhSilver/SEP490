package com.jlas.common.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HtmlPlainTextTest {
    @Test void stripsTagsKeepsBlockBreaksAsSpacesAndUnescapesEntities() {
        assertThat(HtmlPlainText.from("<p>Xin chào</p><div>bạn<br/>nhé</div>")).isEqualTo("Xin chào bạn nhé");
        // &nbsp; becomes U+00A0, which the whitespace collapse (ASCII \s) keeps as-is
        assertThat(HtmlPlainText.from("Xin&nbsp;chào")).isEqualTo("Xin chào");
        assertThat(HtmlPlainText.from("<ul><li>a</li><li>b &amp; c</li></ul>")).isEqualTo("a b & c");
        assertThat(HtmlPlainText.from("<b>đậm</b>  \n chữ")).isEqualTo("đậm chữ");
    }

    @Test void blankOrTagOnlyInputBecomesNull() {
        assertThat(HtmlPlainText.from(null)).isNull();
        assertThat(HtmlPlainText.from("   ")).isNull();
        assertThat(HtmlPlainText.from("<p></p><br>")).isNull();
    }
}
