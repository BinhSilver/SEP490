package com.jlas.flashcard.service;

import com.jlas.flashcard.dto.FlashcardDtos.DueReviewRequest;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.entity.FlashcardCardProgress;
import com.jlas.flashcard.entity.FlashcardCardProgress.FlashcardCardProgressId;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardCardProgressRepository;
import com.jlas.flashcard.repository.FlashcardReviewLogStore;
import com.jlas.flashcard.repository.FlashcardReviewLogStore.Entry;
import com.jlas.flashcard.repository.FlashcardReviewLogStore.Totals;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlashcardSrsServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    @Mock FlashcardCardProgressRepository progress;
    @Mock FlashcardReviewLogStore log;
    @Mock FlashcardStudyAccess access;
    FlashcardSrsService service;

    @BeforeEach
    void setUp() {
        service = new FlashcardSrsService(progress, log, access,
                Clock.fixed(Instant.parse("2026-12-03T09:00:00Z"), ZoneId.of("UTC")));
    }

    @Test
    void recordClampsQualityUpdatesScheduleAndLogsSource() {
        FlashcardCardProgress card = card();
        var schedule = service.record(card, 99, "UNKNOWN");
        assertThat(schedule.intervalDays()).isEqualTo(1);
        assertThat(card.getLastQuality()).isEqualTo((byte) 5);
        assertThat(card.getReviewCount()).isEqualTo(1);
        assertThat(card.getNextReviewAt()).isEqualTo(TODAY.plusDays(1).atStartOfDay());
        ArgumentCaptor<Entry> entry = ArgumentCaptor.forClass(Entry.class);
        verify(log).append(entry.capture());
        assertThat(entry.getValue().quality()).isEqualTo(5);
        assertThat(entry.getValue().source()).isEqualTo("STUDY");
        assertThat(entry.getValue().userId()).isEqualTo(7L);
    }

    @Test
    void markRememberedMakesCardMasteredWithAtLeastSixDayInterval() {
        FlashcardCardProgress card = card();
        service.mark(card, true);
        assertThat(card.getStatus()).isEqualTo("MASTERED");
        assertThat(card.getRepetitionCount()).isGreaterThanOrEqualTo(3);
        assertThat(card.getIntervalDays()).isEqualTo(6);
        assertThat(card.getNextReviewAt()).isEqualTo(TODAY.plusDays(6).atStartOfDay());
        verify(log).append(argThat(entry -> "MARK".equals(entry.source())));
    }

    @Test
    void markForgottenResetsRepetitionsAndSchedulesTomorrow() {
        FlashcardCardProgress card = card();
        card.setRepetitionCount(3);
        card.setIntervalDays(20);
        card.setStatus("MASTERED");
        service.mark(card, false);
        assertThat(card.getStatus()).isEqualTo("LEARNING");
        assertThat(card.getRepetitionCount()).isZero();
        assertThat(card.getIntervalDays()).isEqualTo(1);
    }

    @Test
    void dueRequiresLoginAndClampsPageSize() {
        assertStatus(HttpStatus.UNAUTHORIZED, () -> service.due(null, 10));
        when(progress.findDue(eq(7L), any(LocalDateTime.class), eq(PageRequest.of(0, 1))))
                .thenReturn(List.of());
        service.due(7L, 0);
        verify(progress).findDue(eq(7L), any(LocalDateTime.class), eq(PageRequest.of(0, 1)));
        service.due(7L, 9999);
        verify(progress).findDue(eq(7L), any(LocalDateTime.class), eq(PageRequest.of(0, FlashcardSrsService.MAX_DUE_LIMIT)));
    }

    @Test
    void dueReviewChecksRequestAndOwnershipBeforeSaving() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.reviewDue(new DueReviewRequest(), 7L));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.reviewDue(new DueReviewRequest(42L, 5), 7L));
        FlashcardCardProgress card = card();
        when(progress.findById(new FlashcardCardProgressId(7L, 42L))).thenReturn(Optional.of(card));
        var result = service.reviewDue(new DueReviewRequest(42L, 5), 7L);
        verify(access).studyable(3L, 7L);
        verify(progress).save(card);
        assertThat(result.getCardId()).isEqualTo(42L);
        assertThat(result.getIntervalDays()).isEqualTo(1);
    }

    @Test
    void statsCountDueForecastStreakAndScheduledRetention() {
        when(progress.countByStatus(7L)).thenReturn(List.<Object[]>of(new Object[] {"LEARNING", 2L}, new Object[] {"MASTERED", 3L}));
        when(progress.countDue(eq(7L), any(LocalDateTime.class))).thenReturn(4L);
        when(progress.findUpcomingDueTimes(eq(7L), any(), any()))
                .thenReturn(List.of(TODAY.atTime(18, 0), TODAY.plusDays(1).atStartOfDay()));
        when(log.dailyCounts(7L, TODAY.minusDays(364)))
                .thenReturn(Map.of(TODAY.minusDays(1), 2L, TODAY.minusDays(2), 1L));
        when(log.scheduledTotals(eq(7L), any(LocalDateTime.class))).thenReturn(new Totals(4, 3));
        var stats = service.stats(7L);
        assertThat(stats.getDueNow()).isEqualTo(4);
        assertThat(stats.getLearning()).isEqualTo(2);
        assertThat(stats.getMastered()).isEqualTo(3);
        assertThat(stats.getStreakDays()).isEqualTo(2);
        assertThat(stats.getRetention30d()).isEqualTo(75.0);
        assertThat(stats.getForecast()).hasSize(7);
        assertThat(stats.getForecast().getFirst().getCount()).isEqualTo(5);
    }

    private static FlashcardCardProgress card() {
        FlashcardSet set = FlashcardSet.builder().id(3L).title("Deck").build();
        FlashcardCard card = FlashcardCard.builder().id(42L).set(set).front("日本").meaning("Japan").build();
        return FlashcardCardProgress.builder().id(new FlashcardCardProgressId(7L, 42L)).card(card).build();
    }

    private static void assertStatus(HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode()).isEqualTo(status));
    }
}
