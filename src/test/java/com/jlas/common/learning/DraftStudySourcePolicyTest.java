package com.jlas.common.learning;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DraftStudySourcePolicyTest {
    @Test void onlyN3LearningPathDraftIsOpen() {
        assertThat(DraftStudySourcePolicy.isOpenDraftTextbook("DRAFT", true, "N3")).isTrue();
        assertThat(DraftStudySourcePolicy.isOpenDraftTextbook("DRAFT", false, "N3")).isFalse();
        assertThat(DraftStudySourcePolicy.isOpenDraftTextbook("DRAFT", null, "N3")).isFalse();
        assertThat(DraftStudySourcePolicy.isOpenDraftTextbook("DRAFT", true, "N2")).isFalse();
        assertThat(DraftStudySourcePolicy.isOpenDraftTextbook("PUBLISHED", true, "N3")).isFalse();
    }

    @Test void studyableTextbooksAndLessons() {
        assertThat(DraftStudySourcePolicy.isStudyableTextbook("PUBLISHED", false, "N1")).isTrue();
        assertThat(DraftStudySourcePolicy.isStudyableTextbook("DRAFT", true, "N3")).isTrue();
        assertThat(DraftStudySourcePolicy.isStudyableTextbook("ARCHIVED", true, "N3")).isFalse();

        assertThat(DraftStudySourcePolicy.isStudyableLesson("PUBLISHED", "PUBLISHED", false, "N5")).isTrue();
        assertThat(DraftStudySourcePolicy.isStudyableLesson("DRAFT", "PUBLISHED", false, "N5")).isFalse();
        assertThat(DraftStudySourcePolicy.isStudyableLesson("DRAFT", "DRAFT", true, "N3")).isTrue();
        assertThat(DraftStudySourcePolicy.isStudyableLesson("ARCHIVED", "DRAFT", true, "N3")).isFalse();
        assertThat(DraftStudySourcePolicy.isStudyableLesson("DRAFT", "DRAFT", true, "N2")).isFalse();
    }

    @Test void kanjiMustBeAtOrBelowStageLevel() {
        assertThat(DraftStudySourcePolicy.isKanjiWithinStage("N5", "N3")).isTrue();
        assertThat(DraftStudySourcePolicy.isKanjiWithinStage("N3", "N3")).isTrue();
        assertThat(DraftStudySourcePolicy.isKanjiWithinStage("N2", "N3")).isFalse();
        assertThat(DraftStudySourcePolicy.isKanjiWithinStage(null, "N3")).isFalse();
        assertThat(DraftStudySourcePolicy.isKanjiWithinStage("N9", "N3")).isFalse();
    }
}
