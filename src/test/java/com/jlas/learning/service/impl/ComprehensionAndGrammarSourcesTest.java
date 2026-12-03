package com.jlas.learning.service.impl;

import com.jlas.assessment.entity.AssessmentQuestion;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** CompiledComprehensionSelection and ReviewedGrammarApplications. */
class ComprehensionAndGrammarSourcesTest {
    private static AssessmentQuestion row(long id, String code, String context) {
        return AssessmentQuestion.builder().id(id).sourceCode(code).contextJson(context).build();
    }

    @Test void heldChapterPassagesAreReplacedFromThePoolByChapterHint() {
        var chapter = List.of(
                row(1, "LP-OWNED-JLAS-N4-C06-READ-P1-Q1", "{\"labels\":{\"review\":\"ACCEPTED\",\"grammar_refs\":[\"G1\"]}}"),
                row(2, "LP-OWNED-JLAS-N4-C06-READ-P1-Q2", null),
                row(3, "LP-OWNED-JLAS-N4-C06-READ-P2-Q1", "{\"labels\":{\"review\":\"HOLD\"}}"));
        var pool = List.of(
                row(10, "LP-OWNED-JLAS-N4-POOL-READ-P7-Q1", "{\"labels\":{\"review\":\"REVIEWED\",\"chapter_hint\":6}}"),
                row(11, "LP-OWNED-JLAS-N4-POOL-READ-P8-Q1", "{\"labels\":{\"review\":\"REVIEWED\",\"chapter_hint\":6,\"grammar_refs\":[\"G1\"]}}"),
                row(12, "LP-OWNED-JLAS-N4-POOL-READ-P9-Q1", "{\"labels\":{\"review\":\"REVIEWED\",\"chapter_hint\":7}}"),
                row(13, "LP-OWNED-JLAS-N4-POOL-READ-P5-Q1", "{\"pool\":true,\"labels\":{\"review\":\"REVIEWED\",\"chapter_hint\":6}}"));
        var result = CompiledComprehensionSelection.select(chapter, () -> pool, 6, "READING", "N4");
        // one held passage → one replacement, preferring the one sharing grammar refs with the chapter
        assertThat(result.ids()).containsExactly(1L, 2L, 11L);
        assertThat(result.gapReason()).isNull();
    }

    @Test void chapterWithNothingUsableReportsNotReady() {
        var chapter = List.of(row(3, "LP-OWNED-JLAS-N4-C06-LISTEN-P2-Q1", "{\"labels\":{\"review\":\"DRAFT\"}}"));
        var result = CompiledComprehensionSelection.select(chapter, List::of, 6, "LISTENING", "N4");
        assertThat(result.ids()).isEmpty();
        assertThat(result.gapReason()).isEqualTo("COMPILED_LISTENING_NOT_READY");
        assertThat(CompiledComprehensionSelection.select(List.of(), List::of, 6, "READING", "N4").gapReason()).isNull();
    }

    @Test void reviewedGrammarApplicationsMatchPatternIgnoringSpacesAndTildes() {
        var item = new ReviewedGrammarApplications.Item("a1", "N4", "～ても いい", "", "", List.of("a", "b"), 0, "", "", "");
        var anyLevel = new ReviewedGrammarApplications.Item("a2", null, "てもいい", "", "", List.of(), 0, "", "", "");
        var apps = new ReviewedGrammarApplications(List.of(item, anyLevel));
        assertThat(apps.forPattern("〜てもいい", null)).hasSize(2);
        assertThat(apps.forPattern("てもいい", "N5")).extracting(ReviewedGrammarApplications.Item::id).containsExactly("a2");
        assertThat(apps.forPattern("other", "N4")).isEmpty();
        assertThat(ReviewedGrammarApplications.key(null)).isEmpty();
        assertThat(ReviewedGrammarApplications.shared()).isNotNull();
    }
}
