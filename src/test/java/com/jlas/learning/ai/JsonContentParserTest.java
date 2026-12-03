package com.jlas.learning.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsonContentParserTest {
    @Test void parsesPlainFencedAndEmbeddedJson() {
        assertThat(JsonContentParser.extractJson("{\"a\":1}").path("a").asInt()).isEqualTo(1);
        assertThat(JsonContentParser.extractJson("```json\n[1,2]\n```").size()).isEqualTo(2);
        assertThat(JsonContentParser.extractJson("Đây là kết quả: {\"plan\":\"ok\"} cảm ơn").path("plan").asText())
                .isEqualTo("ok");
        assertThat(JsonContentParser.extractJson("list [1, 2, 3] end").isArray()).isTrue();
    }

    @Test void repairsTrailingCommasFromSmallModels() {
        assertThat(JsonContentParser.repairJson("{\"a\":1,}")).isEqualTo("{\"a\":1}");
        assertThat(JsonContentParser.extractJson("{\"a\":[1,2,],}").path("a").size()).isEqualTo(2);
        assertThat(JsonContentParser.repairJson(null)).isNull();
    }

    @Test void nonJsonOrScalarContentGivesNull() {
        assertThat(JsonContentParser.extractJson(null)).isNull();
        assertThat(JsonContentParser.extractJson("  ")).isNull();
        assertThat(JsonContentParser.extractJson("không có json")).isNull();
        assertThat(JsonContentParser.extractJson("42")).isNull();
        assertThat(JsonContentParser.extractJson("} broken {")).isNull();
    }
}
