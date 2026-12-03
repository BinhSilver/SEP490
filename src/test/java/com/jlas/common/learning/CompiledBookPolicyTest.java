package com.jlas.common.learning;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CompiledBookPolicyTest {
    @Test void recognisesCompiledBooksAndChapters() {
        assertThat(CompiledBookPolicy.isCompiledBook("LP-OWNED-JLAS-N4-COMPILED")).isTrue();
        assertThat(CompiledBookPolicy.isCompiledBook("LP-OWNED-JLAS-N6-COMPILED")).isFalse();
        assertThat(CompiledBookPolicy.isCompiledBook(null)).isFalse();
        assertThat(CompiledBookPolicy.chapterOf("LP-OWNED-JLAS-N4-COMPILED-C07")).contains(7);
        assertThat(CompiledBookPolicy.chapterOf("LP-OWNED-JLAS-N4-COMPILED-C7")).isEmpty();
        assertThat(CompiledBookPolicy.chapterOf(null)).isEmpty();
    }

    @Test void buildsQuestionAndPoolPrefixes() {
        assertThat(CompiledBookPolicy.questionPrefix("N4", 6, "READING")).isEqualTo("LP-OWNED-JLAS-N4-C06-READ-");
        assertThat(CompiledBookPolicy.questionPrefix("N3", 12, "LISTENING")).isEqualTo("LP-OWNED-JLAS-N3-C12-LISTEN-");
        assertThat(CompiledBookPolicy.poolPrefix("N5", "READING")).isEqualTo("LP-OWNED-JLAS-N5-POOL-READ-");
        assertThat(CompiledBookPolicy.poolPrefix("N5", "LISTENING")).isEqualTo("LP-OWNED-JLAS-N5-POOL-LISTEN-");
    }

    @Test void questionGroupMatchesOnlyRequestedLevelAndSkill() {
        String chapterQuestion = "LP-OWNED-JLAS-N4-C06-READ-P3-Q2";
        assertThat(CompiledBookPolicy.questionGroup(chapterQuestion, "READING", "N4")).isEqualTo("LP-OWNED-JLAS-N4-C06-READ-P3");
        assertThat(CompiledBookPolicy.questionGroup(chapterQuestion, "LISTENING", "N4")).isNull();
        assertThat(CompiledBookPolicy.questionGroup(chapterQuestion, "READING", "N5")).isNull();
        assertThat(CompiledBookPolicy.questionGroup("LP-OWNED-JLAS-N4-POOL-LISTEN-P12-Q1", "LISTENING", "N4"))
                .isEqualTo("LP-OWNED-JLAS-N4-POOL-LISTEN-P12");
        assertThat(CompiledBookPolicy.questionGroup(null, "READING", "N4")).isNull();
    }

    @Test void chapterAndLevelOfCopiedQuestions() {
        assertThat(CompiledBookPolicy.chapterOfQuestion("LP-OWNED-JLAS-N4-C06-READ-P3-Q2")).contains(6);
        assertThat(CompiledBookPolicy.chapterOfQuestion("LP-OWNED-JLAS-N4-POOL-READ-P3-Q2")).isEmpty();
        assertThat(CompiledBookPolicy.levelOfQuestion("LP-OWNED-JLAS-N4-POOL-READ-P3-Q2")).isEqualTo("N4");
        assertThat(CompiledBookPolicy.levelOfQuestion("OTHER")).isNull();
        assertThat(CompiledBookPolicy.levelOfQuestion(null)).isNull();
    }

    @Test void onlyOpenDraftLevelCompiledBookSynthesizesDialogueAudio() {
        assertThat(CompiledBookPolicy.synthesizesMissingDialogueAudio("LP-OWNED-JLAS-N3-COMPILED", "N3")).isTrue();
        assertThat(CompiledBookPolicy.synthesizesMissingDialogueAudio("LP-OWNED-JLAS-N4-COMPILED", "N4")).isFalse();
        assertThat(CompiledBookPolicy.synthesizesMissingDialogueAudio("BOOK", "N3")).isFalse();
        assertThat(CompiledBookPolicy.synthesizesMissingDialogueAudio("LP-OWNED-JLAS-N3-COMPILED", null)).isFalse();
    }
}
