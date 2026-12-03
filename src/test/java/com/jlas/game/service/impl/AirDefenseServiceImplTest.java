package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import com.jlas.game.dto.AirDefenseDtos.AirReportRequest;
import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.enums.SessionStatus;
import com.jlas.game.runtime.ArenaEventHub;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.runtime.GameSessionRegistry;
import com.jlas.game.runtime.GameWord;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import com.jlas.game.runtime.airdefense.AirDefenseSession;
import com.jlas.game.service.GameDeckService;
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
class AirDefenseServiceImplTest {
    @Mock GameSessionRegistry registry;
    @Mock GameSessionLifecycle lifecycle;
    @Mock ArenaEventHub hub;
    @Mock ArenaRateLimiter limiter;
    @Mock GameDeckService decks;
    @Mock GameMatchRecorder recorder;
    AirDefenseServiceImpl service;

    @BeforeEach void setUp() {
        GameProperties properties = new GameProperties(new GameProperties.Arena(3, 25, 30, 5000, 15000,
                new GameProperties.RateLimit(40, 60, 15, 30, 120, 180)),
                new GameProperties.Memory(900, 20, 5000));
        service = new AirDefenseServiceImpl(registry, lifecycle, hub, limiter, properties, decks);
    }

    @Test void soloLaunchAwaitsStartAndRejectsAttack() {
        AirDefenseSession session = launch(PlayMode.SOLO);
        when(registry.require("air", AirDefenseSession.class, 7L)).thenReturn(session);
        assertThat(session.isAwaitingStart()).isTrue();
        assertThat(service.attack("air", 7L, 10).sent()).isFalse();
        assertThat(service.kill("air", 7L, "w0", "がっこう").verified()).isFalse();
        verifyNoInteractions(hub);
    }

    @Test void versusKillVerifiesAnswerAndRejectsWrongInput() {
        AirDefenseSession session = launch(PlayMode.VERSUS);
        when(registry.require("air", AirDefenseSession.class, 7L)).thenReturn(session);
        assertThat(service.kill("air", 7L, "w0", "wrong").verified()).isFalse();
        assertThat(service.kill("air", 7L, "w0", "がっこう").verified()).isTrue();
        assertThat(session.player(7L).getVerifiedKills()).isEqualTo(1);
        assertThat(session.player(7L).getRejectedKills()).isEqualTo(1);
        assertThat(service.kill("air", 7L, "missing", "がっこう").verified()).isFalse();
    }

    @Test void reportClampsClientValuesAndZeroHpEndsVersusWithOpponentWinner() {
        AirDefenseSession session = launch(PlayMode.VERSUS);
        when(registry.require("air", AirDefenseSession.class, 7L)).thenReturn(session);
        when(lifecycle.recorder()).thenReturn(recorder);
        AirReportRequest report = new AirReportRequest(-10, 2000, -4L, -1, -1, 0, -2);
        var view = service.report("air", 7L, report);
        assertThat(session.player(7L).getMaxHp()).isEqualTo(1000);
        assertThat(session.player(7L).getHp()).isZero();
        assertThat(session.player(7L).getScore()).isZero();
        assertThat(view.status()).isEqualTo(SessionStatus.FINISHED);
        assertThat(view.result().winnerUserId()).isEqualTo(8L);
        verify(lifecycle).completed(same(session), same(view.result()), any(), eq(Set.of()));
    }

    @Test void invalidMilestoneHasExactErrorCode() {
        AirDefenseSession session = launch(PlayMode.VERSUS);
        when(registry.require("air", AirDefenseSession.class, 7L)).thenReturn(session);
        assertThatThrownBy(() -> service.attack("air", 7L, 11)).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        verifyNoInteractions(hub);
    }

    private AirDefenseSession launch(PlayMode mode) {
        GameWord word = new GameWord(1L, "学校", "がっこう", "学校", "がっこう", "school", null);
        GameOptions options = new GameOptions("NORMAL", 60, null, null, null, null, null, null);
        List<PlayerSeat> seats = mode == PlayMode.SOLO
                ? List.of(new PlayerSeat(7L, "One", null, 0))
                : List.of(new PlayerSeat(7L, "One", null, 0), new PlayerSeat(8L, "Two", null, 1));
        LaunchRequest request = new LaunchRequest("air", mode, mode == PlayMode.SOLO ? null : "room", null,
                null, 1L, "Words", DeckField.KANJI, DeckField.HIRAGANA, options, seats, List.of(word));
        AirDefenseSession session = (AirDefenseSession) service.launch(request);
        verify(registry).register(session);
        return session;
    }
}
