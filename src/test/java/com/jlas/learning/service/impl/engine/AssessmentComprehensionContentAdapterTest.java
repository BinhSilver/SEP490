package com.jlas.learning.service.impl.engine;

import com.jlas.assessment.entity.AssessmentQuestion;
import com.jlas.assessment.repository.AssessmentQuestionRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.learning.dto.ComprehensionExercise;
import com.jlas.learning.dto.ComprehensionQuestionSpec;
import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.service.ComprehensionExerciseCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssessmentComprehensionContentAdapterTest {
    private final AssessmentQuestionRepository questions = mock(AssessmentQuestionRepository.class);
    private final ComprehensionExerciseCatalog catalog = mock(ComprehensionExerciseCatalog.class);
    private final AssessmentComprehensionContentAdapter reading =
            new AssessmentComprehensionContentAdapter(LearningActivityType.READING, questions, catalog);

    private static ComprehensionQuestionSpec q(long id) {
        return new ComprehensionQuestionSpec(id, "Câu " + id, List.of("A", "B"), 1, "giải thích");
    }

    private static ComprehensionExercise exercise(String fingerprint, long... ids) {
        return new ComprehensionExercise(fingerprint, "READING", "N5", "passage " + fingerprint, "O", "T",
                java.util.Arrays.stream(ids).mapToObj(AssessmentComprehensionContentAdapterTest::q).toList(), "rev");
    }

    private static ComprehensionContent c(ComprehensionExercise e, int index) {
        return new ComprehensionContent(e, e.questions().get(index));
    }

    @Test void onlyReadingOrListeningIsAllowed() {
        assertThatThrownBy(() -> new AssessmentComprehensionContentAdapter(LearningActivityType.KANJI, questions, catalog))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(reading.microCheckType()).isEqualTo("READING_MICRO_CHECK");
        assertThat(reading.requiresServerReviewEvidence()).isTrue();
    }

    @Test void partitionGroupsConsecutiveQuestionsOfOnePassage() {
        var a = exercise("A", 1, 2);
        var b = exercise("B", 3);
        var groups = reading.partition(List.of(c(a, 0), c(a, 1), c(b, 0)));
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0)).hasSize(2);
        assertThatThrownBy(() -> reading.partition(List.of(c(a, 0), c(b, 0), c(a, 1))))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BLOCKED_CONTENT));
    }

    @Test void questionsAreMultipleChoiceWithAnswerAndExplanation() {
        var a = exercise("A", 1);
        var spec = reading.buildQuestions(List.of(c(a, 0)), 0, 0).getFirst();
        assertThat(spec.questionId()).isEqualTo(1L);
        assertThat(spec.type()).isEqualTo("MULTIPLE_CHOICE");
        assertThat(spec.correctOption()).isEqualTo(1);
        assertThat(reading.sourceSnapshotJson(List.of(c(a, 0)), 0, "rev")).contains("\"passage\":\"passage A\"");
        var listening = new AssessmentComprehensionContentAdapter(LearningActivityType.LISTENING, questions, catalog);
        assertThat(listening.sourceSnapshotJson(List.of(c(a, 0)), 1, "rev")).contains("\"audioUrl\":\"passage A\"");
    }

    @Test void changedSourceRevisionIsRejected() {
        var a = exercise("A", 1, 2);
        var content = List.of(c(a, 0), c(a, 1));
        String revision = reading.currentRevision(content);
        reading.validateSourceRevision(revision, content);
        assertThatThrownBy(() -> reading.validateSourceRevision("stale", content))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BLOCKED_CONTENT));
    }

    @Test void loadByIdsNeedsActiveQuestionsOfOneLevel() {
        assertThat(reading.loadByIds(List.of())).isEmpty();
        when(questions.findAllById(any())).thenReturn(List.of(
                AssessmentQuestion.builder().id(1L).isActive(true).skill("READING").jlptLevel("N5").build(),
                AssessmentQuestion.builder().id(2L).isActive(true).skill("READING").jlptLevel("N4").build()));
        assertThat(reading.loadByIds(List.of(1L, 2L))).isEmpty();
        verify(catalog, never()).resolve(anyString(), anyString());
    }
}
