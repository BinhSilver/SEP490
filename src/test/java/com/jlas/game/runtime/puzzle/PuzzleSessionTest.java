package com.jlas.game.runtime.puzzle;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.enums.SessionStatus;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PuzzleSessionTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");

    private PuzzleContent.Entry entry() {
        return new PuzzleContent.Entry("one", "N5", "What?", "猫", "ねこ", "cat",
                "Because", List.of("猫", "ねこ"), List.of(), List.of());
    }

    private PuzzleSession session(PlayMode mode) {
        var seats = mode == PlayMode.SOLO ? List.of(new PlayerSeat(7L, "A", null, 0))
                : List.of(new PlayerSeat(7L, "A", null, 0), new PlayerSeat(8L, "B", null, 1));
        var request = new LaunchRequest("s", mode, null, null, null, null, null, null, null,
                new GameOptions(null, 30, null, null, null, null, null, null), seats, List.of(), "N5");
        return new PuzzleSession(GameType.SPHINX_RIDDLE, request, now, List.of(entry()), null, 0);
    }

    @Test void versusEarlyAnswerEarnsThreeAndFinishesAfterBothPlayersAnswer() {
        var session = session(PlayMode.VERSUS);
        assertThat(session.answer(7L, 1, "ねこ", now.plusSeconds(9))).isTrue();
        assertThat(session.view(7L, now).players().getFirst().score()).isEqualTo(3);
        assertThat(session.answer(8L, 1, "猫", now.plusSeconds(10))).isTrue();
        assertThat(session.view(7L, now).phase()).isEqualTo("REVEALED");
        session.ready(7L, 1, now.plusSeconds(11));
        assertThat(session.getStatus()).isEqualTo(SessionStatus.RUNNING);
        session.ready(8L, 1, now.plusSeconds(11));
        assertThat(session.getStatus()).isEqualTo(SessionStatus.FINISHED);
        assertThat(session.getSummary().winnerUserId()).isEqualTo(7L);
        assertThat(session.getSummary().lines().getFirst().score()).isEqualTo(3);
    }

    @Test void wrongAnswerDoesNotScoreAndExpiredRoundRejectsFurtherAnswers() {
        var session = session(PlayMode.SOLO);
        assertThat(session.answer(7L, 1, "dog", now)).isFalse();
        session.advance(now.plusSeconds(30));
        assertThat(session.view(7L, now).phase()).isEqualTo("REVEALED");
        assertThatThrownBy(() -> session.answer(7L, 1, "ねこ", now.plusSeconds(31)))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
    }
}
