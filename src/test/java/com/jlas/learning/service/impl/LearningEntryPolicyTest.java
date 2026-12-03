package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.learning.dto.LearningProfileSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LearningEntryPolicyTest {
    private LearningProfileSnapshot profile(String assessed, String target, String survey, String band) {
        return new LearningProfileSnapshot(1L, 2L, 3L, "v1", true, true, assessed, target,
                "JLPT", 30, List.of(), List.of(), survey, band);
    }

    @Test void unfinishedSurveyAsksForKanaAndFoundationChoice() {
        var partial = profile("N5", "N4", "N5", null).withPartial(true);
        var questions = LearningEntryPolicy.questions(partial);
        assertThat(questions.askKana()).isTrue();
        assertThat(questions.choiceKind()).isEqualTo(LearningEntryPolicy.INCOMPLETE_FOUNDATION);
        assertThatThrownBy(() -> LearningEntryPolicy.apply(partial)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> LearningEntryPolicy.apply(partial.withEntryAnswers(true, null))).isInstanceOf(ApiException.class);
        assertThat(LearningEntryPolicy.apply(partial.withEntryAnswers(true, LearningEntryPolicy.SOLID)).entryStartLevel()).isEqualTo("N4");
        assertThat(LearningEntryPolicy.apply(partial.withEntryAnswers(true, LearningEntryPolicy.NOT_SOLID)).entryStartLevel()).isEqualTo("N5");
        assertThat(LearningEntryPolicy.apply(partial.withEntryAnswers(false, null)).assessedLevel()).isEqualTo("BELOW_N5");
    }

    @Test void weakLevelRequiresExplicitChoiceAndCanSkipToSurvey() {
        var weak = profile("N5", "N3", "N4", "N5 Nhập môn");
        var questions = LearningEntryPolicy.questions(weak);
        assertThat(questions.choiceKind()).isEqualTo(LearningEntryPolicy.WEAK_LEVEL);
        assertThat(questions.level()).isEqualTo("N5");
        assertThat(questions.notice().skipLevel()).isEqualTo("N4");
        assertThatThrownBy(() -> LearningEntryPolicy.apply(weak)).isInstanceOf(ApiException.class);
        assertThat(LearningEntryPolicy.apply(weak.withEntryAnswers(null, LearningEntryPolicy.STUDY_WEAK_LEVEL)).entryStartLevel()).isEqualTo("N5");
        assertThat(LearningEntryPolicy.apply(weak.withEntryAnswers(null, LearningEntryPolicy.SKIP_WEAK_LEVEL)).entryStartLevel()).isEqualTo("N4");
    }

    @Test void reviewAndBelowN5RoutesValidateAnswers() {
        var review = profile("N5", "N4", "N5", "N5 Căn bản");
        assertThat(LearningEntryPolicy.questions(review).choiceKind()).isEqualTo(LearningEntryPolicy.MISTAKE_REVIEW);
        assertThatThrownBy(() -> LearningEntryPolicy.apply(review.withEntryAnswers(true, LearningEntryPolicy.SKIP_REVIEW)))
                .isInstanceOf(ApiException.class);
        assertThat(LearningEntryPolicy.apply(review.withEntryAnswers(null, LearningEntryPolicy.SKIP_REVIEW)).entryChoice())
                .isEqualTo(LearningEntryPolicy.SKIP_REVIEW);
        var below = profile("BELOW_N5", "N5", "N5", null);
        assertThat(LearningEntryPolicy.questions(below).askKana()).isTrue();
        assertThat(LearningEntryPolicy.apply(below.withEntryAnswers(true, null)).entryStartLevel()).isEqualTo("N5");
        assertThat(LearningEntryPolicy.apply(below.withEntryAnswers(false, null)).assessedLevel()).isEqualTo("BELOW_N5");
    }

    @Test void suffixEncodesAnswersAndRejectsUnknownChoice() {
        var base = profile("N5", "N4", "N5", null);
        assertThat(LearningEntryPolicy.policySuffix(base)).isEmpty();
        assertThat(LearningEntryPolicy.policySuffix(base.withEntryAnswers(false, LearningEntryPolicy.SOLID))).isEqualTo(":K0:ES");
        assertThatThrownBy(() -> LearningEntryPolicy.policySuffix(base.withEntryAnswers(null, "UNKNOWN"))).isInstanceOf(ApiException.class);
    }
}
