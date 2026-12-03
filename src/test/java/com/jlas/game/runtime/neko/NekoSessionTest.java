package com.jlas.game.runtime.neko;

import com.jlas.game.dto.NekoDtos.NekoChoiceView;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.runtime.GameWord;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class NekoSessionTest {
    @Test void roundsWrapAndPlayersFinishIndependently() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var word = new GameWord(1L, "prompt", "answer", null, null, null, null);
        var launch = new LaunchRequest("s", PlayMode.VERSUS, "r", "C", null, null, null,
                null, null, null, List.of(), List.of(word, word));
        var round = new NekoRound("r1", 0, word, List.of(new NekoChoiceView("c", "answer")), "c", null);
        var session = new NekoSession(launch, new NekoSession.Config("EASY", 3, 2, 60), List.of(round), now, now);
        assertThat(session.getAnswerPool()).containsExactly("answer");
        assertThat(session.roundAt(-1)).isEqualTo(round);
        assertThat(session.roundAt(2)).isEqualTo(round);
        var second = new NekoPlayer(new PlayerSeat(8L, "B", null, 2), 3, now);
        var first = new NekoPlayer(new PlayerSeat(7L, "A", null, 1), 3, now);
        session.addPlayer(second);
        session.addPlayer(first);
        assertThat(session.orderedPlayers()).containsExactly(first, second);
        first.finish(NekoPlayer.FINISH_TIME, now);
        assertThat(session.allFinished()).isFalse();
        second.finish(NekoPlayer.FINISH_TIME, now);
        assertThat(session.allFinished()).isTrue();
    }
}
