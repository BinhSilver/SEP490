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

/**
 * [JLAS2-37] AI xét chủ đề tiếng Nhật của bài Cộng đồng: vài chữ kana không đủ để bỏ qua AI; AI phân vân (hoặc lỗi)
 * thì bài chỉ đạt khi có dấu hiệu tiếng Nhật.
 */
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

    private static final String PORTRAIT = "Ảnh 1: Chân dung một chàng trai mặc áo polo, nền xám"
            + ContentModerationService.mediaJapaneseNote("unsure");

    @Test
    void unsureChitChatWithAPortraitIsBlocked() throws Exception {
        when(ai.analyzeText(anyString(), anyString()))
                .thenReturn("{\"related\":\"unsure\",\"reason\":\"Chưa rõ có liên quan Nhật Bản.\"}");

        var result = moderation.scanJapaneseTopic("noel nam nao chung minh co nhau", List.of(PORTRAIT));

        assertThat(result.isBlocked()).isTrue();
        assertThat(result.getCategories()).containsExactly("OFF_TOPIC");
        assertThat(result.getSummary()).isEqualTo(ContentModerationService.NO_JAPANESE_SIGNAL);
    }

    @Test
    void unsurePostThatMentionsJapanesePasses() throws Exception {
        when(ai.analyzeText(anyString(), anyString())).thenReturn("{\"related\":\"unsure\",\"reason\":\"Chưa rõ.\"}");

        assertThat(moderation.scanJapaneseTopic("Mình vừa đỗ N3 rồi mọi người ơi!!", List.of(PORTRAIT)).isSafe()).isTrue();
        assertThat(moderation.scanJapaneseTopic("mn oi hoc tu vung sao cho nho lau", List.of()).isSafe()).isTrue();
    }

    @Test
    void unsurePostWithAJapaneseImagePasses() throws Exception {
        when(ai.analyzeText(anyString(), anyString())).thenReturn("{\"related\":\"unsure\",\"reason\":\"Chưa rõ.\"}");
        String jlptPage = "Ảnh 1: Trang đề thi có câu hỏi" + ContentModerationService.mediaJapaneseNote("yes");

        assertThat(moderation.scanJapaneseTopic("cho mình hỏi câu này với ạ", List.of(jlptPage)).isSafe()).isTrue();
    }

    @Test
    void aiYesPassesWithoutAJapaneseSignal() throws Exception {
        when(ai.analyzeText(anyString(), anyString())).thenReturn("{\"related\":\"yes\",\"reason\":\"Hỏi nhóm học.\"}");

        assertThat(moderation.scanJapaneseTopic("Có ai muốn lập nhóm học cùng không?", List.of()).isSafe()).isTrue();
    }

    @Test
    void failedOrMissingAiBlocksOnlyPostsWithoutAJapaneseSignal() throws Exception {
        when(ai.analyzeText(anyString(), anyString())).thenThrow(new IllegalStateException("timeout"));

        assertThat(moderation.scanJapaneseTopic("hihi", List.of()).isBlocked()).isTrue();
        assertThat(moderation.scanJapaneseTopic("học kanji sao cho nhớ lâu", List.of()).isSafe()).isTrue();

        when(ai.isConfigured()).thenReturn(false);
        assertThat(moderation.scanJapaneseTopic("Chúc mọi người giáng sinh vui vẻ!", List.of()).isBlocked()).isTrue();
        assertThat(moderation.scanJapaneseTopic("Mình đang ôn JLPT", List.of()).isSafe()).isTrue();
    }

    @Test
    void japaneseSignalMatchesWholeWordsWithoutAccents() {
        assertThat(ContentModerationService.hasJapaneseSignal("Học tiếng Nhật khó không?", List.of())).isTrue();
        assertThat(ContentModerationService.hasJapaneseSignal("hoc TIENG NHAT kho khong", List.of())).isTrue();
        assertThat(ContentModerationService.hasJapaneseSignal("Đề N2 năm nay", List.of())).isTrue();
        assertThat(ContentModerationService.hasJapaneseSignal("漢字 này đọc sao", List.of())).isTrue();
        // "nhất" bỏ dấu cũng là "nhat"; "n30" không phải cấp độ JLPT.
        assertThat(ContentModerationService.hasJapaneseSignal("Đây là ngày đẹp nhất", List.of())).isFalse();
        assertThat(ContentModerationService.hasJapaneseSignal("xe n30 giá rẻ", List.of())).isFalse();
        assertThat(ContentModerationService.hasJapaneseSignal("noel nam nao chung minh co nhau", List.of(PORTRAIT))).isFalse();
        assertThat(ContentModerationService.hasJapaneseSignal("nghe thử nhé",
                List.of("Lời thoại video (60 giây đầu): こんにちは"))).isTrue();
    }
}
