package com.jlas.assessment.service.impl;

import com.jlas.assessment.dto.SmartTestStartRequest;
import com.jlas.assessment.dto.SmartTestAnswerRequest;
import com.jlas.assessment.entity.AssessmentAnswer;
import com.jlas.assessment.entity.AssessmentAttempt;
import com.jlas.assessment.entity.AssessmentQuestion;
import com.jlas.assessment.entity.SmartTestSession;
import com.jlas.assessment.entity.SmartTestSessionQuestion;
import com.jlas.assessment.repository.*;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.List;
import java.util.Optional;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;
import org.mockito.ArgumentCaptor;
import com.jlas.dictionary.entity.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
class AssessmentServiceImplTest {
    @Mock UserRepository users;
    @Mock AssessmentAttemptRepository attempts;
    @Mock AssessmentQuestionRepository questions;
    @Mock AssessmentAnswerRepository answers;
    @Mock SmartTestSessionRepository sessions;
    @Mock SmartTestSessionQuestionRepository sessionQuestions;
    @Mock SmartTestSkillResultRepository skills;
    @Mock UserLearningSurveyRepository surveys;
    @InjectMocks AssessmentServiceImpl service;

    private static SmartTestStartRequest start(String goal, String self) {
        return new SmartTestStartRequest(goal, "N5", self, 6, 20);
    }

    @Test void surveyOnlyGoalsAndFirstTimeLearnersCannotStartSmartTest() {
        for (String goal : List.of("BA", "TRAVEL", "DAILY_LIFE")) {
            assertThatThrownBy(() -> service.startSmartTest(1L, start(goal, "N5")))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        assertThatThrownBy(() -> service.startSmartTest(1L, start("JLPT", "FROM_ZERO")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(users, attempts, questions, sessions);
    }

    @Test void unknownOwnerAndWrongAttemptTypeAreNotFound() {
        assertThatThrownBy(() -> service.getSmartTest(7L, 11L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        when(attempts.findByIdAndUserId(11L, 7L)).thenReturn(Optional.of(
                AssessmentAttempt.builder().attemptType("JLPT").build()));
        assertThatThrownBy(() -> service.getSmartTest(7L, 11L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(sessions);
    }

    @Test void submittedAttemptCannotBeFinishedAgain() {
        var attempt = AssessmentAttempt.builder().id(11L).attemptType("SMART_TEST").status("SUBMITTED").build();
        when(attempts.findByIdAndUserIdForUpdate(11L, 7L)).thenReturn(Optional.of(attempt));
        when(sessions.findById(11L)).thenReturn(Optional.of(SmartTestSession.builder().attemptId(11L).build()));
        assertThatThrownBy(() -> service.finishSmartTest(7L, 11L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(answers, sessionQuestions, skills);
    }

    @Test void finishingPartialAttemptSavesLowConfidenceEvidenceAndResult() {
        var attempt = AssessmentAttempt.builder().id(31L).attemptType("SMART_TEST")
                .status("IN_PROGRESS").build();
        var session = SmartTestSession.builder().attemptId(31L).attempt(attempt).goal("JLPT")
                .targetLevel("N5").selfReportedLevel("N5").build();
        when(attempts.findByIdAndUserIdForUpdate(31L, 7L)).thenReturn(Optional.of(attempt));
        when(sessions.findById(31L)).thenReturn(Optional.of(session));
        var issued = new ArrayList<SmartTestSessionQuestion>();
        for (long id = 1; id <= 5; id++) {
            var question = AssessmentQuestion.builder().id(id).skill("KANJI").jlptLevel("N5")
                    .knowledgeTag(Tag.builder().code("JLPT").build()).questionText("Question " + id)
                    .correctOption(1).build();
            issued.add(SmartTestSessionQuestion.builder().session(session).question(question)
                    .batchNumber(1).orderIndex((int) id).build());
        }
        var answer = AssessmentAnswer.builder().id(1L).attempt(attempt).question(issued.getFirst().getQuestion())
                .selectedOption(1).isCorrect(true).answeredAt(LocalDateTime.of(2026, 1, 1, 12, 0)).build();
        when(sessionQuestions.findAllForAttempt(31L)).thenReturn(issued);
        when(answers.findByAttemptId(31L)).thenReturn(List.of(answer));
        var stored = new AtomicReference<com.jlas.assessment.entity.SmartTestSkillResult>();
        when(skills.findBySessionAttemptIdOrderByIdSkillAsc(31L)).thenAnswer(invocation ->
                stored.get() == null ? List.of() : List.of(stored.get()));
        when(skills.save(any())).thenAnswer(invocation -> {
            var result = (com.jlas.assessment.entity.SmartTestSkillResult) invocation.getArgument(0);
            stored.set(result);
            return result;
        });

        var response = service.finishSmartTest(7L, 31L);

        assertThat(response.status()).isEqualTo("SUBMITTED");
        assertThat(response.result().partial()).isTrue();
        assertThat(response.result().confidence()).isEqualTo("LOW");
        assertThat(response.result().correctAnswers()).isEqualTo(1);
        assertThat(response.result().totalQuestions()).isEqualTo(1);
        assertThat(response.result().review()).hasSize(1);
        assertThat(stored.get().getConfidence()).isEqualTo("LOW");
        assertThat(stored.get().getMasteryScore()).isEqualByComparingTo("100.00");
        var savedAttempt = ArgumentCaptor.forClass(AssessmentAttempt.class);
        verify(attempts).save(savedAttempt.capture());
        assertThat(savedAttempt.getValue().getStatus()).isEqualTo("SUBMITTED");
        assertThat(savedAttempt.getValue().getScorePercent()).isEqualByComparingTo("100.00");
        verify(sessions).save(session);
    }

    @Test void submittedAttemptCannotAcceptAnotherAnswer() {
        var attempt = AssessmentAttempt.builder().id(11L).attemptType("SMART_TEST").status("SUBMITTED").build();
        when(attempts.findByIdAndUserIdForUpdate(11L, 7L)).thenReturn(Optional.of(attempt));
        when(sessions.findById(11L)).thenReturn(Optional.of(SmartTestSession.builder().attemptId(11L).build()));
        assertThatThrownBy(() -> service.answerSmartTest(7L, 11L, new SmartTestAnswerRequest(1L, 1)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(answers, sessionQuestions, skills);
    }

    @Test void resultConfidenceReflectsCompletedBatchesAndPartialEvidence() {
        assertThat(AssessmentServiceImpl.resultConfidence(0, false)).isEqualTo("LOW");
        assertThat(AssessmentServiceImpl.resultConfidence(2, false)).isEqualTo("MEDIUM");
        assertThat(AssessmentServiceImpl.resultConfidence(3, false)).isEqualTo("HIGH");
        assertThat(AssessmentServiceImpl.resultConfidence(3, true)).isEqualTo("LOW");
    }

    @Test void persistedReadinessFitsAllowedDatabaseValues() {
        assertThat(AssessmentServiceImpl.persistedReadiness("READY")).isEqualTo("HIGH");
        assertThat(AssessmentServiceImpl.persistedReadiness("NEAR")).isEqualTo("MEDIUM");
        assertThat(AssessmentServiceImpl.persistedReadiness("BUILDING")).isEqualTo("LOW");
        assertThat(AssessmentServiceImpl.persistedReadiness("PROVISIONAL")).isEqualTo("LOW");
    }

    @Test void startsAtSelfReportedLevelAndMovesDownAfterTwoOfFiveCorrect() {
        var user = new User();
        var attempt = AssessmentAttempt.builder().id(12L).user(user).attemptType("SMART_TEST")
                .status("IN_PROGRESS").build();
        var session = SmartTestSession.builder().attemptId(12L).attempt(attempt).goal("JLPT")
                .targetLevel("N4").selfReportedLevel("N4").build();
        when(users.findById(7L)).thenReturn(Optional.of(user));
        when(attempts.save(any())).thenReturn(attempt);
        when(sessions.save(any())).thenReturn(session);
        var pool = new HashMap<String, List<AssessmentQuestion>>();
        for (String skill : List.of("KANJI", "VOCABULARY", "GRAMMAR", "READING", "LISTENING")) {
            for (String level : List.of("N4", "N5")) {
                var items = new ArrayList<AssessmentQuestion>();
                for (int i = 1; i <= 5; i++) {
                    long id = (long) (pool.size() + 1) * 100 + i;
                    items.add(AssessmentQuestion.builder().id(id).skill(skill).jlptLevel(level)
                            .knowledgeTag(Tag.builder().code("JLPT").build())
                            .contextJson("{\"word\":\"" + skill + level + i + "\"}")
                            .questionText("Question " + id).correctOption(1).build());
                }
                pool.put(skill + level, items);
                if (level.equals("N4") || skill.equals("KANJI"))
                    when(questions.findByIsActiveTrueAndSkillAndJlptLevel(skill, level)).thenReturn(items);
            }
        }
        var issued = new ArrayList<SmartTestSessionQuestion>();
        when(sessionQuestions.saveAll(any())).thenAnswer(invocation -> {
            Iterable<SmartTestSessionQuestion> batch = invocation.getArgument(0);
            batch.forEach(issued::add);
            return issued;
        });
        when(skills.findBySessionAttemptIdOrderByIdSkillAsc(12L)).thenReturn(List.of());
        var started = service.startSmartTest(7L, new SmartTestStartRequest("JLPT", "N4", "N4", 6, 20));
        assertThat(started.currentQuestion().jlptLevel()).isEqualTo("N4");
        assertThat(started.selectedSkills()).containsExactly("KANJI", "VOCABULARY", "GRAMMAR", "READING", "LISTENING");
        assertThat(issued).hasSize(25);
        assertThat(issued).allMatch(item -> item.getQuestion().getJlptLevel().equals("N4"));

        when(attempts.findByIdAndUserIdForUpdate(12L, 7L)).thenReturn(Optional.of(attempt));
        when(sessions.findById(12L)).thenReturn(Optional.of(session));
        when(sessionQuestions.findAllForAttempt(12L)).thenAnswer(invocation -> new ArrayList<>(issued));
        var savedAnswers = new ArrayList<AssessmentAnswer>();
        when(answers.saveAndFlush(any())).thenAnswer(invocation -> {
            AssessmentAnswer answer = invocation.getArgument(0);
            savedAnswers.add(answer);
            return answer;
        });
        when(answers.findByAttemptId(12L)).thenAnswer(invocation -> new ArrayList<>(savedAnswers));
        var kanji = issued.stream().filter(item -> item.getQuestion().getSkill().equals("KANJI")).toList();
        for (int i = 0; i < 5; i++) {
            var response = service.answerSmartTest(7L, 12L,
                    new SmartTestAnswerRequest(kanji.get(i).getQuestion().getId(), i < 2 ? 1 : 2));
            if (i == 4) assertThat(response.currentQuestion().jlptLevel()).isEqualTo("N5");
        }
        assertThat(issued.stream().filter(item -> item.getQuestion().getSkill().equals("KANJI"))).hasSize(10);
        assertThat(savedAnswers).hasSize(5);
        verify(skills, never()).save(any());
    }
}
