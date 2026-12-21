package com.jlas.moderation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.moderation.repository.ContentModerationLogRepository;
import com.jlas.moderation.repository.ModerationReviewQueueRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** [JLAS2-37] Từ cấm cho bài viết / bình luận Cộng đồng: chữ "đ", viết tắt và từ giữ dấu. */
class ContentModerationDenylistTest {

    private final DenylistService denylist = mock(DenylistService.class);
    private final ContentModerationService moderation = new ContentModerationService(
            mock(ContentModerationLogRepository.class), mock(ModerationReviewQueueRepository.class),
            new ObjectMapper(), mock(OpenRouterVisionClient.class), denylist);

    private List<String> hits(String text) {
        return moderation.testDenylist(text).stream().map(ContentModerationService.DenylistHit::term).toList();
    }

    @Test
    void dWithStrokeMatchesUnaccentedTerms() {
        when(denylist.current()).thenReturn(new DenylistService.Snapshot(
                List.of("dm", "dit me"), List.of(), List.of(), "1"));

        assertThat(hits("ĐM bài này")).containsExactly("dm");
        assertThat(hits("đm")).containsExactly("dm");
        assertThat(hits("đit mẹ mày")).containsExactly("dit me");
        // ranh giới từ: không bắt chữ bình thường chứa "dm"
        assertThat(hits("admin đã duyệt, cảm ơn")).isEmpty();
    }

    @Test
    void accentSensitiveTermsDoNotHitLookAlikes() {
        when(denylist.current()).thenReturn(new DenylistService.Snapshot(
                List.of(), List.of("giết mày", "chịch"), List.of(), "1"));

        assertThat(hits("tao giết mày")).containsExactly("giết mày");
        assertThat(hits("Chịch")).containsExactly("chịch");
        assertThat(hits("đi giặt máy rồi chích ngừa")).isEmpty();
    }

    @Test
    void japaneseTermsMatchInsideSentencesAndHalfWidthKana() {
        when(denylist.current()).thenReturn(new DenylistService.Snapshot(
                List.of("殺してやる", "クソ野郎", "av女優", "おっぱい"), List.of(), List.of(), "1"));

        assertThat(hits("お前を殺してやるからな")).containsExactly("殺してやる");
        assertThat(hits("ｸｿ野郎")).containsExactly("クソ野郎");
        assertThat(hits("ＡＶ女優の話")).containsExactly("av女優");
        assertThat(hits("日本語の勉強は楽しいです。おばあさんに会いました")).isEmpty();
    }
}
