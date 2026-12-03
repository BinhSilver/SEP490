package com.jlas.learning.service.impl;

import com.jlas.learning.dto.InteractiveLearningActivityResponse;
import com.jlas.learning.enums.LearningActivityState;
import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.enums.LearningMemberType;
import com.jlas.learning.enums.LearningPackageStatus;
import com.jlas.learning.enums.LearningSessionState;
import com.jlas.learning.enums.LearningSessionType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InteractiveSessionProjectorTest {
    private final InteractiveSessionProjector projector = new InteractiveSessionProjector();

    private static InteractiveLearningActivityResponse a(long id, LearningActivityType type, LearningActivityState state,
            Integer minutes) {
        return new InteractiveLearningActivityResponse(id, type, state, (int) id, null, null, minutes);
    }

    @Test void groupsActivitiesInFixedOrderWithStatesAndActions() {
        var sessions = projector.project(LearningPackageStatus.AVAILABLE, null, List.of(
                a(1, LearningActivityType.DIALOGUE, LearningActivityState.COMPLETED, 5),
                a(2, LearningActivityType.VOCABULARY, LearningActivityState.PASSED, 10),
                a(3, LearningActivityType.KANJI, LearningActivityState.STUDYING, 5),
                a(4, LearningActivityType.GRAMMAR, LearningActivityState.LOCKED, 5),
                a(5, LearningActivityType.READING, LearningActivityState.LOCKED, 5)),
                Map.of(LearningMemberType.VOCABULARY_ENTRY, 8, LearningMemberType.KANJI, 3, LearningMemberType.GRAMMAR_POINT, 2,
                        LearningMemberType.DIALOGUE_LINE, -1), List.of(), 30);
        assertThat(sessions).extracting(s -> s.sessionType()).containsExactly(LearningSessionType.VOCABULARY,
                LearningSessionType.KANJI_GRAMMAR, LearningSessionType.READING, LearningSessionType.DIALOGUE);
        assertThat(sessions.get(0).state()).isEqualTo(LearningSessionState.COMPLETED);
        assertThat(sessions.get(0).allowedActions()).containsExactly("REVIEW", "PRACTICE");
        assertThat(sessions.get(1).state()).isEqualTo(LearningSessionState.IN_PROGRESS);
        assertThat(sessions.get(1).contentCounts()).containsEntry("kanji", 3).containsEntry("grammar", 2);
        assertThat(sessions.get(2).state()).isEqualTo(LearningSessionState.AVAILABLE);
        assertThat(sessions.get(2).allowedActions()).containsExactly("START");
        assertThat(sessions.get(3).contentCounts()).containsEntry("dialogue", 0);
        // estimates add up to the package, so each group shows its own minutes
        assertThat(sessions.get(1).estimatedMinutes()).isEqualTo(10);
    }

    @Test void lockedPackageLocksUnfinishedGroupsWithReason() {
        var sessions = projector.project(LearningPackageStatus.LOCKED, "Hoàn thành gói trước", List.of(
                a(1, LearningActivityType.VOCABULARY, LearningActivityState.LOCKED, null),
                a(2, LearningActivityType.LISTENING, LearningActivityState.PASSED, null)), null, null, 20);
        assertThat(sessions.get(0).state()).isEqualTo(LearningSessionState.LOCKED);
        assertThat(sessions.get(0).blockedReason()).isEqualTo("Hoàn thành gói trước");
        assertThat(sessions.get(0).allowedActions()).isEmpty();
        assertThat(sessions.get(1).state()).isEqualTo(LearningSessionState.COMPLETED);
        // estimates missing: package minutes are split evenly between groups
        assertThat(sessions.get(0).estimatedMinutes()).isEqualTo(10);
    }

    @Test void completedPackageWithUnfinishedActivityIsReportedOutOfSync() {
        var sessions = projector.project(LearningPackageStatus.COMPLETED, null,
                List.of(a(1, LearningActivityType.DIALOGUE, LearningActivityState.PASSED, 5)), Map.of(), List.of(), 5);
        assertThat(sessions.getFirst().state()).isEqualTo(LearningSessionState.LOCKED);
        assertThat(sessions.getFirst().blockedReason()).contains("chưa đồng bộ");
        assertThat(projector.project(LearningPackageStatus.AVAILABLE, null, null, null, null, 0)).isEmpty();
    }
}
