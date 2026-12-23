package com.jlas.moderation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.moderation.repository.ContentModerationLogRepository;
import com.jlas.moderation.repository.ModerationReviewQueueRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** [JLAS2-37] Bài Cộng đồng chỉ có chữ: vài chữ kana không đủ để bỏ qua AI xét chủ đề tiếng Nhật. */
class ContentModerationTopicTest {

    private final OpenRouterVisionClient ai = mock(OpenRouterVisionClient.class);
    private final ContentModerationService moderation = new ContentModerationService(
            mock(ContentModerationLogRepository.class), mock(ModerationReviewQueueRepository.class),
            new ObjectMapper(), ai, mock(DenylistService.class));

    {
        ReflectionTestUtils.setField(moderation, "enabled", true);
        when(ai.isConfigured()).thenReturn(true);
    }

    @Test
    void mostlyJapaneseNeedsKanaAndAtLeastHalfJapaneseLetters() {
        assertThat(ContentModerationService.mostlyJapanese("今日は日本語を勉強しました！")).isTrue();
        assertThat(ContentModerationService.mostlyJapanese("コーヒーが好きです")).isTrue();
        assertThat(ContentModerationService.mostlyJapanese("あい bán giày giá rẻ, inbox mình nhé")).isFalse();
        assertThat(ContentModerationService.mostlyJapanese("今天天气很好")).isFalse();   // chữ Hán thuần, không kana
        assertThat(ContentModerationService.mostlyJapanese("hihi 😀")).isFalse();
    }

    @Test
    void spamWithAFewKanaIsSentToAiAndBlockedWhenOffTopic() throws Exception {
        when(ai.analyzeText(anyString(), anyString()))
                .thenReturn("{\"related\":\"no\",\"reason\":\"Bài quảng cáo bán giày.\"}");

        var result = moderation.scanJapaneseTopic("あい bán giày giá rẻ, inbox mình nhé", List.of());

        assertThat(result.isBlocked()).isTrue();
        assertThat(result.getSummary()).isEqualTo("Bài quảng cáo bán giày.");
    }

    @Test
    void japanesePostPassesWithoutCallingAi() throws Exception {
        var result = moderation.scanJapaneseTopic("今日は日本語を勉強しました。難しいけど楽しいです。", List.of());

        assertThat(result.isSafe()).isTrue();
        verify(ai, never()).analyzeText(anyString(), anyString());
    }
}
