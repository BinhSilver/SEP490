package com.jlas.learning.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.assessment.entity.AssessmentAttempt;
import com.jlas.assessment.entity.AssessmentAnswer;
import com.jlas.assessment.entity.AssessmentQuestion;
import com.jlas.assessment.entity.AssessmentQuiz;
import com.jlas.assessment.entity.AssessmentQuizAttempt;
import com.jlas.assessment.entity.AssessmentQuizQuestion;
import com.jlas.common.event.LearningEvent;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.auth.entity.User;
import com.jlas.dictionary.entity.Lesson;
import com.jlas.learning.dto.QuizAnswerSubmission;
import com.jlas.learning.dto.QuizIntegrityRequest;
import com.jlas.learning.dto.QuizSubmitRequest;
import com.jlas.learning.repository.LessonQuizAnswerRepository;
import com.jlas.learning.repository.LessonQuizAttemptDetailRepository;
import com.jlas.learning.repository.LessonQuizAttemptRepository;
import com.jlas.learning.repository.LessonQuizQuestionRepository;
import com.jlas.learning.repository.LessonQuizRepository;
import com.jlas.learning.repository.QuizIntegrityRepository;
import com.jlas.learning.service.LearningProgressService;
import com.jlas.learning.service.LessonAccessPolicy;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LessonQuizServiceImplTest {
    @Mock LessonQuizRepository quizzes;
    @Mock LessonQuizQuestionRepository questions;
    @Mock LessonQuizAttemptRepository attempts;
    @Mock LessonQuizAttemptDetailRepository details;
    @Mock LessonQuizAnswerRepository answers;
    @Mock LearningProgressService progress;
    @Mock LessonAccessPolicy access;
    @Mock EntityManager em;
    @Mock ApplicationEventPublisher events;
    @Mock QuizIntegrityRepository integrity;
    private LessonQuizServiceImpl service;

    @BeforeEach void setUp() {
        service = new LessonQuizServiceImpl(quizzes, questions, attempts, details, answers, progress,
                List.of(access), new ObjectMapper(), em, events, integrity);
    }

    private AssessmentQuiz quiz(String type) {
        return AssessmentQuiz.builder().id(7L).title("Quiz").quizType(type)
                .lesson(Lesson.builder().id(8L).build()).build();
    }

    private List<AssessmentQuizQuestion> links(AssessmentQuiz quiz) {
        var result = new ArrayList<AssessmentQuizQuestion>();
        for (long id = 1; id <= 5; id++) {
            var question = AssessmentQuestion.builder().id(id).questionType("MULTIPLE_CHOICE")
                    .questionText("Question " + id).option1("right").option2("wrong")
                    .correctOption(1).build();
            result.add(AssessmentQuizQuestion.builder().quiz(quiz).question(question).rawScore(BigDecimal.ONE).build());
        }
        return result;
    }

    private AssessmentAttempt openAttempt() {
        return AssessmentAttempt.builder().id(9L).status("IN_PROGRESS").build();
    }

    @Test void submitAtPassBoundaryCompletesLessonAndPublishesEvent() {
        var quiz = quiz("LESSON");
        var attempt = openAttempt();
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(attempt));
        when(details.findWithQuizByAttemptId(9L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().attempt(attempt).quiz(quiz).build()));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(links(quiz));
        when(answers.findWithQuestionByAttemptId(9L)).thenReturn(List.of());
        var submitted = service.submit(3L, 9L, new QuizSubmitRequest(List.of(
                new QuizAnswerSubmission(1L, 1, null), new QuizAnswerSubmission(2L, 1, null),
                new QuizAnswerSubmission(3L, 1, null), new QuizAnswerSubmission(4L, 2, null),
                new QuizAnswerSubmission(5L, 2, null))));
        assertThat(submitted.scorePercent()).isEqualByComparingTo("60.00");
        assertThat(submitted.passed()).isTrue();
        assertThat(attempt.getStatus()).isEqualTo("SUBMITTED");
        verify(progress).complete(3L, 8L);
        var saved = ArgumentCaptor.forClass(List.class);
        verify(answers).saveAll(saved.capture());
        assertThat(saved.getValue()).hasSize(5);
        verify(events).publishEvent(any(LearningEvent.class));
    }

    @Test void belowPassBoundaryDoesNotCompleteLesson() {
        var quiz = quiz("LESSON");
        var attempt = openAttempt();
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(attempt));
        when(details.findWithQuizByAttemptId(9L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().attempt(attempt).quiz(quiz).build()));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(links(quiz));
        when(answers.findWithQuestionByAttemptId(9L)).thenReturn(List.of());
        var submitted = service.submit(3L, 9L, new QuizSubmitRequest(List.of(
                new QuizAnswerSubmission(1L, 1, null), new QuizAnswerSubmission(2L, 1, null),
                new QuizAnswerSubmission(3L, 2, null), new QuizAnswerSubmission(4L, 2, null),
                new QuizAnswerSubmission(5L, 2, null))));
        assertThat(submitted.scorePercent()).isEqualByComparingTo("40.00");
        assertThat(submitted.passed()).isFalse();
        verify(progress, never()).complete(anyLong(), anyLong());
    }

    @Test void rejectsForeignAndAlreadySubmittedAttempts() {
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.submit(3L, 9L, new QuizSubmitRequest(List.of())))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(
                AssessmentAttempt.builder().id(9L).status("SUBMITTED").build()));
        assertThatThrownBy(() -> service.submit(3L, 9L, new QuizSubmitRequest(List.of())))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        verifyNoInteractions(answers, events);
    }

    @Test void untimedQuizNeedsEveryAnswerAndTimedQuizCountsBlanksWrong() {
        var quiz = quiz("LESSON");
        var attempt = openAttempt();
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(attempt));
        when(details.findWithQuizByAttemptId(9L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().attempt(attempt).quiz(quiz).build()));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(links(quiz));
        when(answers.findWithQuestionByAttemptId(9L)).thenReturn(List.of());
        assertThatThrownBy(() -> service.submit(3L, 9L, new QuizSubmitRequest(List.of())))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        quiz.setQuizType("UNIT_FINAL");
        var result = service.submit(3L, 9L, new QuizSubmitRequest(List.of()));
        assertThat(result.correctCount()).isZero();
        assertThat(result.totalCount()).isEqualTo(5);
        verify(progress, never()).complete(anyLong(), anyLong());
    }

    @Test void startChecksAccessThenLimitsLargeQuestionBankToTwenty() {
        var quiz = quiz("LESSON");
        var bank = new ArrayList<AssessmentQuizQuestion>();
        for (long id = 1; id <= 21; id++) {
            bank.add(AssessmentQuizQuestion.builder().quiz(quiz).question(AssessmentQuestion.builder()
                    .id(id).questionType("MULTIPLE_CHOICE").questionText("Q" + id)
                    .option1("yes").option2("no").correctOption(1).build()).build());
        }
        when(quizzes.findPublishedLessonQuiz(8L)).thenReturn(Optional.of(quiz));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(bank);
        when(details.findInProgressByUserIdAndQuizId(3L, 7L)).thenReturn(Optional.empty());
        when(em.getReference(User.class, 3L)).thenReturn(User.builder().id(3L).build());
        when(attempts.save(any())).thenAnswer(invocation -> {
            AssessmentAttempt attempt = invocation.getArgument(0);
            attempt.setId(9L);
            return attempt;
        });
        var started = service.start(3L, 8L);
        assertThat(started.questions()).hasSize(20);
        assertThat(started.questions()).extracting(q -> q.questionId()).doesNotHaveDuplicates();
        assertThat(started.lessonId()).isEqualTo(8L);
        verify(access).checkLesson(3L, 8L);
        verify(progress).start(3L, 8L);
        verify(details).save(argThat(d -> d.getQuiz() == quiz && d.getAttempt().getId().equals(9L)));
    }

    @Test void unitFinalChecksItsGateAndShowsTimedLimits() {
        var quiz = quiz("UNIT_FINAL");
        when(quizzes.findPublishedUnitFinals(6L)).thenReturn(List.of(quiz));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(links(quiz));
        var attempt = AssessmentAttempt.builder().id(9L).status("IN_PROGRESS")
                .startedAt(LocalDateTime.now()).build();
        when(details.findInProgressByUserIdAndQuizId(3L, 7L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().attemptId(9L).attempt(attempt).quiz(quiz).build()));
        when(answers.findWithQuestionByAttemptId(9L)).thenReturn(List.of());
        when(attempts.findById(9L)).thenReturn(Optional.of(attempt));
        var started = service.startUnitFinal(3L, 6L);
        assertThat(started.lessonId()).isNull();
        assertThat(started.timeLimitSeconds()).isEqualTo(600);
        assertThat(started.leaveLimit()).isEqualTo(3);
        verify(access).checkUnitFinal(3L, 6L);
        verify(integrity).record(9L, "RESUME", null);
        verifyNoInteractions(progress);
    }

    @Test void startRejectsMissingOrUnsupportedQuizQuestions() {
        when(quizzes.findPublishedLessonQuiz(8L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.start(3L, 8L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        var quiz = quiz("LESSON");
        when(quizzes.findPublishedLessonQuiz(8L)).thenReturn(Optional.of(quiz));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(List.of(AssessmentQuizQuestion.builder()
                .question(AssessmentQuestion.builder().questionType("MATCHING").build()).build()));
        assertThatThrownBy(() -> service.start(3L, 8L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        verifyNoInteractions(progress);
    }

    @Test void answerRejectsInvalidQuestionAndClosedOrForeignAttempts() {
        assertThatThrownBy(() -> service.answer(3L, 9L, null)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.answer(3L, 9L, new QuizAnswerSubmission(1L, 1, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(
                AssessmentAttempt.builder().status("SUBMITTED").build()));
        assertThatThrownBy(() -> service.answer(3L, 9L, new QuizAnswerSubmission(1L, 1, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test void untimedAnswerIsRecordedOnceAndReturnsFeedback() {
        var quiz = quiz("LESSON");
        var question = links(quiz).getFirst().getQuestion();
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(openAttempt()));
        when(details.findWithQuizByAttemptId(9L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().quiz(quiz).build()));
        when(answers.findWithQuestionByAttemptIdAndQuestionId(9L, 1L)).thenReturn(Optional.empty(),
                Optional.of(AssessmentAnswer.builder().question(question).selectedOption(1).isCorrect(true).build()));
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(List.of(AssessmentQuizQuestion.builder()
                .question(question).build()));
        when(answers.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var first = service.answer(3L, 9L, new QuizAnswerSubmission(1L, 1, null));
        assertThat(first.correct()).isTrue();
        assertThat(first.correctAnswerText()).isEqualTo("right");
        var repeated = service.answer(3L, 9L, new QuizAnswerSubmission(1L, 2, null));
        assertThat(repeated.selectedOption()).isEqualTo(1);
        verify(answers, times(1)).save(any());
    }

    @Test void resultRequiresSubmittedOwnedAttemptAndAbandonIsIdempotent() {
        when(attempts.findOwnedAttempt(9L, 3L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.result(3L, 9L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        when(attempts.findOwnedAttempt(9L, 3L)).thenReturn(Optional.of(openAttempt()));
        assertThatThrownBy(() -> service.result(3L, 9L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        var attempt = openAttempt();
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(attempt));
        service.abandon(3L, 9L);
        service.abandon(3L, 9L);
        assertThat(attempt.getStatus()).isEqualTo("ABANDONED");
        verify(attempts, times(1)).save(attempt);
    }

    @Test void timedAnswerHidesScoreAndLeaveLimitBlocksFurtherAnswers() {
        var quiz = quiz("UNIT_FINAL");
        var question = links(quiz).getFirst().getQuestion();
        var attempt = AssessmentAttempt.builder().id(9L).status("IN_PROGRESS")
                .startedAt(LocalDateTime.now()).build();
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(attempt));
        when(details.findWithQuizByAttemptId(9L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().quiz(quiz).build()));
        when(integrity.leavingCount(9L)).thenReturn(2, 3);
        when(answers.findWithQuestionByAttemptIdAndQuestionId(9L, 1L)).thenReturn(Optional.empty());
        when(questions.findWithQuestionByQuizId(7L)).thenReturn(List.of(AssessmentQuizQuestion.builder()
                .question(question).build()));
        when(answers.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var feedback = service.answer(3L, 9L, new QuizAnswerSubmission(1L, 1, null));
        assertThat(feedback.correct()).isNull();
        assertThat(feedback.correctAnswerText()).isNull();
        assertThatThrownBy(() -> service.answer(3L, 9L, new QuizAnswerSubmission(1L, 1, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test void integrityRejectsClientResumeAndReportsLockAtLeaveLimit() {
        assertThatThrownBy(() -> service.recordIntegrity(3L, 9L, new QuizIntegrityRequest("RESUME", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        when(attempts.findOwnedAttemptForUpdate(9L, 3L)).thenReturn(Optional.of(openAttempt()));
        when(details.findWithQuizByAttemptId(9L)).thenReturn(Optional.of(
                AssessmentQuizAttempt.builder().quiz(quiz("UNIT_FINAL")).build()));
        when(integrity.leavingCount(9L)).thenReturn(3);
        var response = service.recordIntegrity(3L, 9L, new QuizIntegrityRequest("tab_hidden", " switched "));
        assertThat(response.locked()).isTrue();
        assertThat(response.leaveCount()).isEqualTo(3);
        verify(integrity).record(9L, "TAB_HIDDEN", "switched");
    }
}
