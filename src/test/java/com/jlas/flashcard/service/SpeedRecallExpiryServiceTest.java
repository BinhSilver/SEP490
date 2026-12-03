package com.jlas.flashcard.service;

import com.jlas.flashcard.repository.FlashcardSpeedRecallSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.*;

class SpeedRecallExpiryServiceTest {
    private final FlashcardSpeedRecallSessionRepository sessions = mock(FlashcardSpeedRecallSessionRepository.class);
    private final SpeedRecallService service = mock(SpeedRecallService.class);
    private final SpeedRecallClock clock = mock(SpeedRecallClock.class);
    private final SpeedRecallExpiryService expiry = new SpeedRecallExpiryService(sessions, service, clock);

    @Test
    void expiresOnePageAtClockTime() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 3, 12, 0);
        when(clock.now()).thenReturn(now);
        when(sessions.expiredIds(now, PageRequest.of(0, 100))).thenReturn(List.of(2L, 3L));
        expiry.expire();
        verify(service).expire(2L);
        verify(service).expire(3L);
    }

    @Test
    void databaseOutageDoesNotEscapeScheduledJob() {
        when(clock.now()).thenReturn(LocalDateTime.of(2026, 12, 3, 12, 0));
        when(sessions.expiredIds(any(), any())).thenThrow(new DataAccessResourceFailureException("offline"));
        expiry.expire();
        verifyNoInteractions(service);
    }
}
