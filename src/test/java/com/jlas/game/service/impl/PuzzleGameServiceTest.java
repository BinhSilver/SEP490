package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.dto.PuzzleDtos.AnswerAction;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.enums.SessionStatus;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.runtime.GameSessionRegistry;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import com.jlas.game.runtime.puzzle.PuzzleContent;
import com.jlas.game.runtime.puzzle.PuzzleSession;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PuzzleGameServiceTest {
    @Mock GameSessionRegistry sessions;
    @Mock GameSessionLifecycle lifecycle;
    @Mock ArenaRateLimiter limiter;
    @Mock PuzzleContent content;
    PuzzleGameService service;

    @BeforeEach void setUp() { service = new PuzzleGameService(sessions, lifecycle, limiter, content); }

    @Test void soloRiddleScoresCorrectAnswerAndCompletesOnReady() {
        PuzzleSession session = launch(GameType.SPHINX_RIDDLE);
        when(sessions.require("session", PuzzleSession.class, 7L)).thenReturn(session);
        assertThat(service.state(7L, "session").phase()).isEqualTo("PLAYING");
        assertThat(service.answer(7L, "session", new AnswerAction(1, "wrong")).correct()).isFalse();
        assertThat(service.answer(7L, "session", new AnswerAction(1, "がっこう")).correct()).isTrue();
        assertThat(service.state(7L, "session").phase()).isEqualTo("REVEALED");
        service.ready(7L, "session", 1);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.FINISHED);
        assertThat(session.getSummary().lines()).singleElement().satisfies(line ->
                assertThat(line.score()).isEqualTo(2));
        verify(lifecycle).completed(same(session), same(session.getSummary()), isNull(), eq(java.util.Set.of()));
        verify(limiter, times(2)).check(7L, "puzzle-answer", 100);
    }

    @Test void imageRequestForUnopenedOrForeignImageReturnsNotFound() {
        PuzzleSession session = launch(GameType.PICTURE_REBUS);
        when(sessions.require("session", PuzzleSession.class, 7L)).thenReturn(session);
        assertThatThrownBy(() -> service.image(7L, "session", 1, "hidden.webp"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test void abortBroadcastsAndNotifiesLifecycleOnce() {
        PuzzleSession session = launch(GameType.SPHINX_RIDDLE);
        service.sphinxEngine().abort(session);
        service.sphinxEngine().abort(session);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.ABORTED);
        verify(lifecycle, times(1)).aborted(session);
    }

    private PuzzleSession launch(GameType type) {
        PuzzleContent.Entry entry = new PuzzleContent.Entry("one", "N5", "Question", "学校", "がっこう", "school",
                "Explanation", List.of("学校", "がっこう"), List.of("front.webp", "back.webp"), List.of());
        when(content.forLevel(type, "N5")).thenReturn(List.of(entry));
        LaunchRequest request = new LaunchRequest("session", PlayMode.SOLO, null, null, null, null, null,
                null, null, null, List.of(new PlayerSeat(7L, "Player", null, 0)), List.of(), "N5");
        PuzzleSession session = (PuzzleSession) switch (type) {
            case SPHINX_RIDDLE -> service.sphinxEngine().launch(request);
            case PICTURE_REBUS -> service.pictureRebusEngine().launch(request);
            default -> service.drawGuessEngine().launch(request);
        };
        verify(sessions).register(session);
        return session;
    }
}
