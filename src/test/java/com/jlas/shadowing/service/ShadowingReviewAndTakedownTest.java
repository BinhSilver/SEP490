package com.jlas.shadowing.service;

import com.jlas.moderation.service.ModerationNotifier;
import com.jlas.shadowing.dto.SubtitleDto;
import com.jlas.shadowing.model.BlockedVideoSource;
import com.jlas.shadowing.model.Subtitle;
import com.jlas.shadowing.model.SubtitleQualityReview;
import com.jlas.shadowing.model.SubtitleQualitySource;
import com.jlas.shadowing.model.SubtitleQualityStatus;
import com.jlas.shadowing.model.Video;
import com.jlas.shadowing.model.VideoReport;
import com.jlas.shadowing.model.VideoVisibility;
import com.jlas.shadowing.repository.BlockedVideoSourceRepository;
import com.jlas.shadowing.repository.SubtitleQualityReviewRepository;
import com.jlas.shadowing.repository.SubtitleRepository;
import com.jlas.shadowing.repository.VideoReportRepository;
import com.jlas.shadowing.repository.VideoRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** SubtitleQualityReviewService and ShadowingTakedownService. */
class ShadowingReviewAndTakedownTest {
    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 3, 10, 0);

    private SubtitleQualityReviewService reviewService(SubtitleQualityReviewRepository reviews, SubtitleRepository subs) {
        var s = new SubtitleQualityReviewService(reviews, subs);
        ReflectionTestUtils.setField(s, "enabled", true);
        ReflectionTestUtils.setField(s, "maxDurationSeconds", 300);
        ReflectionTestUtils.setField(s, "minimumMatchScore", 0.82);
        ReflectionTestUtils.setField(s, "overlapPaddingSeconds", 0.3);
        return s;
    }

    private static Subtitle sub(long id, String text, double start, double end) {
        Subtitle s = new Subtitle();
        s.setId(id);
        s.setText(text);
        s.setStartTime(start);
        s.setEndTime(end);
        return s;
    }

    private static SubtitleDto cue(String text, double start, double end) {
        SubtitleDto d = new SubtitleDto();
        d.setText(text);
        d.setStartTime(start);
        d.setEndTime(end);
        return d;
    }

    @Test void comparisonOnlyRunsForShortNonDeepgramVideos() {
        var s = reviewService(mock(SubtitleQualityReviewRepository.class), mock(SubtitleRepository.class));
        assertThat(s.shouldCompare(120, SubtitleQualitySource.YOUTUBE_AUTO)).isTrue();
        assertThat(s.shouldCompare(301, SubtitleQualitySource.YOUTUBE_AUTO)).isFalse();
        assertThat(s.shouldCompare(0, SubtitleQualitySource.YOUTUBE_AUTO)).isFalse();
        assertThat(s.shouldCompare(120, SubtitleQualitySource.DEEPGRAM)).isFalse();
        ReflectionTestUtils.setField(s, "enabled", false);
        assertThat(s.shouldCompare(120, SubtitleQualitySource.YOUTUBE_AUTO)).isFalse();
    }

    @Test void youtubeCuesMatchingTheAudioAreVerifiedOthersNeedReview() {
        var reviews = mock(SubtitleQualityReviewRepository.class);
        var s = reviewService(reviews, mock(SubtitleRepository.class));
        s.recordYoutubeComparison(List.of(sub(1, "おはようございます", 0, 2), sub(2, "さようなら", 5, 6)),
                List.of(cue("おはようございます", 0, 2), cue("こんばんは", 5, 6)), SubtitleQualitySource.YOUTUBE_AUTO);
        var captor = ArgumentCaptor.forClass(SubtitleQualityReview.class);
        verify(reviews, times(2)).upsert(captor.capture());
        assertThat(captor.getAllValues().get(0).status()).isEqualTo(SubtitleQualityStatus.VERIFIED);
        assertThat(captor.getAllValues().get(0).reason()).isNull();
        assertThat(captor.getAllValues().get(1).status()).isEqualTo(SubtitleQualityStatus.NEEDS_REVIEW);
        assertThat(captor.getAllValues().get(1).transcriptionText()).isEqualTo("こんばんは");
        assertThat(captor.getAllValues().get(1).reason()).isNotBlank();
    }

    @Test void approveSavesTheChosenTextAndRejectsBlankOrUnknownLines() {
        var reviews = mock(SubtitleQualityReviewRepository.class);
        var subs = mock(SubtitleRepository.class);
        var s = reviewService(reviews, subs);
        var pending = new SubtitleQualityReview(1L, SubtitleQualitySource.YOUTUBE_AUTO, "a", "b", 0.5,
                SubtitleQualityStatus.NEEDS_REVIEW, "r", null, null);
        Subtitle line = sub(1, "古い", 0, 1);
        when(reviews.findBySubtitleId(1L)).thenReturn(Optional.of(pending));
        when(subs.findById(1L)).thenReturn(Optional.of(line));
        assertThat(s.approve(1L, "、新しい ", 9L)).isEqualTo(pending);
        assertThat(line.getText()).isEqualTo("新しい");
        verify(subs).save(line);
        verify(reviews).approve(eq(1L), eq(9L), any());

        assertThatThrownBy(() -> s.approve(1L, " 。", 9L)).hasMessageContaining("không được để trống");
        when(reviews.findBySubtitleId(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.approve(2L, "x", 9L)).hasMessageContaining("không có nội dung");
        when(reviews.findBySubtitleId(3L)).thenReturn(Optional.of(pending));
        when(subs.findById(3L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.approve(3L, "x", 9L)).hasMessageContaining("Không tìm thấy");
    }

    private static Video video(long id, long owner, String url) {
        Video v = new Video();
        v.setId(id);
        v.setOwnerId(owner);
        v.setSourceUrl(url);
        v.setVisibility(VideoVisibility.PUBLIC);
        return v;
    }

    @Test void takedownRemovesAllCopiesOfTheSourceBlocksItAndClosesReports() {
        VideoRepository videos = mock(VideoRepository.class);
        VideoReportRepository reports = mock(VideoReportRepository.class);
        BlockedVideoSourceRepository blocked = mock(BlockedVideoSourceRepository.class);
        ModerationNotifier notifier = mock(ModerationNotifier.class);
        var service = new ShadowingTakedownService(videos, reports, blocked, notifier);

        Video origin = video(1, 10, "https://www.youtube.com/watch?v=abcdefghijk");
        Video copy = video(2, 20, "https://youtu.be/abcdefghijk");
        Video lookalike = video(3, 30, "https://www.youtube.com/watch?v=zzzzzzzzzzz&ref=abcdefghijk");
        when(videos.findBySourceUrlContaining("abcdefghijk")).thenReturn(List.of(origin, copy, lookalike));
        VideoReport open = new VideoReport();
        when(reports.findByVideoIdInAndStatus(List.of(1L, 2L), VideoReport.OPEN)).thenReturn(List.of(open));

        service.takeDown(origin, "  vi phạm bản quyền  ", 99L, AT);
        var saved = ArgumentCaptor.forClass(BlockedVideoSource.class);
        verify(blocked).save(saved.capture());
        assertThat(saved.getValue().getSourceKey()).isEqualTo("youtube:abcdefghijk");
        assertThat(saved.getValue().getReason()).isEqualTo("vi phạm bản quyền");
        assertThat(origin.getModerationStatus()).isEqualTo("REMOVED");
        assertThat(copy.getVisibility()).isEqualTo(VideoVisibility.PRIVATE);
        assertThat(lookalike.getVisibility()).isEqualTo(VideoVisibility.PUBLIC);
        verify(notifier).contentRemoved(20L, "VIDEO", 2L, "vi phạm bản quyền");
        verify(notifier, never()).contentRemoved(eq(10L), any(), anyLong(), any());
        assertThat(open.getStatus()).isEqualTo(VideoReport.VALID);
        assertThat(open.getDecidedBy()).isEqualTo(99L);

        when(blocked.existsById("youtube:abcdefghijk")).thenReturn(true);
        assertThat(service.isBlocked("https://youtu.be/abcdefghijk")).isTrue();
        assertThat(service.isBlockedYoutube("abcdefghijk")).isTrue();
        assertThat(service.isBlockedYoutube(null)).isFalse();
        assertThat(service.isBlocked("https://example.com/v.mp4")).isFalse();
        assertThat(ShadowingTakedownService.sourceKey("upload.mp4")).isEmpty();
        assertThat(ShadowingTakedownService.clip("x".repeat(600))).hasSize(500);
        assertThat(ShadowingTakedownService.clip(null)).isEmpty();
    }

    @Test void uploadTakedownAndRestore() {
        VideoRepository videos = mock(VideoRepository.class);
        VideoReportRepository reports = mock(VideoReportRepository.class);
        BlockedVideoSourceRepository blocked = mock(BlockedVideoSourceRepository.class);
        var service = new ShadowingTakedownService(videos, reports, blocked, mock(ModerationNotifier.class));
        Video upload = video(5, 10, "/uploads/a.mp4");
        service.takeDown(upload, "spam", 1L, AT);
        verify(blocked, never()).save(any());
        assertThat(upload.getModerationStatus()).isEqualTo("REMOVED");

        VideoReport open = new VideoReport();
        when(reports.findByVideoIdInAndStatus(List.of(5L), VideoReport.OPEN)).thenReturn(List.of(open));
        service.restore(upload, "nhầm", 1L, AT);
        assertThat(upload.getModerationStatus()).isEqualTo("SAFE");
        assertThat(upload.getModerationSummary()).isEqualTo("Báo cáo không đúng: nhầm");
        assertThat(open.getStatus()).isEqualTo(VideoReport.INVALID);
    }
}
