package com.jlas.game.service.impl;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.flashcard.repository.FlashcardSetRepository;
import com.jlas.game.dto.GameDtos.ResultLine;
import com.jlas.game.dto.GameDtos.ResultSummary;
import com.jlas.game.entity.GameMatch;
import com.jlas.game.entity.GameMatchPlayer;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.repository.AirDefenseResultRepository;
import com.jlas.game.repository.GameMatchPlayerRepository;
import com.jlas.game.repository.GameMatchRepository;
import com.jlas.game.repository.MemoryMatchResultRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameMatchRecorderTest {
    @Mock GameMatchRepository matches;
    @Mock GameMatchPlayerRepository players;
    @Mock MemoryMatchResultRepository memory;
    @Mock AirDefenseResultRepository air;
    @Mock FlashcardSetRepository sets;
    @Mock UserRepository users;

    private GameMatchRecorder recorder() {
        return new GameMatchRecorder(matches, players, memory, air, sets, users, new ObjectMapper());
    }

    @Test void completionClampsScoresAndRecordsWinnerForfeitAndDisconnection() {
        var match = GameMatch.builder().matchId(3L).startedAt(LocalDateTime.now().minusHours(1)).build();
        var winner = mock(User.class);
        var loser = mock(User.class);
        when(winner.getId()).thenReturn(7L);
        when(loser.getId()).thenReturn(8L);
        var first = GameMatchPlayer.builder().user(winner).build();
        var second = GameMatchPlayer.builder().user(loser).build();
        when(matches.findById(3L)).thenReturn(Optional.of(match));
        when(players.findByMatchMatchId(3L)).thenReturn(List.of(first, second));
        when(users.getReferenceById(7L)).thenReturn(winner);
        var summary = new ResultSummary("s", GameType.MEMORY_MATCH, PlayMode.VERSUS, 7L, false,
                List.of(new ResultLine(7L, "A", 1, Long.MAX_VALUE, "", true),
                        new ResultLine(8L, "B", 2, -Long.MAX_VALUE, "", false)), 1L);
        recorder().finish(3L, summary, false, Set.of(8L), Set.of(8L));
        assertThat(match.getStatus()).isEqualTo("COMPLETED");
        assertThat(match.getWinnerUser()).isSameAs(winner);
        assertThat(first.getScore()).isEqualTo(Integer.MAX_VALUE);
        assertThat(first.getResult()).isEqualTo("WIN");
        assertThat(second.getScore()).isEqualTo(Integer.MIN_VALUE);
        assertThat(second.getResult()).isEqualTo("FORFEIT");
        assertThat(second.getDisconnected()).isTrue();
    }

    @Test void missingMatchAndNullIdDoNothing() {
        recorder().finish(null, null, true, Set.of(), Set.of());
        when(matches.findById(3L)).thenReturn(Optional.empty());
        recorder().finish(3L, null, true, Set.of(), Set.of());
        verifyNoInteractions(players);
    }
}
