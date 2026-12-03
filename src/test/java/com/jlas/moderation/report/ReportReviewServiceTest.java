package com.jlas.moderation.report;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.service.ModerationAuditService;
import com.jlas.moderation.service.ModerationNotifier;
import com.jlas.moderation.service.UserSanctionService;
import com.jlas.moderation.service.UserSanctionService.SanctionType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportReviewServiceTest {
    @SuppressWarnings("unchecked")
    private final ObjectProvider<ReportedContentPort> ports = mock(ObjectProvider.class);
    private final ReportedContentPort port = mock(ReportedContentPort.class);
    private final ModerationAuditService audit = mock(ModerationAuditService.class);
    private final UserSanctionService sanctions = mock(UserSanctionService.class);
    private final ModerationNotifier notifier = mock(ModerationNotifier.class);
    private final ReportReviewService service = new ReportReviewService(ports, audit, sanctions, notifier);

    @BeforeEach void setUp() {
        when(ports.orderedStream()).thenAnswer(inv -> Stream.of(port));
        when(port.supports("COMMENT")).thenReturn(true);
    }

    private static ReportedTarget target(long id, String state, int reports, Long owner) {
        return new ReportedTarget("COMMENT", id, state, owner, "Lan", "x", "/c/" + id, reports, List.of(),
                LocalDateTime.of(2026, 12, 1, 0, 0).plusHours(id));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void pendingListsHiddenTargetsMostReportedFirst() {
        when(port.hiddenTargets()).thenReturn(List.of(target(1, "TEMPORARILY_HIDDEN", 3, 7L),
                target(2, "PUBLISHED", 9, 7L), target(3, "TEMPORARILY_HIDDEN", 5, 7L), target(4, "TEMPORARILY_HIDDEN", 3, 7L)));
        assertThat(service.pending()).extracting(ReportedTarget::targetId).containsExactly(3L, 1L, 4L);
        assertThat(service.available()).isTrue();
    }

    @Test void validReportRemovesContentAndCanSanctionOwner() {
        when(port.find("COMMENT", 1L)).thenReturn(Optional.of(target(1, "TEMPORARILY_HIDDEN", 3, 7L)));
        when(sanctions.apply(7L, 9L, SanctionType.MUTE, 3, "Spam"))
                .thenReturn(new UserSanctionService.SanctionView(40L, 7L, "MUTE", "Spam", null, null, null, false));
        var result = service.resolve("COMMENT", 1L, true, " Spam ", new ReportReviewService.SanctionRequest(SanctionType.MUTE, 3), 9L, true);
        assertThat(result.toState()).isEqualTo("REMOVED");
        assertThat(result.sanctionId()).isEqualTo(40L);
        var decision = ArgumentCaptor.forClass(ReportDecision.class);
        verify(port).resolve(eq("COMMENT"), eq(1L), decision.capture());
        assertThat(decision.getValue().valid()).isTrue();
        verify(notifier).contentRemoved(7L, "COMMENT", 1L, "Spam");
    }

    @Test void invalidReportRestoresContent() {
        when(port.find("COMMENT", 1L)).thenReturn(Optional.of(target(1, "TEMPORARILY_HIDDEN", 3, 7L)));
        assertThat(service.resolve("COMMENT", 1L, false, "Không vi phạm", null, 9L, false).toState()).isEqualTo("PUBLISHED");
        verify(notifier).contentRestored(7L, "COMMENT", 1L, "/c/1");
        verify(sanctions, never()).apply(anyLong(), anyLong(), any(), any(), any());
    }

    @Test void resolveGuardsTypeStateAndSanctionPermission() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.resolve("VIDEO", 1L, true, "x", null, 9L, true));
        when(port.find("COMMENT", 2L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.resolve("COMMENT", 2L, true, "x", null, 9L, true));
        when(port.find("COMMENT", 3L)).thenReturn(Optional.of(target(3, "REMOVED", 3, 7L)));
        assertCode(ErrorCode.CONFLICT, () -> service.resolve("COMMENT", 3L, true, "x", null, 9L, true));
        when(port.find("COMMENT", 1L)).thenReturn(Optional.of(target(1, "TEMPORARILY_HIDDEN", 3, null)));
        var mute = new ReportReviewService.SanctionRequest(SanctionType.MUTE, 3);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.resolve("COMMENT", 1L, false, "x", mute, 9L, true));
        assertCode(ErrorCode.FORBIDDEN, () -> service.resolve("COMMENT", 1L, true, "x", mute, 9L, false));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.resolve("COMMENT", 1L, true, "x", mute, 9L, true));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.resolve("COMMENT", 1L, true, " ", null, 9L, true));
    }
}
