package com.jlas.community.service;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.community.repository.CommunityReportRepository;
import com.jlas.moderation.report.ReportDecision;
import com.jlas.moderation.report.ReportedTarget;
import com.jlas.moderation.service.ModerationAuditService;
import com.jlas.moderation.service.ModerationNotifier;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommunityReportAdminServiceTest {
    private final CommunityReportedContentPort port = mock(CommunityReportedContentPort.class);
    private final CommunityModerationService moderation = mock(CommunityModerationService.class);
    private final CommunityReportRepository reports = mock(CommunityReportRepository.class);
    private final ModerationAuditService audit = mock(ModerationAuditService.class);
    private final ModerationNotifier notifier = mock(ModerationNotifier.class);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final CommunityReportAdminService service = new CommunityReportAdminService(port, moderation, reports,
            mock(CommunityAccessService.class), audit, notifier, jdbc);

    @BeforeEach void login() {
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_MODERATOR"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(9L, "m", "x", authorities), null, authorities));
        when(port.supports(any())).thenAnswer(inv -> List.of("COMMUNITY_CONTENT", "COMMUNITY_COMMENT").contains(inv.getArgument(0)));
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static ReportedTarget target(String state) {
        return new ReportedTarget("COMMUNITY_CONTENT", 100L, state, 7L, "Lan", "Bài viết: x", "/community/posts/5", 3,
                List.of(), null);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void kindLabelsAndStatusValidation() {
        assertThat(CommunityReportAdminService.kindLabel("COMMENT")).isEqualTo("Bình luận");
        assertThat(CommunityReportAdminService.kindLabel("POST")).isEqualTo("Bài viết");
        assertThat(CommunityReportAdminService.kindLabel(null)).isEqualTo("Khác");
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list("DONE", null, 0, 10));
    }

    @Test void removeRoutesToCommentOrContentModeration() {
        service.remove("COMMUNITY_COMMENT", 50L, 9L, "spam");
        verify(moderation).removeComment(50L, 9L, "spam");
        service.remove("COMMUNITY_CONTENT", 100L, 9L, "spam");
        verify(moderation).removeContent(100L, 9L, "spam");
        assertCode(ErrorCode.BAD_REQUEST, () -> service.remove("VIDEO", 1L, 9L, "x"));
    }

    @Test void dismissRestoresHiddenContentAndClosesReports() {
        when(port.find("COMMUNITY_CONTENT", 100L)).thenReturn(Optional.of(target("TEMPORARILY_HIDDEN")));
        when(reports.countByTargetTypeAndTargetIdAndStatus("CONTENT", 100L, "OPEN")).thenReturn(3L);
        service.dismiss("COMMUNITY_CONTENT", 100L, 9L, "Không vi phạm quy định");
        var decision = ArgumentCaptor.forClass(ReportDecision.class);
        verify(port).resolve(eq("COMMUNITY_CONTENT"), eq(100L), decision.capture());
        assertThat(decision.getValue().newState()).isEqualTo("PUBLISHED");
        assertThat(decision.getValue().valid()).isFalse();
        verify(notifier).contentRestored(7L, "COMMUNITY_CONTENT", 100L, "/community/posts/5");
    }

    @Test void dismissGuardsPermissionStateAndOpenReports() {
        when(port.find("COMMUNITY_CONTENT", 100L)).thenReturn(Optional.of(target("REMOVED")));
        assertCode(ErrorCode.CONFLICT, () -> service.dismiss("COMMUNITY_CONTENT", 100L, 9L, "Không vi phạm"));
        when(port.find("COMMUNITY_CONTENT", 100L)).thenReturn(Optional.of(target("PUBLISHED")));
        when(reports.countByTargetTypeAndTargetIdAndStatus("CONTENT", 100L, "OPEN")).thenReturn(0L);
        assertCode(ErrorCode.CONFLICT, () -> service.dismiss("COMMUNITY_CONTENT", 100L, 9L, "Không vi phạm"));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.dismiss("VIDEO", 1L, 9L, "Không vi phạm"));
        SecurityContextHolder.clearContext();
        assertCode(ErrorCode.FORBIDDEN, () -> service.dismiss("COMMUNITY_CONTENT", 100L, 9L, "Không vi phạm"));
        verify(port, never()).resolve(any(), anyLong(), any());
    }
}
