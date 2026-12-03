package com.jlas.learning.service.impl;

import com.jlas.learning.dto.LearningProfileSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LearningStartPolicyTest {
    private LearningProfileSnapshot profile(String assessed, String target, String survey, String band) {
        return new LearningProfileSnapshot(1L, 2L, 3L, "v1", true, true, assessed, target,
                "JLPT", 30, List.of(), List.of(), survey, band);
    }

    @Test void startsAtNextLevelForBasicAndAtSurveyForBeginner() {
        assertThat(LearningStartPolicy.firstGoalLevel(profile("N5", "N3", "N5", "N5 Căn bản"))).isEqualTo("N4");
        assertThat(LearningStartPolicy.goalLevels(profile("N5", "N3", "N5", "N5 Căn bản"))).containsExactly("N4", "N3");
        assertThat(LearningStartPolicy.firstGoalLevel(profile("N5", "N3", "N4", "N5 Nhập môn"))).isEqualTo("N4");
        assertThat(LearningStartPolicy.firstGoalLevel(profile("N5", "N3", "N5", "N5 Thành thạo"))).isEqualTo("N3");
        assertThat(LearningStartPolicy.firstGoalLevel(profile("BELOW_N5", "N4", "N5", null))).isEqualTo("N5");
    }

    @Test void explicitEntryAndReviewStartsOverrideOrdinaryRoute() {
        var base = profile("N5", "N3", "N5", "N5 Căn bản");
        assertThat(LearningStartPolicy.goalLevels(base.withEntryRoute("N5", "N5 Căn bản", "N5"))).containsExactly("N5", "N4", "N3");
        assertThat(LearningStartPolicy.goalLevels(base.withReviewStartLevel("N4"))).containsExactly("N4", "N3");
        assertThat(LearningStartPolicy.needsMistakeWarmUp(base)).isTrue();
        assertThat(LearningStartPolicy.needsMistakeWarmUp(base.withPartial(true))).isFalse();
        assertThat(LearningStartPolicy.needsMistakeWarmUp(base.withReviewStartLevel("N4"))).isFalse();
        assertThat(LearningStartPolicy.needsMistakeWarmUp(base.withEntryAnswers(null, LearningEntryPolicy.SKIP_REVIEW))).isFalse();
    }

    @Test void discrepancyChoiceControlsChainAndWarmup() {
        var base = profile("N5", "N3", "N3", "N5 Căn bản");
        assertThat(LearningStartPolicy.goalLevels(base.withDiscrepancyChoice("ACCEPT_RECOMMENDATION"))).containsExactly("N4", "N3");
        assertThat(LearningStartPolicy.goalLevels(base.withDiscrepancyChoice("DECLINE_RECOMMENDATION"))).containsExactly("N3");
        assertThat(LearningStartPolicy.needsMistakeWarmUp(base.withDiscrepancyChoice("ACCEPT_RECOMMENDATION"))).isTrue();
        assertThat(LearningStartPolicy.needsMistakeWarmUp(base.withDiscrepancyChoice("DECLINE_RECOMMENDATION"))).isFalse();
    }
}
