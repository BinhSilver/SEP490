package com.jlas.moderation.service;

import com.jlas.moderation.model.ContentModerationLog;
import com.jlas.moderation.repository.ContentModerationLogRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShadowingModerationAdapterTest {
    private final ContentModerationService moderation = mock(ContentModerationService.class);
    private final OpenRouterVisionClient vision = mock(OpenRouterVisionClient.class);
    private final ModerationRateLimitService limits = mock(ModerationRateLimitService.class);
    private final ContentModerationLogRepository logs = mock(ContentModerationLogRepository.class);
    private final ShadowingModerationAdapter adapter = new ShadowingModerationAdapter(moderation, vision, limits, logs);

    @Test void persistLogReturnsTheSavedLogId() {
        var log = ContentModerationLog.builder().id(42L).build();
        when(moderation.persistLog("VIDEO", 1L, 7L, "AI", "text", null)).thenReturn(log);
        assertThat(adapter.persistLog("VIDEO", 1L, 7L, "AI", "text", null)).isEqualTo(42L);
    }

    @Test void enqueueLooksUpLogOnlyWhenIdGiven() {
        var log = ContentModerationLog.builder().id(42L).build();
        when(logs.findById(42L)).thenReturn(Optional.of(log));
        adapter.enqueueReview(42L, "VIDEO", 1L, 7L, "Title", "summary");
        verify(moderation).enqueueReview(log, "VIDEO", 1L, 7L, "Title", "summary");
        adapter.enqueueReview(null, "VIDEO", 2L, 7L, "Title", "summary");
        verify(moderation).enqueueReview(isNull(), any(), any(), any(), any(), any());
        verify(logs, never()).findById(null);
    }

    @Test void rateLimitsAndVisionFlagAreDelegated() {
        when(vision.isConfigured()).thenReturn(true);
        assertThat(adapter.isVisionConfigured()).isTrue();
        adapter.checkComment("u7");
        adapter.checkPublish("u7");
        verify(limits).checkComment("u7");
        verify(limits).checkPublish("u7");
    }
}
