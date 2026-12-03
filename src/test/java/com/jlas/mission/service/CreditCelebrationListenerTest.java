package com.jlas.mission.service;

import com.jlas.common.event.CreditEarned;
import com.jlas.mission.repository.RewardCelebrationRepository;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThat;

class CreditCelebrationListenerTest {
    private final RewardCelebrationRepository celebrations = mock(RewardCelebrationRepository.class);
    private final CreditCelebrationListener listener = new CreditCelebrationListener(celebrations);

    @Test
    void ignoresZeroAndRewardsWithOwnCelebrations() {
        listener.onCreditEarned(new CreditEarned(7L, 0, "STUDY_REWARD", "LESSON", 1L, null, 10));
        listener.onCreditEarned(new CreditEarned(7L, 5, "DAILY_GOAL_REWARD", "GOAL", 1L, null, 10));
        listener.onCreditEarned(new CreditEarned(7L, 5, "STUDY_REWARD", "USER_MISSION", 1L, null, 10));
        verifyNoInteractions(celebrations);
    }

    @Test
    void storesStableReferenceAndTruncatesLongNote() {
        listener.onCreditEarned(new CreditEarned(7L, 5, "STUDY_REWARD", "LESSON", 9L, "x".repeat(200), 50));
        var title = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(celebrations).add(eq(7L), eq("credit:STUDY_REWARD:LESSON:9"), eq("CREDIT_EARNED"),
                title.capture(), eq(5), isNull());
        assertThat(title.getValue()).hasSize(160).isEqualTo("x".repeat(160));
    }

    @Test
    void missingReferenceUsesUniqueKeyAndRepositoryFailureDoesNotEscape() {
        doThrow(new IllegalStateException("offline")).when(celebrations)
                .add(eq(7L), anyString(), eq("CREDIT_EARNED"), anyString(), eq(5), isNull());
        listener.onCreditEarned(new CreditEarned(7L, 5, "ADMIN_GRANT", null, null, null, 50));
        verify(celebrations).add(eq(7L), startsWith("credit:ADMIN_GRANT:"), eq("CREDIT_EARNED"),
                anyString(), eq(5), isNull());
    }
}
