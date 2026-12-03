package com.jlas.mission.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.dto.KanaChallengeDtos.Attempt;
import com.jlas.mission.repository.KanaChallengeRepository;
import com.jlas.mission.repository.KanaChallengeRepository.Board;
import com.jlas.mission.repository.KanaChallengeRepository.Challenge;
import com.jlas.mission.util.KanaPuzzle.Cell;
import com.jlas.mission.util.MultiWordPuzzleGenerator.Entry;
import com.jlas.mission.util.MultiWordPuzzleGenerator.Puzzle;
import com.jlas.mission.util.MultiWordPuzzleGenerator.Solution;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KanaDemoServiceTest {
    private static final long USER = 7L;
    private static final Instant NOW = Instant.parse("2026-12-02T18:00:00Z");
    private static final LocalDate WEEK = LocalDate.of(2026, 11, 30);

    @Mock KanaChallengeService normal;
    @Mock KanaChallengeRepository repository;
    @Mock JdbcTemplate jdbc;
    @Mock UserZoneService zones;
    KanaDemoService service;
    ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new KanaDemoService(normal, repository, jdbc,
                new MissionClock(Clock.fixed(NOW, ZoneId.of("UTC"))), zones, json);
    }

    private Board board() throws Exception {
        var words = List.of(new Entry(1, "one", "あい", "first", "N5", List.of("あ", "い")),
                new Entry(2, "two", "うえ", "second", "N5", List.of("う", "え")));
        var puzzle = new Puzzle(2, 4, List.of(new Cell(0, 0, 0, "あ"), new Cell(1, 0, 1, "い")), words,
                List.of(new Solution(1, List.of(0, 1)), new Solution(2, List.of(2, 3))), false);
        return new Board(3, WEEK, "N5", json.writeValueAsString(puzzle));
    }

    private Challenge challenge(Board board, KanaChallengeService.Progress progress, Instant completed) throws Exception {
        return new Challenge(11, USER, board, json.writeValueAsString(progress), NOW.minusSeconds(20), completed,
                completed == null ? null : 20);
    }

    @Test
    void hintReadyBackdatesCooldownUsingPlayedTime() throws Exception {
        Board board = board();
        var progress = new KanaChallengeService.Progress(List.of(), List.of(), 8_000L, null, 7_000L);
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board, progress, null)));

        service.hintReady(USER, 11L);

        ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
        verify(repository).saveProgress(eq(11L), saved.capture());
        var updated = json.readValue(saved.getValue(), KanaChallengeService.Progress.class);
        assertThat(updated.hintActiveMs()).isEqualTo(-22_000L);
        assertThat(updated.solvedWordIds()).isEmpty();
    }

    @Test
    void solveSubmitsOnlyUnsolvedWordOrAllRemainingWords() throws Exception {
        Board board = board();
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board,
                new KanaChallengeService.Progress(List.of(1L)), null)));

        assertThat(service.solve(USER, 11L, false)).isEqualTo(1);

        verify(normal).submit(USER, new Attempt(11L, List.of(2, 3)));
        verify(normal, times(1)).submit(anyLong(), any());
    }

    @Test
    void solveAllSubmitsEveryRemainingPath() throws Exception {
        Board board = board();
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board,
                new KanaChallengeService.Progress(List.of()), null)));

        assertThat(service.solve(USER, 11L, true)).isEqualTo(2);

        verify(normal).submit(USER, new Attempt(11L, List.of(0, 1)));
        verify(normal).submit(USER, new Attempt(11L, List.of(2, 3)));
    }

    @Test
    void addPlayTimePreservesProgressAndIgnoresCompletedBoard() throws Exception {
        Board board = board();
        var progress = new KanaChallengeService.Progress(List.of(1L), List.of(), 2_000L, null, 1_000L);
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board, progress, null)),
                Optional.of(challenge(board, progress, NOW)));

        service.addPlayTime(USER, 11L, 5);
        service.addPlayTime(USER, 11L, 5);

        ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
        verify(repository).saveProgress(eq(11L), saved.capture());
        assertThat(json.readValue(saved.getValue(), KanaChallengeService.Progress.class).activeMs()).isEqualTo(7_000L);
    }

    @Test
    void restartDeletesOnlyOwnersChallenge() throws Exception {
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board(),
                new KanaChallengeService.Progress(List.of()), null)));

        service.restart(USER, 11L);

        verify(jdbc).update("DELETE FROM daily_kana_challenge WHERE id = ? AND user_id = ?", 11L, USER);
    }

    @Test
    void missingOrForeignChallengeReturnsExpiredError() {
        when(repository.findById(USER, 11L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.restart(USER, 11L)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.KANA_CHALLENGE_EXPIRED));
        verifyNoInteractions(jdbc);
    }

    @Test
    void demoPlayersNeedAnExistingBoardAndClearUsesReservedDomain() {
        when(zones.zoneOf(USER)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(repository.findBoard(WEEK, "N5")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addDemoPlayers(USER, " n5 "))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.KANA_CHALLENGE_UNAVAILABLE));
        when(jdbc.update("DELETE FROM users WHERE email LIKE 'kana.demo%@jlas-demo.invalid'"))
                .thenReturn(12);
        assertThat(service.clearDemoPlayers()).isEqualTo(12);
    }

    @Test
    void addDemoPlayersCreatesTenFinishersAndTwoActivePlayers() throws Exception {
        Board board = board();
        when(zones.zoneOf(USER)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(repository.findBoard(WEEK, "N5")).thenReturn(Optional.of(board));
        AtomicLong nextId = new AtomicLong(100);
        when(jdbc.queryForObject(anyString(), eq(Long.class), anyString()))
                .thenAnswer(invocation -> nextId.getAndIncrement());
        java.util.Map<Long, Integer> lookups = new java.util.HashMap<>();
        when(repository.find(anyLong(), eq(3L))).thenAnswer(invocation -> {
            long demoUser = invocation.getArgument(0);
            int count = lookups.merge(demoUser, 1, Integer::sum);
            return count == 1 ? Optional.empty()
                    : Optional.of(new Challenge(1000 + demoUser, demoUser, board, "{}", NOW, null, null));
        });

        assertThat(service.addDemoPlayers(USER, " n5 ")).isEqualTo(12);

        var saved = ArgumentCaptor.forClass(String.class);
        verify(repository, times(12)).create(anyLong(), eq(board), any(), saved.capture(), any());
        assertThat(saved.getAllValues()).hasSize(12);
        assertThat(json.readValue(saved.getAllValues().get(0), KanaChallengeService.Progress.class).solvedWordIds())
                .containsExactly(1L, 2L);
        verify(repository, times(10)).complete(anyLong(), any(), anyInt());
    }
}
