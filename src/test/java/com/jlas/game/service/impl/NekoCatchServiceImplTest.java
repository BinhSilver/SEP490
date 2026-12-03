package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.enums.SessionStatus;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.runtime.GameSessionRegistry;
import com.jlas.game.runtime.GameWord;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import com.jlas.game.runtime.neko.NekoSession;
import com.jlas.game.service.GameDeckService;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NekoCatchServiceImplTest {
    @Mock GameSessionRegistry registry;
    @Mock GameDeckService decks;
    @Mock GameSessionLifecycle lifecycle;
    @Mock ArenaRateLimiter limiter;
    NekoCatchServiceImpl service;

    @BeforeEach void setUp() {
        GameProperties properties = new GameProperties(new GameProperties.Arena(3, 25, 30, 5000, 15000,
                new GameProperties.RateLimit(40, 60, 15, 30, 120, 180)),
                new GameProperties.Memory(900, 20, 5000));
        service = new NekoCatchServiceImpl(registry, decks, lifecycle, limiter, properties);
    }

    @Test void soloLaunchWaitsForStartAndRejectsChoiceBeforeStart() {
        NekoSession session = launch(PlayMode.SOLO);
        when(registry.require("neko", NekoSession.class, 7L)).thenReturn(session);
        assertThat(session.isAwaitingStart()).isTrue();
        assertThatThrownBy(() -> service.catchChoice("neko", 7L, "r0", "r0c0"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test void correctChoiceScoresAndStaleChoiceDoesNotAdvance() {
        NekoSession session = launch(PlayMode.SOLO);
        session.setAwaitingStart(false);
        session.setStartAt(Instant.now().minusSeconds(1));
        when(registry.require("neko", NekoSession.class, 7L)).thenReturn(session);
        var correctId = session.roundAt(0).correctChoiceId();
        var result = service.catchChoice("neko", 7L, "r0", correctId);
        assertThat(result.accepted()).isTrue();
        assertThat(result.correct()).isTrue();
        assertThat(result.advanced()).isTrue();
        assertThat(result.me().score()).isPositive();
        assertThat(result.me().roundIndex()).isEqualTo(1);
        var stale = service.catchChoice("neko", 7L, "r0", correctId);
        assertThat(stale.accepted()).isFalse();
        assertThat(stale.me().roundIndex()).isEqualTo(1);
    }

    @Test void shieldBlocksWrongFishAndIsConsumed() {
        NekoSession session = launch(PlayMode.SOLO);
        session.setAwaitingStart(false);
        session.setStartAt(Instant.now().minusSeconds(1));
        session.player(7L).setShield(true);
        when(registry.require("neko", NekoSession.class, 7L)).thenReturn(session);
        var round = session.roundAt(0);
        String wrongId = round.choices().stream().map(c -> c.id())
                .filter(id -> !id.equals(round.correctChoiceId())).findFirst().orElseThrow();
        var result = service.catchChoice("neko", 7L, "r0", wrongId);
        assertThat(result.shieldBlocked()).isTrue();
        assertThat(result.me().lives()).isEqualTo(3);
        assertThat(result.me().shield()).isFalse();
        assertThat(result.me().roundIndex()).isEqualTo(1);
    }

    @Test void versusCannotPauseAndForfeitAwardsOtherPlayer() {
        NekoSession session = launch(PlayMode.VERSUS);
        when(registry.require("neko", NekoSession.class, 7L)).thenReturn(session);
        assertThatThrownBy(() -> service.setPaused("neko", 7L, true))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        service.forfeit(session, 7L);
        assertThat(session.getStatus()).isEqualTo(SessionStatus.FINISHED);
        assertThat(session.getSummary().winnerUserId()).isEqualTo(8L);
        verify(lifecycle).completed(same(session), same(session.getSummary()), any(), eq(Set.of(7L)));
    }

    private NekoSession launch(PlayMode mode) {
        List<GameWord> words = List.of(
                new GameWord(1L, "学校", "がっこう", "学校", "がっこう", "school", null),
                new GameWord(2L, "先生", "せんせい", "先生", "せんせい", "teacher", null));
        GameOptions options = new GameOptions("NORMAL", 60, null, null, null, null, null, null);
        List<PlayerSeat> seats = mode == PlayMode.SOLO
                ? List.of(new PlayerSeat(7L, "One", null, 0))
                : List.of(new PlayerSeat(7L, "One", null, 0), new PlayerSeat(8L, "Two", null, 1));
        LaunchRequest request = new LaunchRequest("neko", mode, mode == PlayMode.SOLO ? null : "room", null,
                null, 1L, "Words", DeckField.KANJI, DeckField.HIRAGANA, options, seats, words);
        NekoSession session = (NekoSession) service.launch(request);
        verify(registry).register(session);
        return session;
    }
}
