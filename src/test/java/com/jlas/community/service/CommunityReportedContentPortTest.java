package com.jlas.community.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.community.dto.CommunityDtos.AuthorDto;
import com.jlas.community.entity.CommunityComment;
import com.jlas.community.entity.CommunityContent;
import com.jlas.community.entity.CommunityReport;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.handler.CommunityContentTypeHandler;
import com.jlas.community.handler.CommunitySource;
import com.jlas.community.repository.CommunityCommentRepository;
import com.jlas.community.repository.CommunityContentRepository;
import com.jlas.community.repository.CommunityReportRepository;
import com.jlas.moderation.report.ReportDecision;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommunityReportedContentPortTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 10, 0);
    @Mock CommunityAccessService access;
    @Mock CommunityContentRepository contents;
    @Mock CommunityCommentRepository comments;
    @Mock CommunityReportRepository reports;
    @Mock CommunityContentTypeHandler postHandler;
    CommunityReportedContentPort port;
    CommunityContent row;

    @BeforeEach void setUp() {
        port = new CommunityReportedContentPort(access, contents, comments, reports);
        row = CommunityContent.builder().id(100L).contentType(CommunityContentType.POST).contentId(5L)
                .status("TEMPORARILY_HIDDEN").updatedAt(NOW.minusHours(1)).build();
        when(access.fresh(any())).thenAnswer(inv -> inv.getArgument(0));
        when(access.handler(CommunityContentType.POST)).thenReturn(Optional.of(postHandler));
        when(postHandler.resolve(5L)).thenReturn(Optional.of(new CommunitySource(CommunityContentType.POST, 5L,
                "Mẹo học", "", 7L, null, null, null, null, true, Map.of(), null)));
        when(access.author(7L)).thenReturn(new AuthorDto(7L, "Lan", null));
        when(access.author(9L)).thenReturn(new AuthorDto(9L, "Minh", null));
        when(contents.findById(100L)).thenReturn(Optional.of(row));
        when(contents.lockById(100L)).thenReturn(Optional.of(row));
    }

    private static CommunityReport report(String reason, String note, LocalDateTime at) {
        return CommunityReport.builder().reason(reason).note(note).status("OPEN").createdAt(at).build();
    }

    @Test void hiddenTargetsListContentAndCommentsWithReasonsAndHiddenTime() {
        var comment = CommunityComment.builder().id(50L).communityContentId(100L).userId(9L).body("spam link")
                .status("TEMPORARILY_HIDDEN").updatedAt(NOW).build();
        when(contents.findByStatus("TEMPORARILY_HIDDEN")).thenReturn(List.of(row));
        when(comments.findByStatusAndDeletedAtIsNull("TEMPORARILY_HIDDEN")).thenReturn(List.of(comment));
        when(reports.findByTargetTypeAndTargetIdAndStatusOrderByCreatedAtAsc("CONTENT", 100L, "OPEN")).thenReturn(List.of(
                report("SPAM", null, NOW.minusMinutes(30)), report("OTHER", "lừa đảo", NOW.minusMinutes(10))));
        when(reports.findByTargetTypeAndTargetIdAndStatusOrderByCreatedAtAsc("COMMENT", 50L, "OPEN")).thenReturn(List.of());
        var targets = port.hiddenTargets();
        assertThat(targets).hasSize(2);
        var content = targets.get(0);
        assertThat(content.preview()).isEqualTo("Bài viết: Mẹo học");
        assertThat(content.ownerName()).isEqualTo("Lan");
        assertThat(content.reasons()).containsExactly("Spam", "Khác: lừa đảo");
        assertThat(content.hiddenAt()).isEqualTo(NOW.minusMinutes(10));
        var c = targets.get(1);
        assertThat(c.preview()).isEqualTo("spam link\n(Bình luận trên: Mẹo học)");
        assertThat(c.targetUrl()).isEqualTo("/community/posts/5");
        assertThat(c.hiddenAt()).isEqualTo(NOW);
    }

    @Test void findHandlesTypesAndDeletedComments() {
        when(reports.findByTargetTypeAndTargetIdAndStatusOrderByCreatedAtAsc(any(), any(), any())).thenReturn(List.of());
        when(postHandler.resolve(5L)).thenReturn(Optional.empty());
        assertThat(port.find("COMMUNITY_CONTENT", 100L)).get()
                .satisfies(t -> assertThat(t.preview()).isEqualTo("Bài viết: (nội dung gốc không còn)"));
        when(comments.findById(51L)).thenReturn(Optional.of(CommunityComment.builder().id(51L).deletedAt(NOW).build()));
        assertThat(port.find("COMMUNITY_COMMENT", 51L)).isEmpty();
        assertThat(port.find("OTHER", 1L)).isEmpty();
        assertThat(port.supports("COMMUNITY_COMMENT")).isTrue();
        assertThat(port.supports("VIDEO")).isFalse();
    }

    @Test void validContentReportRemovesAndResolvesOpenReports() {
        var open = report("SPAM", null, NOW);
        when(reports.lockOpen("CONTENT", 100L)).thenReturn(List.of(open));
        port.resolve("COMMUNITY_CONTENT", 100L, new ReportDecision(true, "REMOVED", 3L, "Spam", NOW));
        assertThat(row.getStatus()).isEqualTo("REMOVED");
        assertThat(open.getStatus()).isEqualTo("RESOLVED");
        assertThat(open.getResolvedBy()).isEqualTo(3L);
        assertThat(open.getResolvedAt()).isEqualTo(NOW);
        verify(contents).save(row);
    }

    @Test void invalidCommentReportRestoresCommentAndRefreshesCount() {
        var comment = CommunityComment.builder().id(50L).communityContentId(100L).status("TEMPORARILY_HIDDEN").build();
        when(comments.findById(50L)).thenReturn(Optional.of(comment));
        when(comments.lockById(50L)).thenReturn(Optional.of(comment));
        var open = report("SPAM", null, NOW);
        when(reports.lockOpen("COMMENT", 50L)).thenReturn(List.of(open));
        port.resolve("COMMUNITY_COMMENT", 50L, new ReportDecision(false, "PUBLISHED", 3L, "x".repeat(800), NOW));
        assertThat(comment.getStatus()).isEqualTo("PUBLISHED");
        assertThat(open.getStatus()).isEqualTo("REJECTED");
        assertThat(open.getResolutionNote()).hasSize(500).endsWith("…");
        verify(access).refreshCommentCount(row);
    }

    @Test void alreadyRemovedTargetIsConflict() {
        row.setStatus("REMOVED");
        assertThatThrownBy(() -> port.resolve("COMMUNITY_CONTENT", 100L, new ReportDecision(false, "PUBLISHED", 3L, "x", NOW)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        verify(contents, never()).save(any());
        assertThat(CommunityReportedContentPort.note(null)).isNull();
    }
}
