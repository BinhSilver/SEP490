package com.jlas.game.runtime.memory;

import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.runtime.LaunchRequest;
import com.jlas.game.runtime.PlayerSeat;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MemorySessionTest {
    @Test void tracksTurnsBoardCompletionAndPausesWithoutInflatingElapsedTime() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var launch = new LaunchRequest("s", PlayMode.VERSUS, "room", "C", 1L, 2L, "Deck",
                DeckField.KANJI, DeckField.MEANING,
                new GameOptions(null, null, 2, 15, null, null, null, 7L),
                List.of(new PlayerSeat(7L, "A", null, 1), new PlayerSeat(8L, "B", null, 2)), List.of());
        var card = new MemoryCard("c", 1, 0, DeckField.KANJI, "日");
        var session = new MemorySession(launch, new MemorySession.Config(2, "CLEAR", 15, null, false, 500, false),
                List.of(card), Map.of(), now);
        assertThat(session.findCard("c")).contains(card);
        assertThat(session.findCard(null)).isEmpty();
        assertThat(session.elapsedMs(now.plusSeconds(20))).isZero();
        session.addPlayer(new MemoryPlayer(new PlayerSeat(7L, "A", null, 1)));
        session.addPlayer(new MemoryPlayer(new PlayerSeat(8L, "B", null, 2)));
        assertThat(session.isMyTurn(7L)).isTrue();
        assertThat(session.nextTurnUserId()).isEqualTo(8L);
        session.setCurrentTurnUserId(8L);
        assertThat(session.nextTurnUserId()).isEqualTo(7L);
        session.setPlayStartedAt(now);
        session.startTurn(now);
        session.shiftDeadlines(Duration.ofSeconds(5));
        assertThat(session.getTurnDeadlineAt()).isEqualTo(now.plusSeconds(20));
        session.addPausedMs(-100);
        session.addPausedMs(2_000);
        assertThat(session.elapsedMs(now.plusSeconds(20))).isEqualTo(18_000);
        session.recordPairMistake(1);
        session.recordPairMistake(1);
        assertThat(session.getMistakesByPair()).containsEntry(1, 2);
        assertThat(session.isBoardCleared()).isFalse();
        session.incrementPairsMatched();
        assertThat(session.isBoardCleared()).isTrue();
    }
}
