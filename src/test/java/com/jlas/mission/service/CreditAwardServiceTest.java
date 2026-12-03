package com.jlas.mission.service;

import com.jlas.mission.repository.PendingCreditAwardRepository;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreditAwardServiceTest {
    @Mock PendingCreditAwardRepository awards;
    @Mock CreditAwardWorker worker;
    @InjectMocks CreditAwardService service;

    @Test
    void enqueueIgnoresZeroAndNegativeAwards() {
        service.enqueue(7L, 0, CreditReason.DAILY_GOAL_REWARD, "DAILY_GOAL", 1L, "note", null, null, null);
        service.enqueue(7L, -1, CreditReason.DAILY_GOAL_REWARD, "DAILY_GOAL", 1L, "note", null, null, null);
        verifyNoInteractions(awards, worker);
    }

    @Test
    void enqueuePersistsPositiveAwardWithReferenceAndCelebration() {
        service.enqueue(7L, 20, CreditReason.DAILY_GOAL_REWARD, "DAILY_GOAL", 42L, "note", "GOAL", "title", 3);
        verify(awards).enqueue(7L, 20, "DAILY_GOAL_REWARD", "DAILY_GOAL", 42L, "note", "GOAL", "title", 3);
    }

    @Test
    void applyOpenAwardsContinuesAfterFailureAndRecordsIt() {
        when(awards.findOpenIdsForUser(7L)).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("ledger unavailable")).when(worker).apply(1L);
        service.applyOpenAwards(7L);
        verify(worker).recordFailure(1L, "IllegalStateException: ledger unavailable");
        verify(worker).apply(2L);
    }

    @Test
    void failureRecordingFailureDoesNotPreventNextAward() {
        when(awards.findDueIds(100)).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("ledger")).when(worker).apply(1L);
        doThrow(new IllegalStateException("record")).when(worker).recordFailure(eq(1L), anyString());
        service.retryDueAwards();
        verify(worker).apply(2L);
    }

    @Test
    void openAwardsReturnsRepositoryCount() {
        when(awards.countOpen(7L)).thenReturn(3);
        assertThat(service.openAwards(7L)).isEqualTo(3);
    }
}
