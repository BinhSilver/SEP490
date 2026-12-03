package com.jlas.mission.service;

import com.jlas.common.event.LearningEvent;
import com.jlas.common.event.LearningEventType;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.mockito.Mockito.*;

class LearningEventListenerTest {
    private final LearningEventProcessor processor = mock(LearningEventProcessor.class);
    private final CreditAwardService awards = mock(CreditAwardService.class);
    private final LearningEventListener listener = new LearningEventListener(processor, awards);
    private final LearningEvent event = new LearningEvent("lesson:7", LearningEventType.LESSON_COMPLETED,
            7L, 9L, 10, 3, Instant.parse("2026-12-03T00:00:00Z"));

    @Test
    void appliesQueuedAwardsAfterProcessing() {
        listener.onLearningEvent(event);
        var order = inOrder(processor, awards);
        order.verify(processor).process(event);
        order.verify(awards).applyOpenAwards(7L);
    }

    @Test
    void processorFailureDoesNotEscapeOrApplyAwards() {
        doThrow(new IllegalStateException("failed")).when(processor).process(event);
        listener.onLearningEvent(event);
        verifyNoInteractions(awards);
    }
}
