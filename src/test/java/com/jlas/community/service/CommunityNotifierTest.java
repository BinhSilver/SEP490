package com.jlas.community.service;

import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.handler.CommunitySource;
import com.jlas.moderation.service.ModerationNotifier;
import com.jlas.notification.service.UserNotificationPort;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class CommunityNotifierTest {
    private final UserNotificationPort notifications = mock(UserNotificationPort.class);
    private final CommunityNotifier notifier = new CommunityNotifier(notifications);

    private static CommunitySource source(String type, Long owner) {
        return new CommunitySource(type, 5L, "Mẹo học kanji", "", owner, null, null, null, null, true, Map.of(), null);
    }

    @Test void newCommentNotifiesOwnerButNotSelfComments() {
        notifier.newComment(source(CommunityContentType.POST, 7L), 1L, 7L, "Lan");
        notifier.newComment(source(CommunityContentType.POST, null), 1L, 8L, "Lan");
        verifyNoInteractions(notifications);
        notifier.newComment(source(CommunityContentType.POST, 7L), 2L, 8L, "Lan");
        verify(notifications).notifyUser(eq(7L), eq(CommunityNotifier.TYPE_COMMENT), anyString(),
                eq("Lan đã bình luận bài viết của bạn: “Mẹo học kanji”."), eq("/community/posts/5"),
                eq("COMMUNITY_COMMENT_2"));
    }

    @Test void commentTypeFollowsSourceForTheRightIcon() {
        assertThat(CommunityNotifier.commentType(CommunityContentType.POST)).isEqualTo("COMMUNITY_COMMENT");
        assertThat(CommunityNotifier.commentType(CommunityContentType.SHADOWING_VIDEO)).isEqualTo("SHADOWING_COMMENT");
        assertThat(CommunityNotifier.commentType(CommunityContentType.FLASHCARD_SET)).isEqualTo("FLASHCARD_COMMENT");
    }

    @Test void contentReportGoesToOwnerWithoutNamingReporter() {
        notifier.contentReported(source(CommunityContentType.FLASHCARD_SET, 7L), 7L, "R1", true);
        verifyNoInteractions(notifications);
        notifier.contentReported(source(CommunityContentType.FLASHCARD_SET, 7L), 8L, "R1", true);
        verify(notifications).notifyUser(eq(7L), eq(ModerationNotifier.TYPE_CONTENT), eq("Bộ flashcard của bạn bị báo cáo"),
                contains("đang tạm ẩn"), eq("/community/FLASHCARD_SET/5"), eq("COMMUNITY_CONTENT_REPORT_FLASHCARD_SET_5_R1"));
    }

    @Test void commentReportMentionsReviewWhenStillVisible() {
        notifier.commentReported(9L, source(CommunityContentType.POST, 7L), 3L, false);
        verify(notifications).notifyUser(eq(9L), anyString(), anyString(), contains("kiểm duyệt viên sẽ xem xét"),
                anyString(), eq("COMMUNITY_COMMENT_REPORT_3"));
        notifier.commentReported(null, source(CommunityContentType.POST, 7L), 4L, true);
    }

    @Test void moderatorRemovalHidesSourceWhenAuthorCannotSeeIt() {
        notifier.removedByModerator(9L, source(CommunityContentType.POST, 7L), 11L, "Spam!", false);
        verify(notifications).notifyUser(eq(9L), eq(CommunityNotifier.TYPE_REMOVED), eq("Bình luận của bạn đã bị gỡ"),
                eq("Bình luận của bạn đã bị kiểm duyệt viên gỡ khỏi Cộng đồng. Lý do: Spam."), eq("/community"),
                eq("COMMUNITY_REMOVED_COMMENT_11"));

        var other = mock(UserNotificationPort.class);
        new CommunityNotifier(other).removedByModerator(7L, source(CommunityContentType.POST, 7L), null, "x", true);
        verify(other).notifyUser(eq(7L), anyString(), eq("Bài viết của bạn đã bị gỡ"), contains("“Mẹo học kanji”"),
                eq("/community/posts/5"), eq("COMMUNITY_REMOVED_POST_5"));
        new CommunityNotifier(other).removedByModerator(null, source(CommunityContentType.POST, 7L), null, "x", true);
        verify(other, org.mockito.Mockito.times(1)).notifyUser(any(), any(), any(), any(), any(), any());
    }
}
