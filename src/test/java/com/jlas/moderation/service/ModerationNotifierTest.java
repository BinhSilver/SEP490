package com.jlas.moderation.service;

import com.jlas.notification.service.UserNotificationPort;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class ModerationNotifierTest {
    private final UserNotificationPort notifications = mock(UserNotificationPort.class);
    private final ModerationNotifier notifier = new ModerationNotifier(notifications);

    private String message() {
        var message = ArgumentCaptor.forClass(String.class);
        verify(notifications).notifyUser(any(), anyString(), anyString(), message.capture(), any(), anyString());
        return message.getValue();
    }

    @Test void removalUsesTargetLabelTrimsReasonPunctuationAndLinksToAppeal() {
        notifier.contentRemoved(7L, "VIDEO", 3L, "  Spam quảng cáo!!! ");
        verify(notifications).notifyUser(eq(7L), eq(ModerationNotifier.TYPE_CONTENT), eq("Video Shadowing của bạn đã bị gỡ"),
                eq("Video Shadowing của bạn đã bị gỡ vì vi phạm quy định cộng đồng. Lý do: Spam quảng cáo. "
                        + "Nếu bạn cho rằng đây là nhầm lẫn, hãy gửi kháng nghị."),
                eq("/appeal.html"), eq("MOD_REMOVED_VIDEO_3"));
    }

    @Test void longReasonIsClippedToThreeHundredCharacters() {
        notifier.contentRemoved(7L, "UNKNOWN_TYPE", 3L, "a".repeat(400));
        String message = message();
        assertThat(message).startsWith("Nội dung của bạn").contains("a".repeat(299) + "…").doesNotContain("a".repeat(300));
    }

    @Test void approvingAlreadyVisibleContentIsSilentButPrePublishIsAnnounced() {
        notifier.queueDecision(7L, "FLASHCARD_COMMENT", 1L, true, "ok", "/x", 9L);
        verifyNoInteractions(notifications);
        notifier.queueDecision(7L, "FLASHCARD_SET", 1L, true, "ok", "/sets/1", 9L);
        verify(notifications).notifyUser(eq(7L), anyString(), eq("Bộ thẻ của bạn đã được duyệt"), anyString(),
                eq("/sets/1"), eq("MOD_QUEUE_9"));
    }

    @Test void contributionMessagesMentionRewardOrDailyCap() {
        notifier.contributionDecision(7L, "推し", true, 10, "ok", 1L);
        assertThat(message()).contains("Từ \"推し\"", "10 credit");
        var other = new ModerationNotifier(mock(UserNotificationPort.class));
        other.contributionDecision(7L, null, true, 0, "ok", 2L);
        notifier.contributionDecision(7L, " ", false, 0, "Trùng.", 3L);
        verify(notifications).notifyUser(eq(7L), anyString(), eq("Đóng góp từ vựng chưa được duyệt"),
                eq("Từ vựng bạn đóng góp chưa được đưa vào từ điển. Lý do: Trùng."), isNull(), eq("MOD_CONTRIBUTION_3"));
    }

    @Test void sanctionMessageStatesKindAndEnd() {
        notifier.sanctionApplied(7L, 4L, "BAN", LocalDateTime.of(2026, 12, 24, 9, 5), "Spam");
        assertThat(message()).startsWith("Tài khoản của bạn đã bị khoá đến 09:05 24/12/2026");
        var mute = mock(UserNotificationPort.class);
        new ModerationNotifier(mute).sanctionApplied(7L, 5L, "MUTE", null, "Spam");
        verify(mute).notifyUser(eq(7L), anyString(), eq("Bạn tạm thời không thể bình luận"),
                org.mockito.ArgumentMatchers.contains("vĩnh viễn"), anyString(), eq("MOD_SANCTION_5"));
    }

    @Test void revisedAppealExplainsWhetherSanctionWasReinstated() {
        notifier.appealRevised(7L, 3L, false, false, null, "x", 11L);
        assertThat(message()).contains("đã hết hạn nên không áp lại");
        var reinstated = mock(UserNotificationPort.class);
        new ModerationNotifier(reinstated).appealRevised(7L, 3L, false, true, null, "x", 12L);
        verify(reinstated).notifyUser(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.contains("áp lại vĩnh viễn"), anyString(), eq("MOD_REVISE_12"));
    }

    @Test void revisedContributionLinksCreditHistoryOnlyWhenCreditsChanged() {
        notifier.contributionRevised(7L, "語", false, -10, "Sai nghĩa", 1L);
        verify(notifications).notifyUser(eq(7L), anyString(), anyString(),
                org.mockito.ArgumentMatchers.contains("Đã thu hồi 10 credit"), eq("/credit-history"), eq("MOD_REVISE_1"));
        var none = mock(UserNotificationPort.class);
        new ModerationNotifier(none).contributionRevised(7L, "語", true, 0, "ok", 2L);
        verify(none).notifyUser(any(), anyString(), anyString(), anyString(), isNull(), anyString());
    }

    @Test void nothingIsSentWithoutRecipient() {
        notifier.sanctionRevoked(null, 1L);
        notifier.bulkWarning(null, 1L, true, 24);
        verify(notifications, never()).notifyUser(any(), any(), any(), any(), any(), any());
    }

    @Test void bulkWarningNamesUploadOrDownloadAndSuspendHours() {
        notifier.bulkWarning(7L, 2L, false, 24);
        verify(notifications).notifyUser(eq(7L), eq(ModerationNotifier.TYPE_SANCTION),
                eq("Cảnh báo: tải nội dung hàng loạt"), org.mockito.ArgumentMatchers.contains("tạm ngưng 24 giờ"),
                isNull(), eq("MOD_BULK_WARN_2"));
    }
}
