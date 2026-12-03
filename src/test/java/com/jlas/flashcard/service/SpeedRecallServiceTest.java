package com.jlas.flashcard.service;

import com.jlas.auth.entity.User;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.dto.SpeedRecallDtos.AnswerRequest;
import com.jlas.flashcard.dto.SpeedRecallDtos.CreateRequest;
import com.jlas.flashcard.dto.SpeedRecallDtos.NextRequest;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.entity.FlashcardCardProgress;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.entity.FlashcardSpeedRecallAnswer;
import com.jlas.flashcard.entity.FlashcardSpeedRecallSession;
import com.jlas.flashcard.entity.FlashcardStudySession;
import com.jlas.flashcard.repository.*;
import com.jlas.flashcard.speedrecall.SpeedRecallRules.Outcome;
import com.jlas.flashcard.speedrecall.SpeedRecallRules.State;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SpeedRecallServiceTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 9, 0);
    @Mock FlashcardStudyAccess access;
    @Mock FlashcardCardRepository cards;
    @Mock FlashcardCardProgressRepository progress;
    @Mock FlashcardStudySessionRepository studies;
    @Mock FlashcardSpeedRecallSessionRepository sessions;
    @Mock FlashcardSpeedRecallAnswerRepository answers;
    @Mock EntityManager em;
    @Mock SpeedRecallClock clock;
    @Mock SpeedRecallTimeLimitRepository timeLimits;
    SpeedRecallService service;

    @BeforeEach void setUp() {
        service = new SpeedRecallService(access, cards, progress, studies, sessions, answers, em, clock, timeLimits);
    }

    @Test void optionsCountsEligibleUniqueLearningAndStarredCards() {
        FlashcardSet set = set();
        FlashcardCard first = card(1L, "学校", "がっこう");
        FlashcardCard duplicate = card(2L, "学校", "がっこう");
        FlashcardCard second = card(3L, "先生", "せんせい");
        FlashcardCard invalid = card(4L, "かな", "かな");
        FlashcardCardProgress mastered = FlashcardCardProgress.builder().card(first).status("MASTERED").build();
        FlashcardCardProgress duplicateMastered = FlashcardCardProgress.builder().card(duplicate).status("MASTERED").build();
        FlashcardCardProgress starred = FlashcardCardProgress.builder().card(second).isStarred(true).build();
        when(access.studyable(3L, 7L)).thenReturn(set);
        when(cards.findBySetIdOrderByPositionAscIdAsc(3L)).thenReturn(List.of(first, duplicate, second, invalid));
        when(progress.findByUserIdAndCardSetId(7L, 3L)).thenReturn(List.of(mastered, duplicateMastered, starred));

        var result = service.options(3L, 7L, null);
        assertThat(result.totalCards()).isEqualTo(4);
        assertThat(result.eligible()).isEqualTo(2);
        assertThat(result.excluded()).isEqualTo(2);
        assertThat(result.learning()).isEqualTo(1);
        assertThat(result.starred()).isEqualTo(1);
        assertThat(result.cards().get(1).unavailableReason()).isEqualTo("Trùng cặp từ");
        assertThat(result.cards().get(3).eligible()).isFalse();
    }

    @Test void requestedCardsRejectsInvalidOrForeignSubsetWithExactErrorCode() {
        List<FlashcardCard> pool = List.of(card(1L, "学校", "がっこう"), card(2L, "先生", "せんせい"));
        assertBadRequest(() -> SpeedRecallService.requestedCards(pool,
                new CreateRequest("request", "ALL", 1, false, null, List.of(1L), null)));
        assertBadRequest(() -> SpeedRecallService.requestedCards(pool,
                new CreateRequest("request", "CUSTOM", 2, false, null, List.of(1L, 1L), null)));
        assertBadRequest(() -> SpeedRecallService.requestedCards(pool,
                new CreateRequest("request", "RANDOM", 1, false, null, List.of(9L), null)));
        assertThat(SpeedRecallService.requestedCards(pool,
                new CreateRequest("request", "CUSTOM", 1, false, null, List.of(2L), null)))
                .extracting(FlashcardCard::getId).containsExactly(2L);
    }

    @Test void createRejectsInvalidTimeLimitBeforeLockingUser() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.create(3L, 7L,
                new CreateRequest("request", "ALL", 1, false, null, null, 7)));
        verifyNoInteractions(em, studies, sessions);
    }

    @Test void ownedSessionRejectsWrongUserAndSet() {
        FlashcardSpeedRecallSession session = session();
        when(sessions.lockById(10L)).thenReturn(Optional.of(session));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.state(3L, 8L, 10L));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.state(4L, 7L, 10L));
        verifyNoInteractions(answers);
    }

    @Test void wrongAttemptPreservesDeadlineAndCorrectAnswerFinishesWithScore() {
        FlashcardSpeedRecallSession session = session();
        session.setState(State.PLAYING);
        FlashcardSpeedRecallAnswer answer = new FlashcardSpeedRecallAnswer();
        answer.setId(20L);
        answer.setCard(card(1L, "学校", "がっこう"));
        answer.setQuestionText("学校");
        answer.setExpectedAnswer("がっこう");
        answer.setReading("がっこう");
        answer.setOutcome(Outcome.ACTIVE);
        answer.setTimeLimitMs(5000);
        answer.setStreakBefore(0);
        answer.setDeadlineAt(NOW.plusSeconds(3));
        when(clock.now()).thenReturn(NOW);
        when(sessions.lockById(10L)).thenReturn(Optional.of(session));
        when(answers.findBySessionIdOrderByQuestionIndexAsc(10L)).thenReturn(List.of(answer));
        when(sessions.best(eq(7L), eq(3L), anyString(), anyString(), eq("ALL"), eq(1), eq(false), any()))
                .thenReturn(List.of());

        var wrong = service.answer(3L, 7L, 10L, new AnswerRequest(20L, "wrong", "no"), false);
        assertThat(wrong.feedback().result()).isEqualTo("WRONG");
        assertThat(session.getState()).isEqualTo(State.PLAYING);
        assertThat(answer.getOutcome()).isEqualTo(Outcome.ACTIVE);
        assertThat(answer.getDeadlineAt()).isEqualTo(NOW.plusSeconds(3));

        var correct = service.answer(3L, 7L, 10L, new AnswerRequest(20L, "correct", "がっこう"), false);
        assertThat(correct.state()).isEqualTo("FINISHED");
        assertThat(correct.stats().correct()).isEqualTo(1);
        assertThat(correct.stats().score()).isPositive();
        assertThat(answer.getOutcome()).isEqualTo(Outcome.CORRECT);
        assertThat(session.getSession().getStatus()).isEqualTo("COMPLETED");
    }

    @Test void timeoutSignalBeforeServerDeadlineDoesNotGrade() {
        FlashcardSpeedRecallSession session = session();
        session.setState(State.PLAYING);
        FlashcardSpeedRecallAnswer answer = new FlashcardSpeedRecallAnswer();
        answer.setId(20L);
        answer.setQuestionText("学校");
        answer.setExpectedAnswer("がっこう");
        answer.setOutcome(Outcome.ACTIVE);
        answer.setTimeLimitMs(5000);
        answer.setDeadlineAt(NOW.plusSeconds(2));
        when(clock.now()).thenReturn(NOW);
        when(sessions.lockById(10L)).thenReturn(Optional.of(session));
        when(answers.findBySessionIdOrderByQuestionIndexAsc(10L)).thenReturn(List.of(answer));

        var view = service.answer(3L, 7L, 10L, new AnswerRequest(20L, "timeout", ""), true);
        assertThat(view.state()).isEqualTo("PLAYING");
        assertThat(answer.getOutcome()).isEqualTo(Outcome.ACTIVE);
        assertThat(answer.getAnswerRequestId()).isNull();
    }

    private static FlashcardSet set() {
        return FlashcardSet.builder().id(3L).title("Words").owner(User.builder().id(7L).build()).build();
    }
    private static FlashcardCard card(long id, String front, String reading) {
        return FlashcardCard.builder().id(id).front(front).reading(reading).meaning("meaning").build();
    }
    private static FlashcardSpeedRecallSession session() {
        FlashcardStudySession base = FlashcardStudySession.builder().id(10L).user(User.builder().id(7L).build())
                .set(set()).mode("KANJI_TO_READING").status("IN_PROGRESS").build();
        FlashcardSpeedRecallSession session = new FlashcardSpeedRecallSession();
        session.setId(10L);
        session.setSession(base);
        session.setTotalQuestions(1);
        session.setSelectionFilter("ALL");
        session.setRulesVersion("test");
        session.setContentVersion("content");
        session.setCreatedAt(NOW);
        session.setExpiresAt(NOW.plusMinutes(30));
        return session;
    }
    private static void assertBadRequest(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }
    private static void assertStatus(HttpStatus status, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(status));
    }
}
