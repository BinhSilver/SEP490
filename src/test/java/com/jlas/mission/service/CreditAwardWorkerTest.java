package com.jlas.mission.service;

import com.jlas.mission.repository.PendingCreditAwardRepository;
import com.jlas.mission.repository.PendingCreditAwardRepository.PendingAward;
import com.jlas.mission.repository.RewardCelebrationRepository;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class CreditAwardWorkerTest {
    private final PendingCreditAwardRepository awards = mock(PendingCreditAwardRepository.class);
    private final RewardCelebrationRepository celebrations = mock(RewardCelebrationRepository.class);
    private final UserCreditService credits = mock(UserCreditService.class);
    private final CreditAwardWorker worker = new CreditAwardWorker(awards, celebrations, credits);

    private PendingAward award(boolean completed, String kind) {
        return new PendingAward(3L, 7L, 10, "STUDY_REWARD", "LESSON", 9L, "study",
                kind, "Lesson complete", null, 0, completed);
    }

    @Test
    void missingAndCompletedAwardsAreIdempotent() {
        when(awards.lock(3L)).thenReturn(Optional.empty(), Optional.of(award(true, "STUDY")));
        worker.apply(3L);
        worker.apply(3L);
        verifyNoInteractions(credits, celebrations);
        verify(awards, never()).markCompleted(any());
    }

    @Test
    void appliesCreditBeforeMarkingCompleteAndCelebratesGrantedAmount() {
        when(awards.lock(3L)).thenReturn(Optional.of(award(false, "STUDY")));
        when(credits.earn(7L, 10, CreditReason.STUDY_REWARD, "LESSON", 9L, "study"))
                .thenReturn(new UserCreditService.CreditResult(true, 45, 6));
        worker.apply(3L);
        var order = inOrder(credits, awards, celebrations);
        order.verify(credits).earn(7L, 10, CreditReason.STUDY_REWARD, "LESSON", 9L, "study");
        order.verify(awards).markCompleted(3L);
        order.verify(celebrations).add(7L, "award:3", "STUDY", "Lesson complete", 6, null);
    }

    @Test
    void cappedCreditHasNoCelebrationAndDemoFailureKeepsAwardPending() {
        when(awards.lock(3L)).thenReturn(Optional.of(award(false, "STUDY")));
        worker.simulateFailure(true);
        assertThat(worker.simulateFailure()).isTrue();
        assertThatThrownBy(() -> worker.apply(3L)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(credits, celebrations);
        verify(awards, never()).markCompleted(any());
        worker.simulateFailure(false);
        when(credits.earn(any(), anyInt(), any(), any(), any(), any()))
                .thenReturn(new UserCreditService.CreditResult(true, 45, 0));
        worker.apply(3L);
        verify(awards).markCompleted(3L);
        verifyNoInteractions(celebrations);
    }

    @Test
    void recordsFailureForRetry() {
        worker.recordFailure(3L, "offline");
        verify(awards).markFailed(3L, "offline");
    }
}
