package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.learning.dto.LearningResourceCandidate;
import com.jlas.learning.dto.SelectedLearningResource;
import com.jlas.learning.enums.LearningPhase;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LearningScheduleServiceImplTest {
    private final LearningScheduleServiceImpl service = new LearningScheduleServiceImpl();

    private SelectedLearningResource selected(long id, LearningPhase phase, String reason, int minutes) {
        var candidate = new LearningResourceCandidate(id, "Lesson " + id, null, null, Set.of(), "N5",
                minutes, null, null, null, null);
        return new SelectedLearningResource(candidate, phase, reason, reason, Set.of());
    }

    @Test void keepsOrderAndStartsGoalPhaseOnFreshDay() {
        var scheduled = service.schedule(List.of(selected(1, LearningPhase.WARM_UP, "WEAK_VOCAB", 5),
                selected(2, LearningPhase.WARM_UP, "WEAK_VOCAB", 5),
                selected(3, LearningPhase.GOAL_LEARNING, "CURRICULUM", 2)), 10);
        assertThat(scheduled).extracting(s -> s.dayNumber()).containsExactly(1, 1, 2);
        assertThat(scheduled).extracting(s -> s.orderIndex()).containsExactly(1, 2, 3);
        assertThat(scheduled).extracting(s -> s.resource().lessonId()).containsExactly(1L, 2L, 3L);
    }

    @Test void wrapsAtMinutesAndKeepsOversizedLessonWhole() {
        var scheduled = service.schedule(List.of(selected(1, LearningPhase.WARM_UP, "WEAK_VOCAB", 11),
                selected(2, LearningPhase.WARM_UP, "WEAK_VOCAB", 1),
                selected(3, LearningPhase.WARM_UP, "WEAK_VOCAB", 9)), 10);
        assertThat(scheduled).extracting(s -> s.dayNumber()).containsExactly(1, 2, 2);
        assertThat(scheduled).extracting(s -> s.estimatedMinutes()).containsExactly(11, 1, 9);
    }

    @Test void respectsGrammarAndCombinedComprehensionQuotas() {
        var grammar = service.schedule(List.of(
                selected(1, LearningPhase.WARM_UP, "WEAK_GRAMMAR_POINT", 1),
                selected(2, LearningPhase.WARM_UP, "WEAK_GRAMMAR_POINT", 1),
                selected(3, LearningPhase.WARM_UP, "WEAK_GRAMMAR_POINT", 1),
                selected(4, LearningPhase.WARM_UP, "WEAK_GRAMMAR_POINT", 1)), 30);
        assertThat(grammar).extracting(s -> s.dayNumber()).containsExactly(1, 1, 1, 2);
        var comprehension = service.schedule(List.of(
                selected(1, LearningPhase.WARM_UP, "WEAK_READING_ITEM", 1),
                selected(2, LearningPhase.WARM_UP, "WEAK_LISTENING_ITEM", 1),
                selected(3, LearningPhase.WARM_UP, "WEAK_READING_ITEM", 1)), 30);
        assertThat(comprehension).extracting(s -> s.dayNumber()).containsExactly(1, 1, 2);
    }

    @Test void rejectsNonPositiveBudgetAndAcceptsEmptyInput() {
        assertThat(service.schedule(null, 10)).isEmpty();
        assertThatThrownBy(() -> service.schedule(List.of(), 0)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
