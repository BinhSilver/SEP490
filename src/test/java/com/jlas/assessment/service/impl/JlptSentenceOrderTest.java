package com.jlas.assessment.service.impl;

import com.jlas.assessment.dto.JlptAdminQuestionRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

class JlptSentenceOrderTest {
    private static JlptAdminQuestionRequest request(String type, String prompt, Integer choice, List<Integer> order) {
        return new JlptAdminQuestionRequest(1L, 1, type, prompt, null,
                List.of("a", "b", "c", "d"), choice, null, null, null, null,
                null, null, null, order, null);
    }

    @Test void readsOnlyCompletePermutation() {
        assertThat(JlptSentenceOrder.read("[4,1,3,2]")).containsExactly(4, 1, 3, 2);
        for (Object value : List.of("[1,2,3]", "[1,1,3,4]", "[0,2,3,4]", "[1,2,3,5]", "broken"))
            assertThat(JlptSentenceOrder.read(value)).isEmpty();
        assertThat(JlptSentenceOrder.read(null)).isEmpty();
    }

    @Test void identifiesStarInFourBlanksIgnoringRubyMarkup() {
        assertThat(JlptSentenceOrder.starPosition("___ ___★___ ___ ___")).isEqualTo(1);
        assertThat(JlptSentenceOrder.starPosition("<ruby>字<rt>___</rt></ruby>___ ___★___ ___ ___")).isEqualTo(1);
        assertThat(JlptSentenceOrder.starPosition("___ ___★___ ___★___ ___")).isEqualTo(-1);
        assertThat(JlptSentenceOrder.starPosition("___ ___★___ ___")).isEqualTo(-1);
    }

    @Test void derivesStarChoiceAndSerializedOrder() {
        var input = request("SENTENCE_COMPOSITION", "___ ___★___ ___ ___", 3, List.of(2, 3, 4, 1));
        assertThat(JlptSentenceOrder.correctChoice(input)).isEqualTo(3);
        assertThat(JlptSentenceOrder.write(input)).isEqualTo("[2, 3, 4, 1]");
        var simple = request("MULTIPLE_CHOICE", "prompt", 2, null);
        assertThat(JlptSentenceOrder.correctChoice(simple)).isEqualTo(2);
        assertThat(JlptSentenceOrder.write(simple)).isNull();
    }

    @Test void rejectsInconsistentAndInvalidOrders() {
        for (var input : List.of(
                request("SENTENCE_COMPOSITION", "___ ___★___ ___ ___", 1, List.of(2, 3, 4, 1)),
                request("SENTENCE_COMPOSITION", "___ ___★___ ___ ___", null, List.of(1, 1, 3, 4)),
                request("MULTIPLE_CHOICE", "___ ___★___ ___ ___", null, List.of(1, 2, 3, 4)),
                request("SENTENCE_COMPOSITION", "___ ★___ ___", null, List.of(1, 2, 3, 4)))) {
            assertThatThrownBy(() -> JlptSentenceOrder.correctChoice(input))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }
}
