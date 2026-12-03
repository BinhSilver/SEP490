package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.dto.MemoryDtos.MemoryStartRequest;
import com.jlas.game.entity.MemoryMatchResult;
import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.enums.SessionStatus;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.runtime.GameScheduler;
import com.jlas.game.runtime.GameSessionRegistry;
import com.jlas.game.runtime.GameWord;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import com.jlas.game.runtime.memory.MemoryCard;
import com.jlas.game.runtime.memory.MemorySession;
import com.jlas.game.service.GameDeckService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.junit.jupiter.api.function.Executable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MemoryMatchServiceImplTest {
    private static final List<GameWord> WORDS = List.of(
            new GameWord(1L, "日", "ngày", "日", "にち", "ngày", "nhật"),
            new GameWord(2L, "月", "tháng", "月", "つき", "tháng", "nguyệt"));

    @Mock GameSessionRegistry registry;
    @Mock GameSessionLifecycle lifecycle;
    @Mock GameMatchRecorder recorder;
    @Mock GameScheduler scheduler;
    @Mock ArenaRateLimiter limiter;
    @Mock GameDeckService decks;
    MemoryMatchServiceImpl service;

    @BeforeEach void setUp() {
        var properties = new GameProperties(new GameProperties.Arena(3, 25, 30, 5000, 15000,
                new GameProperties.RateLimit(40, 60, 15, 30, 120, 180)), new GameProperties.Memory(900, 20, 5000));
        service = new MemoryMatchServiceImpl(registry, lifecycle, scheduler, limiter, properties, decks);
        ScheduledFuture<?> task = mock(ScheduledFuture.class);
        doReturn(task).when(scheduler).at(any(), any());
        doReturn(task).when(scheduler).after(anyLong(), any());
        when(lifecycle.recorder()).thenReturn(recorder);
    }

    private MemorySession launch(PlayMode mode, boolean keepTurnOnMatch) {
        var options = new GameOptions(null, null, 4, 15, "CLASSIC", null, keepTurnOnMatch, 7L);
        var seats = mode == PlayMode.VERSUS
                ? List.of(new PlayerSeat(7L, "A", null, 1), new PlayerSeat(8L, "B", null, 2))
                : List.of(new PlayerSeat(7L, "A", null, 1));
        var session = (MemorySession) service.launch(new LaunchRequest("m1", mode, "room", "C", 9L, 2L, "Deck",
                DeckField.KANJI, DeckField.MEANING, options, seats, WORDS));
        when(registry.require(eq("m1"), eq(MemorySession.class), anyLong())).thenReturn(session);
        return session;
    }

    /** Versus game with both coin sides chosen; user 7 was drafted to go first. */
    private MemorySession runningVersus(boolean keepTurnOnMatch) {
        var session = launch(PlayMode.VERSUS, keepTurnOnMatch);
        service.chooseCoinSide("m1", 7L, "JLAS");
        service.chooseCoinSide("m1", 8L, "MASCOT");
        session.setPlayStartedAt(Instant.now().minusSeconds(1));
        return session;
    }

    private static Map<Integer, List<MemoryCard>> pairs(MemorySession session) {
        return session.getCards().stream().collect(Collectors.groupingBy(MemoryCard::getPairId));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }

    @Test void launchBuildsShuffledBoardWithOneQuestionAndOneAnswerCardPerPair() {
        var session = launch(PlayMode.VERSUS, false);
        assertThat(session.getCards()).hasSize(4);
        assertThat(session.getCards()).extracting(MemoryCard::getPosition).containsExactlyInAnyOrder(0, 1, 2, 3);
        pairs(session).values().forEach(pair -> assertThat(pair).extracting(MemoryCard::getFace)
                .containsExactlyInAnyOrder(DeckField.KANJI, DeckField.MEANING));
        assertThat(session.getCards()).allMatch(card -> MemoryCard.HIDDEN.equals(card.getState()));
        verify(registry).register(session);
    }

    @Test void stateViewNeverLeaksHiddenCardContent() {
        launch(PlayMode.VERSUS, false);
        var view = service.state("m1", 7L);
        assertThat(view.cards()).allMatch(card -> card.content() == null);
    }

    @Test void soloLaunchWaitsForStartAndRejectsFlips() {
        var session = launch(PlayMode.SOLO, false);
        assertThat(session.isAwaitingStart()).isTrue();
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 7L, session.getCards().get(0).getCardInstanceId()));
    }

    @Test void soloStartValidatesBoardObjectiveAndTotalTime() {
        launch(PlayMode.SOLO, false);
        assertCode(ErrorCode.VALIDATION_FAILED,
                () -> service.start("m1", 7L, new MemoryStartRequest(null, null, null, 13, null, null, null)));
        assertCode(ErrorCode.VALIDATION_FAILED,
                () -> service.start("m1", 7L, new MemoryStartRequest(null, null, null, 10, null, null, null)));
        assertCode(ErrorCode.VALIDATION_FAILED,
                () -> service.start("m1", 7L, new MemoryStartRequest(null, null, null, 22, null, null, null)));
        assertCode(ErrorCode.VALIDATION_FAILED,
                () -> service.start("m1", 7L, new MemoryStartRequest(null, null, null, null, "SPEED", null, null)));
        assertCode(ErrorCode.VALIDATION_FAILED,
                () -> service.start("m1", 7L, new MemoryStartRequest(null, null, null, null, "TIME_ATTACK", 200, null)));
        verify(decks, never()).pickCards(anyLong(), anyLong(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test void soloStartRebuildsBoardFromPickedCardsAndSetsTimeAttackDeadline() {
        var session = launch(PlayMode.SOLO, false);
        var many = java.util.stream.LongStream.rangeClosed(1, 6)
                .mapToObj(i -> new GameWord(i, "p" + i, "a" + i, "k", "r", "m", "h")).toList();
        when(decks.pickCards(eq(7L), eq(2L), eq(DeckField.KANJI), eq(DeckField.MEANING), any(), eq(6), any()))
                .thenReturn(new GameDeckService.PickedDeck(DeckField.KANJI, DeckField.MEANING, many, List.of()));
        var view = service.start("m1", 7L, new MemoryStartRequest(null, null, null, 12, "TIME_ATTACK", 300, null));
        assertThat(session.isAwaitingStart()).isFalse();
        assertThat(session.getCards()).hasSize(12);
        assertThat(session.getTotalDeadlineAt()).isEqualTo(session.getPlayStartedAt().plusSeconds(300));
        assertThat(view.status()).isEqualTo("RUNNING");
        verify(recorder).updateSettings(eq(9L), any());
        // a second start is ignored and does not pick cards again
        service.start("m1", 7L, null);
        verify(decks, times(1)).pickCards(anyLong(), anyLong(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test void coinTossValidatesSidesAndStartsWithDraftedPlayer() {
        var session = launch(PlayMode.VERSUS, false);
        var first = session.getCards().get(0).getCardInstanceId();
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 7L, first));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.chooseCoinSide("m1", 7L, "HEADS"));
        service.chooseCoinSide("m1", 7L, "JLAS");
        assertCode(ErrorCode.CONFLICT, () -> service.chooseCoinSide("m1", 8L, "JLAS"));
        assertThat(session.getCoinStartedAt()).isNull();
        service.chooseCoinSide("m1", 8L, "MASCOT");
        assertThat(session.getCoinStartedAt()).isNotNull();
        assertThat(session.getCurrentTurnUserId()).isEqualTo(7L);
        assertThat(session.getCoinResult()).isEqualTo("JLAS");
        // re-sending the same side after the toss is a no-op, a different side is rejected
        service.chooseCoinSide("m1", 7L, "JLAS");
        assertCode(ErrorCode.CONFLICT, () -> service.chooseCoinSide("m1", 7L, "MASCOT"));
        // play starts only after the intro animation
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 7L, first));
    }

    @Test void flipChecksTurnCardExistenceAndAlreadyOpenedCards() {
        var session = runningVersus(false);
        var card = session.getCards().get(0).getCardInstanceId();
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 8L, card));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.flip("m1", 7L, "missing"));
        service.flip("m1", 7L, card);
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 7L, card));
        assertThat(session.getMovesUsed()).isZero();
    }

    @Test void mismatchKeepsCardsOpenThenSchedulesHideAndLocksFurtherFlips() {
        var session = runningVersus(false);
        var byPair = pairs(session);
        var a = byPair.get(0).get(0);
        var b = byPair.get(1).get(0);
        service.flip("m1", 7L, a.getCardInstanceId());
        service.flip("m1", 7L, b.getCardInstanceId());
        assertThat(session.isResolving()).isTrue();
        assertThat(session.getMovesUsed()).isEqualTo(1);
        assertThat(session.player(7L).getMistakes()).isEqualTo(1);
        assertThat(session.getMistakesByPair()).containsEntry(0, 1).containsEntry(1, 1);
        verify(scheduler).after(eq(900L), any());
        var other = byPair.get(0).get(1).getCardInstanceId();
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 7L, other));
    }

    @Test void matchPassesTurnUnlessKeepTurnOnMatchIsEnabled() {
        var passing = runningVersus(false);
        var pair = pairs(passing).get(0);
        service.flip("m1", 7L, pair.get(0).getCardInstanceId());
        service.flip("m1", 7L, pair.get(1).getCardInstanceId());
        assertThat(pair).allMatch(card -> MemoryCard.MATCHED.equals(card.getState()) && card.getMatchedByUserId() == 7L);
        assertThat(passing.getCurrentTurnUserId()).isEqualTo(8L);
        assertThat(passing.player(7L).getPairsFound()).isEqualTo(1);

        var keeping = runningVersus(true);
        var keptPair = pairs(keeping).get(0);
        service.flip("m1", 7L, keptPair.get(0).getCardInstanceId());
        service.flip("m1", 7L, keptPair.get(1).getCardInstanceId());
        assertThat(keeping.getCurrentTurnUserId()).isEqualTo(7L);
    }

    @Test void clearingTheBoardFinishesAndRecordsOneResultPerPlayer() {
        var session = runningVersus(true);
        for (var pair : pairs(session).values()) {
            service.flip("m1", 7L, pair.get(0).getCardInstanceId());
            service.flip("m1", 7L, pair.get(1).getCardInstanceId());
        }
        assertThat(session.getStatus()).isEqualTo(SessionStatus.FINISHED);
        assertThat(session.getOutcome()).isEqualTo(MemorySession.OUTCOME_CLEARED);
        assertThat(session.getSummary().winnerUserId()).isEqualTo(7L);
        assertThat(session.getSummary().draw()).isFalse();
        var results = ArgumentCaptor.forClass(MemoryMatchResult.class);
        verify(recorder, times(2)).recordMemory(results.capture());
        assertThat(results.getAllValues()).filteredOn(MemoryMatchResult::getWinner).hasSize(1);
        verify(lifecycle).completed(eq(session), any(), any(), eq(java.util.Set.of()));
        assertCode(ErrorCode.CONFLICT, () -> service.flip("m1", 8L, session.getCards().get(0).getCardInstanceId()));
    }

    @Test void forfeitEndsVersusGameAndOpponentWins() {
        var session = runningVersus(false);
        service.forfeit(session, 7L);
        assertThat(session.getOutcome()).isEqualTo(MemorySession.OUTCOME_ABANDONED);
        assertThat(session.getSummary().winnerUserId()).isEqualTo(8L);
        verify(lifecycle).completed(eq(session), any(), any(), eq(java.util.Set.of(7L)));
        // forfeiting a finished game changes nothing
        service.forfeit(session, 8L);
        verify(lifecycle, times(1)).completed(any(), any(), any(), anySet());
    }

    @Test void pauseIsSoloOnlyAndResumeRestoresRunningState() {
        runningVersus(false);
        assertCode(ErrorCode.CONFLICT, () -> service.setPaused("m1", 7L, true));

        var solo = launch(PlayMode.SOLO, false);
        service.setPaused("m1", 7L, true);
        assertThat(solo.getStatus()).isEqualTo(SessionStatus.RUNNING);
        solo.setAwaitingStart(false);
        assertThat(service.setPaused("m1", 7L, true).status()).isEqualTo("PAUSED");
        assertThat(solo.getPausedAt()).isNotNull();
        assertThat(service.setPaused("m1", 7L, false).status()).isEqualTo("RUNNING");
        assertThat(solo.getPausedAt()).isNull();
    }

    @Test void abortMarksSessionAbortedOnce() {
        var session = runningVersus(false);
        service.abort(session);
        service.abort(session);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ABORTED);
        verify(lifecycle, times(1)).aborted(session);
    }
}
