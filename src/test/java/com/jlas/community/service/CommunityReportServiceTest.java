package com.jlas.community.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.community.dto.CommunityDtos.ReportRequest;
import com.jlas.community.entity.CommunityComment;
import com.jlas.community.entity.CommunityContent;
import com.jlas.community.entity.CommunityReport;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.enums.ReportReason;
import com.jlas.community.enums.ReportTargetType;
import com.jlas.community.handler.CommunityContentTypeHandler;
import com.jlas.community.handler.CommunitySource;
import com.jlas.community.handler.SourceReportSupport;
import com.jlas.community.repository.CommunityCommentRepository;
import com.jlas.community.repository.CommunityContentRepository;
import com.jlas.community.repository.CommunityReportRepository;
import com.jlas.community.service.CommunityAccessService.Target;
import com.jlas.moderation.service.UserActionPolicyPort;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommunityReportServiceTest {
    private static final long OWNER = 7L, VIEWER = 8L, ROW_ID = 100L;
    @Mock CommunityAccessService access;
    @Mock CommunityContentRepository contents;
    @Mock CommunityCommentRepository comments;
    @Mock CommunityReportRepository reports;
    @Mock UserActionPolicyPort actionPolicy;
    @Mock CommunityNotifier notifier;
    CommunityReportService service;
    CommunityContent row;
    Target target;

    @BeforeEach void setUp() {
        service = new CommunityReportService(access, contents, comments, reports, actionPolicy, notifier);
        ReflectionTestUtils.setField(service, "contentHideThreshold", 3);
        ReflectionTestUtils.setField(service, "commentHideThreshold", 2);
        row = CommunityContent.builder().id(ROW_ID).contentType(CommunityContentType.POST).contentId(5L)
                .status("PUBLISHED").commentCount(0).reportCount(0).build();
        target = new Target(source(CommunityContentType.POST, true), row, "PUBLISHED");
        when(access.requireViewable(CommunityContentType.POST, 5L, VIEWER)).thenReturn(target);
        when(access.requireViewable(row, VIEWER)).thenReturn(target);
        when(access.lockInteractable(target)).thenReturn(target);
        when(access.handler(any())).thenReturn(Optional.empty());
        when(access.fresh(any())).thenAnswer(inv -> inv.getArgument(0));
        when(contents.lockById(ROW_ID)).thenReturn(Optional.of(row));
        when(reports.saveAndFlush(any())).thenAnswer(inv -> {
            CommunityReport report = inv.getArgument(0);
            report.setId(70L);
            return report;
        });
    }

    private static CommunitySource source(String type, boolean publicAtSource) {
        return new CommunitySource(type, 5L, "Bài", "", OWNER, null, null, null, null, publicAtSource, Map.of(), null);
    }

    private static ReportRequest content(String note) {
        return new ReportRequest(ReportTargetType.CONTENT, null, CommunityContentType.POST, 5L, ReportReason.SPAM, note);
    }

    private static ReportRequest comment(Long id) {
        return new ReportRequest(ReportTargetType.COMMENT, id, null, null, ReportReason.SPAM, null);
    }

    private CommunityComment stubComment(long id, long author, String status) {
        var c = CommunityComment.builder().id(id).communityContentId(ROW_ID).userId(author).status(status)
                .reportCount(0).body("x").build();
        when(comments.findById(id)).thenReturn(Optional.of(c));
        when(comments.lockById(id)).thenReturn(Optional.of(c));
        return c;
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void contentReportValidatesInputAndOwnership() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.report(
                new ReportRequest(ReportTargetType.CONTENT, null, " ", 5L, ReportReason.SPAM, null), VIEWER));
        when(access.requireViewable(CommunityContentType.POST, 5L, OWNER)).thenReturn(target);
        assertCode(ErrorCode.FORBIDDEN, () -> service.report(content(null), OWNER));
        verify(actionPolicy).assertCanAct(OWNER);
    }

    @Test void contentReportBelowThresholdStaysVisible() {
        when(reports.countByTargetTypeAndTargetIdAndStatus("CONTENT", ROW_ID, "OPEN")).thenReturn(2L);
        var result = service.report(content("  quảng cáo  "), VIEWER);
        assertThat(result.reportId()).isEqualTo(70L);
        assertThat(result.targetHidden()).isFalse();
        assertThat(row.getReportCount()).isEqualTo(1);
        assertThat(row.getStatus()).isEqualTo("PUBLISHED");
        verify(notifier).contentReported(target.source(), VIEWER, "R70", false);
    }

    @Test void contentReportAtThresholdHidesContent() {
        when(reports.countByTargetTypeAndTargetIdAndStatus("CONTENT", ROW_ID, "OPEN")).thenReturn(3L);
        assertThat(service.report(content(null), VIEWER).targetHidden()).isTrue();
        assertThat(row.getStatus()).isEqualTo("TEMPORARILY_HIDDEN");
        verify(contents).save(row);
    }

    @Test void duplicateReportsAreConflictsIncludingConcurrentInsert() {
        when(reports.existsByReporterIdAndTargetTypeAndTargetId(VIEWER, "CONTENT", ROW_ID)).thenReturn(true);
        assertCode(ErrorCode.CONFLICT, () -> service.report(content(null), VIEWER));
        when(reports.existsByReporterIdAndTargetTypeAndTargetId(VIEWER, "CONTENT", ROW_ID)).thenReturn(false);
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("uk")).when(reports).saveAndFlush(any());
        assertCode(ErrorCode.CONFLICT, () -> service.report(content(null), VIEWER));
        assertThat(row.getReportCount()).isZero();
    }

    @Test void sourceWithOwnReportFlowSkipsCommunityReport() {
        var handler = mock(CommunityContentTypeHandler.class, withSettings().extraInterfaces(SourceReportSupport.class));
        when(access.handler(CommunityContentType.SHADOWING_VIDEO)).thenReturn(Optional.of(handler));
        when(((SourceReportSupport) handler).report(5L, ReportReason.SPAM, "note")).thenReturn(true);
        when(((SourceReportSupport) handler).reportedMessage()).thenReturn("Đã ghi nhận");
        var video = new Target(source(CommunityContentType.SHADOWING_VIDEO, true), null, "PUBLISHED");
        when(access.requireViewable(CommunityContentType.SHADOWING_VIDEO, 5L, VIEWER)).thenReturn(video);
        var result = service.report(new ReportRequest(ReportTargetType.CONTENT, null, " SHADOWING_VIDEO ", 5L,
                ReportReason.SPAM, " note "), VIEWER);
        assertThat(result.reportId()).isNull();
        assertThat(result.targetHidden()).isTrue();
        assertThat(result.message()).isEqualTo("Đã ghi nhận");
        verify(reports, never()).saveAndFlush(any());
        verify(notifier).contentReported(eq(video.source()), eq(VIEWER), startsWith(VIEWER + "_"), eq(true));

        when(access.requireViewable(CommunityContentType.SHADOWING_VIDEO, 5L, VIEWER))
                .thenReturn(new Target(source(CommunityContentType.SHADOWING_VIDEO, false), null, "PUBLISHED"));
        assertCode(ErrorCode.CONFLICT, () -> service.report(new ReportRequest(ReportTargetType.CONTENT, null,
                CommunityContentType.SHADOWING_VIDEO, 5L, ReportReason.SPAM, null), VIEWER));
    }

    @Test void commentReportChecksTargetStateAndOwnership() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.report(comment(null), VIEWER));
        stubComment(1L, OWNER, "TEMPORARILY_HIDDEN");
        assertCode(ErrorCode.NOT_FOUND, () -> service.report(comment(1L), VIEWER));
        stubComment(2L, VIEWER, "PUBLISHED");
        assertCode(ErrorCode.FORBIDDEN, () -> service.report(comment(2L), VIEWER));
        stubComment(3L, OWNER, "PUBLISHED");
        when(access.requireViewable(row, VIEWER)).thenReturn(new Target(source(CommunityContentType.POST, true), row,
                "TEMPORARILY_HIDDEN"));
        assertCode(ErrorCode.CONFLICT, () -> service.report(comment(3L), VIEWER));
    }

    @Test void commentReportHidesAtItsOwnThresholdAndRefreshesCount() {
        var c = stubComment(4L, OWNER, "PUBLISHED");
        when(reports.countByTargetTypeAndTargetIdAndStatus("COMMENT", 4L, "OPEN")).thenReturn(2L);
        var result = service.report(comment(4L), VIEWER);
        assertThat(result.targetHidden()).isTrue();
        assertThat(c.getStatus()).isEqualTo("TEMPORARILY_HIDDEN");
        assertThat(c.getReportCount()).isEqualTo(1);
        verify(access).refreshCommentCount(row);
        verify(notifier).commentReported(OWNER, target.source(), 70L, true);
        verify(notifier, never()).contentReported(any(), any(), anyString(), anyBoolean());
    }
}
