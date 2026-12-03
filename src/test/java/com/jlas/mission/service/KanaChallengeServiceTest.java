package com.jlas.mission.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.service.AvatarFrameService;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.dto.KanaChallengeDtos.Attempt;
import com.jlas.mission.repository.KanaChallengeRepository;
import com.jlas.mission.repository.KanaChallengeRepository.Board;
import com.jlas.mission.repository.KanaChallengeRepository.Challenge;
import com.jlas.mission.repository.KanaChallengeRepository.RankRow;
import com.jlas.mission.repository.KanaChallengeRepository.Word;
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
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KanaChallengeServiceTest {
    private static final long USER = 7L;
    private static final Instant NOW = Instant.parse("2026-12-02T18:00:00Z");
    private static final LocalDate WEEK = LocalDate.of(2026, 11, 30);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Mock KanaChallengeRepository repository;
    @Mock UserZoneService zones;
    @Mock AvatarFrameService frames;
    ObjectMapper json = new ObjectMapper();
    KanaChallengeService service;

    @BeforeEach
    void setUp() {
        service = new KanaChallengeService(repository, zones,
                new MissionClock(Clock.fixed(NOW, ZoneId.of("UTC"))), json, frames);
        lenient().when(zones.zoneOf(USER)).thenReturn(ZONE);
    }

    private Board board() throws Exception {
        var words = List.of(new Entry(1, "one", "あい", "first", "N5", List.of("あ", "い")),
                new Entry(2, "two", "うえ", "second", "N5", List.of("う", "え")));
        var cells = List.of(new Cell(0, 0, 0, "あ"), new Cell(1, 0, 1, "い"),
                new Cell(2, 1, 0, "う"), new Cell(3, 1, 1, "え"));
        return new Board(3, WEEK, "N5", json.writeValueAsString(new Puzzle(2, 4, cells, words,
                List.of(new Solution(1, List.of(0, 1)), new Solution(2, List.of(2, 3))), false)));
    }

    private Challenge challenge(Board board, KanaChallengeService.Progress progress) throws Exception {
        return new Challenge(11, USER, board, json.writeValueAsString(progress), NOW.minusSeconds(60), null, null);
    }

    @Test
    void weekStartsMondayAcrossBoundary() {
        assertThat(KanaChallengeService.weekOf(LocalDate.of(2026, 12, 6))).isEqualTo(WEEK);
        assertThat(KanaChallengeService.weekOf(LocalDate.of(2026, 12, 7))).isEqualTo(WEEK.plusWeeks(1));
    }

    @Test
    void todayHidesKanaUntilStartedAndResolvesDefaultLevel() throws Exception {
        Board board = board();
        when(repository.levelFor(USER)).thenReturn(Optional.of("N5"));
        when(repository.findBoard(WEEK, "N5")).thenReturn(Optional.of(board));
        when(repository.find(USER, board.id())).thenReturn(Optional.of(challenge(board,
                new KanaChallengeService.Progress(List.of()))));

        var today = service.today(USER, null);

        assertThat(today.defaultLevel()).isEqualTo("N5");
        assertThat(today.running()).isFalse();
        assertThat(today.cells()).extracting(Cell::kana).containsOnly("?");
        assertThat(today.words()).allSatisfy(word -> assertThat(word.reading()).isNull());
        verify(repository).lockUser(USER);
        verify(repository, never()).create(anyLong(), any(), any(), anyString(), any());
    }

    @Test
    void firstLearnerCreatesSharedBoardAndUnstartedProgress() throws Exception {
        AtomicReference<String> puzzleJson = new AtomicReference<>();
        AtomicReference<String> progressJson = new AtomicReference<>();
        List<Word> words = List.of(
                new Word(1, "one", "あいうえ", "first", "N5"),
                new Word(2, "two", "かきくけ", "second", "N5"),
                new Word(3, "three", "さしすせ", "third", "N5"),
                new Word(4, "four", "たちつて", "fourth", "N5"),
                new Word(5, "five", "なにぬね", "fifth", "N5"),
                new Word(6, "six", "はひふへ", "sixth", "N5"),
                new Word(7, "seven", "まみむめ", "seventh", "N5"),
                new Word(8, "eight", "やゆよわ", "eighth", "N5"));
        when(repository.words("N5")).thenReturn(words);
        doAnswer(invocation -> { puzzleJson.set(invocation.getArgument(2)); return null; })
                .when(repository).createBoard(eq(WEEK), eq("N5"), anyString(), eq(NOW));
        when(repository.findBoardForUpdate(WEEK, "N5"))
                .thenAnswer(invocation -> Optional.of(new Board(3, WEEK, "N5", puzzleJson.get())));
        when(repository.find(USER, 3L)).thenAnswer(invocation -> progressJson.get() == null
                ? Optional.empty()
                : Optional.of(new Challenge(11, USER, new Board(3, WEEK, "N5", puzzleJson.get()),
                        progressJson.get(), NOW, null, null)));
        doAnswer(invocation -> { progressJson.set(invocation.getArgument(3)); return null; })
                .when(repository).create(eq(USER), any(Board.class), any(Word.class), anyString(), eq(NOW));

        var today = service.today(USER, "n5");

        assertThat(today.words()).hasSizeGreaterThanOrEqualTo(8);
        assertThat(today.running()).isFalse();
        assertThat(json.readValue(progressJson.get(), KanaChallengeService.Progress.class).solvedWordIds()).isEmpty();
        verify(repository).create(eq(USER), any(Board.class), any(Word.class), anyString(), eq(NOW));
    }

    @Test
    void startResumesPausedBoardAndExposesKana() throws Exception {
        Board board = board();
        Challenge paused = challenge(board, new KanaChallengeService.Progress(List.of()));
        AtomicReference<String> saved = new AtomicReference<>(paused.solutionJson());
        when(repository.findById(USER, 11L)).thenAnswer(invocation -> Optional.of(new Challenge(11, USER, board,
                saved.get(), paused.startedAt(), null, null)));
        doAnswer(invocation -> { saved.set(invocation.getArgument(1)); return null; })
                .when(repository).saveProgress(eq(11L), anyString());

        var started = service.start(USER, 11L);

        assertThat(started.running()).isTrue();
        assertThat(started.cells()).extracting(Cell::kana).contains("あ", "い");
        assertThat(json.readValue(saved.get(), KanaChallengeService.Progress.class).resumedAt())
                .isEqualTo(NOW.toEpochMilli());
    }

    @Test
    void pauseSavesElapsedTimeAndMissingBoardIsHarmless() throws Exception {
        Board board = board();
        var running = new KanaChallengeService.Progress(List.of(), List.of(), 2_000L,
                NOW.minusSeconds(5).toEpochMilli(), null);
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board, running)), Optional.empty());

        service.pause(USER, 11L);
        service.pause(USER, 11L);

        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(repository).saveProgress(eq(11L), captor.capture());
        var paused = json.readValue(captor.getValue(), KanaChallengeService.Progress.class);
        assertThat(paused.activeMs()).isEqualTo(7_000L);
        assertThat(paused.running()).isFalse();
    }

    @Test
    void submitAcceptsReversePathAndCompletesWithPlayedSeconds() throws Exception {
        Board board = board();
        Challenge initial = challenge(board, new KanaChallengeService.Progress(List.of(1L), List.of(),
                8_000L, NOW.minusSeconds(4).toEpochMilli(), null));
        AtomicReference<String> saved = new AtomicReference<>(initial.solutionJson());
        AtomicReference<Instant> completed = new AtomicReference<>();
        when(repository.findById(USER, 11L)).thenAnswer(invocation -> Optional.of(new Challenge(11, USER, board,
                saved.get(), initial.startedAt(), completed.get(), completed.get() == null ? null : 12)));
        doAnswer(invocation -> { saved.set(invocation.getArgument(1)); return null; })
                .when(repository).saveProgress(eq(11L), anyString());
        doAnswer(invocation -> { completed.set(invocation.getArgument(1)); return null; })
                .when(repository).complete(eq(11L), any(), eq(12));

        var result = service.submit(USER, new Attempt(11L, List.of(3, 2)));

        assertThat(result.correct()).isTrue();
        assertThat(result.challenge().completed()).isTrue();
        assertThat(result.challenge().solvedWordIds()).containsExactly(1L, 2L);
        verify(repository).complete(11L, NOW, 12);
    }

    @Test
    void wrongPathDoesNotSaveProgressAndOwnershipIsEnforced() throws Exception {
        Board board = board();
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board,
                new KanaChallengeService.Progress(List.of()))));

        assertThat(service.submit(USER, new Attempt(11L, List.of(0, 2))).correct()).isFalse();
        verify(repository, never()).saveProgress(anyLong(), anyString());
        when(repository.findById(USER, 12L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.start(USER, 12L)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.KANA_CHALLENGE_EXPIRED));
    }

    @Test
    void hintRequiresThirtyPlayedSecondsAndRejectsAlreadyVisibleSlot() throws Exception {
        Board board = board();
        var progress = new KanaChallengeService.Progress(List.of(), List.of(), 29_999L, null, null);
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(board, progress)));

        assertThatThrownBy(() -> service.hint(USER, 11L, 1, 0)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.KANA_HINT_NOT_READY));
        verify(repository, never()).saveHint(anyLong(), anyString());
    }

    @Test
    void hintRevealsPickedKanaAndStoresCooldownProgress() throws Exception {
        Board board = board();
        Challenge initial = challenge(board, new KanaChallengeService.Progress(List.of(), List.of(), 30_000L,
                null, null));
        AtomicReference<String> saved = new AtomicReference<>(initial.solutionJson());
        when(repository.findById(USER, 11L)).thenAnswer(invocation -> Optional.of(new Challenge(11, USER, board,
                saved.get(), initial.startedAt(), null, null)));
        doAnswer(invocation -> { saved.set(invocation.getArgument(1)); return null; })
                .when(repository).saveHint(eq(11L), anyString());

        var hinted = service.hint(USER, 11L, 1L, 1);

        assertThat(hinted.hints()).singleElement().satisfies(hint -> {
            assertThat(hint.wordId()).isEqualTo(1L);
            assertThat(hint.index()).isEqualTo(1);
            assertThat(hint.kana()).isEqualTo("い");
        });
        var stored = json.readValue(saved.get(), KanaChallengeService.Progress.class);
        assertThat(stored.reveals()).containsExactly(new KanaChallengeService.Reveal(1L, 1));
        assertThat(stored.hintActiveMs()).isEqualTo(30_000L);
        verify(repository).saveHint(eq(11L), anyString());
    }

    @Test
    void oldWeekChallengeIsExpiredEvenWhenOwned() throws Exception {
        Board old = new Board(3, WEEK.minusWeeks(1), "N5", board().puzzleJson());
        when(repository.findById(USER, 11L)).thenReturn(Optional.of(challenge(old,
                new KanaChallengeService.Progress(List.of()))));

        assertThatThrownBy(() -> service.start(USER, 11L)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.KANA_CHALLENGE_EXPIRED));
        verify(repository, never()).saveProgress(anyLong(), anyString());
    }

    @Test
    void leaderboardRanksFinishersAndIdentifiesViewer() throws Exception {
        Board board = board();
        when(repository.findBoard(WEEK, "N5")).thenReturn(Optional.of(board));
        when(repository.topFinishers(3, 5)).thenReturn(List.of(
                new RankRow(8, "Rival", null, 20, NOW), new RankRow(USER, "Me", null, 30, NOW)));
        when(frames.styles(List.of(8L, USER))).thenReturn(java.util.Map.of());
        when(repository.finisherCount(3)).thenReturn(2);

        var leaderboard = service.leaderboard(USER, "N5");

        assertThat(leaderboard.finishers()).isEqualTo(2);
        assertThat(leaderboard.top()).extracting(rank -> rank.rank()).containsExactly(1, 2);
        assertThat(leaderboard.me()).isSameAs(leaderboard.top().get(1));
        assertThat(leaderboard.me().elapsedSeconds()).isEqualTo(30);
    }

    @Test
    void leaderboardWithoutBoardIsEmptyAndInvalidLevelFails() {
        assertThat(service.leaderboard(USER, "n5").top()).isEmpty();
        assertThatThrownBy(() -> service.leaderboard(USER, "N6"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.KANA_CHALLENGE_LEVEL_INVALID));
    }
}
