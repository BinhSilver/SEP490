package com.jlas.community.service;

import com.jlas.community.dto.CommunityDtos.ReportRequest;
import com.jlas.community.entity.CommunityComment;
import com.jlas.community.entity.CommunityContent;
import com.jlas.community.entity.CommunityReport;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.enums.ReportReason;
import com.jlas.community.enums.ReportTargetType;
import com.jlas.community.handler.CommunitySource;
import com.jlas.community.repository.CommunityCommentRepository;
import com.jlas.community.repository.CommunityContentRepository;
import com.jlas.community.repository.CommunityPostRepository;
import com.jlas.community.repository.CommunityReportRepository;
import com.jlas.community.service.CommunityAccessService.Target;
import com.jlas.moderation.service.UserActionPolicyPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** [JLAS2-37] Hùa nhau báo cáo sai: nội dung kiểm duyệt viên đã giữ lại không tự ẩn lại, trừ khi tác giả sửa sau đó. */
class CommunityReportServiceTest {
    private static final long AUTHOR = 7L;
    private static final long REPORTER = 9L;
    private static final long COMMENT_ID = 100L;
    private static final LocalDateTime WRITTEN = LocalDateTime.of(2026, 12, 1, 10, 0);
    private static final LocalDateTime KEPT = LocalDateTime.of(2026, 12, 2, 10, 0);

    private final CommunityAccessService access = mock(CommunityAccessService.class);
    private final CommunityContentRepository contents = mock(CommunityContentRepository.class);
    private final CommunityCommentRepository comments = mock(CommunityCommentRepository.class);
    private final CommunityReportRepository reports = mock(CommunityReportRepository.class);
    private final CommunityReportService service = new CommunityReportService(access, contents, comments, reports,
            mock(CommunityPostRepository.class), mock(UserActionPolicyPort.class), mock(CommunityNotifier.class));

    private CommunityComment comment;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "commentHideThreshold", 3);
        comment = CommunityComment.builder().id(COMMENT_ID).communityContentId(5L).userId(AUTHOR).body("bình luận")
                .status("PUBLISHED").reportCount(2).updatedAt(WRITTEN).build();
        CommunityContent row = CommunityContent.builder().id(5L).contentType(CommunityContentType.POST).contentId(42L)
                .status("PUBLISHED").ratingAvg(BigDecimal.ZERO).ratingCount(0).commentCount(1).reportCount(0).build();
        CommunitySource source = new CommunitySource(CommunityContentType.POST, 42L, "Bài", "Bài viết", AUTHOR, null,
                "/community/posts/42", null, WRITTEN, true, Map.of(), null);
        when(access.fresh(any())).thenAnswer(inv -> inv.getArgument(0));
        when(comments.findById(COMMENT_ID)).thenReturn(Optional.of(comment));
        when(comments.lockById(COMMENT_ID)).thenReturn(Optional.of(comment));
        when(contents.lockById(5L)).thenReturn(Optional.of(row));
        when(access.requireViewable(row, REPORTER)).thenReturn(new Target(source, row, "PUBLISHED"));
        when(reports.saveAndFlush(any())).thenAnswer(inv -> {
            CommunityReport r = inv.getArgument(0);
            r.setId(1L);
            return r;
        });
        // Báo cáo này là báo cáo OPEN thứ 3.
        when(reports.countByTargetTypeAndTargetIdAndStatus(eq("COMMENT"), eq(COMMENT_ID), eq("OPEN"))).thenReturn(3L);
    }

    private boolean report() {
        return service.report(new ReportRequest(ReportTargetType.COMMENT, COMMENT_ID, null, null, ReportReason.SPAM, null),
                REPORTER).targetHidden();
    }

    @Test
    void thirdReportHidesCommentNeverReviewed() {
        assertThat(report()).isTrue();
        assertThat(comment.getStatus()).isEqualTo("TEMPORARILY_HIDDEN");
    }

    @Test
    void commentKeptByModeratorStaysVisibleWhenReportedAgain() {
        when(reports.lastResolvedAt(anyString(), anyLong(), eq("REJECTED"))).thenReturn(KEPT);

        assertThat(report()).isFalse();
        assertThat(comment.getStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    void commentEditedAfterBeingKeptCanBeHiddenAgain() {
        when(reports.lastResolvedAt(anyString(), anyLong(), eq("REJECTED"))).thenReturn(KEPT);
        comment.setUpdatedAt(KEPT.plusHours(1));

        assertThat(report()).isTrue();
        assertThat(comment.getStatus()).isEqualTo("TEMPORARILY_HIDDEN");
    }
}
