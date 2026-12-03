package com.jlas.common.learning;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class JlptPathPolicyTest {
    private final JlptPathPolicy policy = new JlptPathPolicy();

    @Test void evaluatesAdjacentTargetsAndFromZeroBoundary() {
        assertThat(policy.evaluate(" n5 ", "n4").allowed()).isTrue();
        assertThat(policy.evaluate("FROM_ZERO", "N4").stageLevels()).containsExactly("FOUNDATION", "N5", "N4");
        assertThat(policy.evaluate("BELOW_N5", "N3").reasonCode()).isEqualTo("TARGET_TOO_FAR");
        assertThat(policy.evaluate("N3", "N5").reasonCode()).isEqualTo("TARGET_BELOW_ASSESSED_LEVEL");
        assertThat(policy.evaluate("UNKNOWN", "N3").reasonCode()).isEqualTo("PENDING_SMART_TEST");
        assertThat(policy.options("N5")).hasSize(5);
    }

    @Test void releaseGateAndConfirmedRoutes() {
        var limited = JlptPathPolicy.releasing("N5", "N4", "N3");
        assertThat(limited.evaluate("UNKNOWN", "N2").reasonCode()).isEqualTo("PENDING_RELEASE");
        assertThat(limited.evaluate("N3", "N2").reasonCode()).isEqualTo("PATH_NOT_SUPPORTED");
        assertThat(policy.confirmedStages("N3", "N5", "N3", JlptPathPolicy.Choice.ACCEPT_RECOMMENDATION))
                .containsExactly("N5", "N4", "N3");
        assertThat(policy.confirmedStages("N3", "N5", "N3", JlptPathPolicy.Choice.DECLINE_RECOMMENDATION))
                .containsExactly("N3");
        assertThat(policy.confirmedHigherAssessmentReviewStages("N5", "N3", "N4", "N5"))
                .containsExactly("N5", "N4");
        assertThat(policy.nextTargetAfter("N5")).contains("N4");
        assertThat(policy.nextTargetAfter("N1")).isEmpty();
    }

    @Test void rejectsInvalidOrUnsupportedSelections() {
        assertThatThrownBy(() -> JlptPathPolicy.releasing("N5", "N3")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JlptPathPolicy.releasing()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.evaluate("garbage", "N5")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.evaluate("N5", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.confirmedStages("N5", "N4", "N4", JlptPathPolicy.Choice.ACCEPT_RECOMMENDATION))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.confirmedHigherAssessmentReviewStages("N5", "N4", "N4", "N5"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

