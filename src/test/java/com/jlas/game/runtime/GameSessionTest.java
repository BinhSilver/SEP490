package com.jlas.game.runtime;

import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.enums.SessionStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameSessionTest {
    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private static final GameWord WORD = new GameWord(1L, "日", "ngày", "日", "にち", "ngày", "nhật");

    private static GameSession session(PlayMode mode) {
        var launch = new LaunchRequest("s1", mode, "room", "C", 9L, 2L, "Deck", DeckField.KANJI, DeckField.MEANING,
                null, List.of(new PlayerSeat(7L, "A", null, 1), new PlayerSeat(8L, "B", null, 2)), List.of(WORD));
        return new GameSession(GameType.MEMORY_MATCH, launch, NOW) { };
    }

    @Test void exposesLaunchDataAndFindsSeatsByUser() {
        var session = session(PlayMode.VERSUS);
        assertThat(session.isVersus()).isTrue();
        assertThat(session(PlayMode.SOLO).isVersus()).isFalse();
        assertThat(session.getStatus()).isEqualTo(SessionStatus.RUNNING);
        assertThat(session.getLastActivityAt()).isEqualTo(NOW);
        assertThat(session.userIds()).containsExactly(7L, 8L);
        assertThat(session.isParticipant(8L)).isTrue();
        assertThat(session.isParticipant(99L)).isFalse();
        assertThat(session.seatOf(8L)).get().extracting(PlayerSeat::slot).isEqualTo(2);
        assertThat(session.seatOf(99L)).isEmpty();
    }

    @Test void onlineToggleReportsOnlyRealChanges() {
        var session = session(PlayMode.VERSUS);
        assertThat(session.isOnline(7L)).isTrue();
        assertThat(session.setOnline(7L, true)).isFalse();
        assertThat(session.setOnline(7L, false)).isTrue();
        assertThat(session.setOnline(7L, false)).isFalse();
        assertThat(session.isOnline(7L)).isFalse();
        assertThat(session.setOnline(7L, true)).isTrue();
        assertThat(session.isOnline(7L)).isTrue();
    }

    @Test void useWordsSwitchesFieldsAndKeepsAnImmutableCopy() {
        var session = session(PlayMode.SOLO);
        var replacement = new ArrayList<>(List.of(WORD));
        session.useWords(DeckField.HIRAGANA, DeckField.KANJI, replacement);
        replacement.clear();
        assertThat(session.getQuestionField()).isEqualTo(DeckField.HIRAGANA);
        assertThat(session.getAnswerField()).isEqualTo(DeckField.KANJI);
        assertThat(session.getWords()).containsExactly(WORD);
        assertThatThrownBy(() -> session.getWords().add(WORD)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test void withLockReturnsValueAndReleasesLockAfterFailure() {
        var session = session(PlayMode.SOLO);
        assertThatThrownBy(() -> session.withLock((Runnable) () -> { throw new IllegalStateException("boom"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(session.withLock(() -> 42)).isEqualTo(42);
        session.touch(NOW.plusSeconds(5));
        assertThat(session.getLastActivityAt()).isEqualTo(NOW.plusSeconds(5));
    }
}
