package com.jlas.game.runtime.airdefense;

import com.jlas.game.enums.PlayMode;
import com.jlas.game.runtime.GameWord;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AirDefenseSessionTest {
    @Test void restartReplacesWordsAndRecalculatesDeadline() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var launch = new LaunchRequest("s", PlayMode.SOLO, null, null, null, null, null,
                null, null, null, List.of(new PlayerSeat(7L, "A", null, 1)), List.of());
        var first = new GameWord(1L, "one", "one", null, null, null, null);
        var second = new GameWord(2L, "two", "two", null, null, null, null);
        var session = new AirDefenseSession(launch, List.of(first, second), 30, now, now);
        assertThat(session.getSequence()).containsExactly("w0", "w1");
        assertThat(session.word("w1")).isEqualTo(second);
        assertThat(session.getEndsAt()).isEqualTo(now.plusSeconds(30));
        session.restart(List.of(second), 0, now.plusSeconds(5));
        assertThat(session.getSequence()).containsExactly("w0");
        assertThat(session.word("w1")).isNull();
        assertThat(session.word("w0")).isEqualTo(second);
        assertThat(session.getEndsAt()).isNull();
    }

    @Test void playersAreOrderedBySeatAndOpponentExcludesSelf() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var launch = new LaunchRequest("s", PlayMode.VERSUS, "r", "C", null, null, null,
                null, null, null, List.of(), List.of());
        var session = new AirDefenseSession(launch, List.of(), 30, now, now);
        var second = new AirDefensePlayer(new PlayerSeat(8L, "B", null, 2));
        var first = new AirDefensePlayer(new PlayerSeat(7L, "A", null, 1));
        session.addPlayer(second);
        session.addPlayer(first);
        assertThat(session.orderedPlayers()).containsExactly(first, second);
        assertThat(session.opponentOf(7L)).isSameAs(second);
        assertThat(session.player(7L)).isSameAs(first);
    }
}
