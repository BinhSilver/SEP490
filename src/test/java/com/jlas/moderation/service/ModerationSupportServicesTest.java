package com.jlas.moderation.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.moderation.entity.ModerationAuditLog;
import com.jlas.moderation.entity.ReviewCase;
import com.jlas.moderation.entity.UserSanction;
import com.jlas.moderation.report.ReportReviewService;
import com.jlas.moderation.repository.ReviewCaseRepository;
import com.jlas.moderation.repository.UserSanctionRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** AuditAffectedUsers and ModerationOverviewService. */
class ModerationSupportServicesTest {
    @Test void affectedUserIsResolvedPerTargetType() {
        var users = mock(UserRepository.class);
        var sanctions = mock(UserSanctionRepository.class);
        var cases = mock(ReviewCaseRepository.class);
        var lan = User.builder().id(7L).fullName("Lan").email("lan@test.vn").build();
        var minh = User.builder().id(8L).fullName("Minh").build();
        var owner = User.builder().id(9L).fullName("Owner").build();
        when(users.findAllById(any())).thenReturn(List.of(lan));
        when(sanctions.findAllById(any())).thenReturn(List.of(UserSanction.builder().id(30L).user(minh).build()));
        when(cases.findAllById(any())).thenReturn(List.of(
                ReviewCase.builder().id(5L).caseType("APPEAL").requesterUser(minh).ownerUser(owner).build(),
                ReviewCase.builder().id(6L).caseType("CONTENT_REVIEW").ownerUser(owner).build()));
        var rows = List.of(
                ModerationAuditLog.builder().id(1L).targetType("USER").targetId(7L).build(),
                ModerationAuditLog.builder().id(2L).targetType("USER_SANCTION").targetId(30L).build(),
                ModerationAuditLog.builder().id(3L).targetType("APPEAL").targetId(5L).caseId(5L).build(),
                ModerationAuditLog.builder().id(4L).targetType("COMMENT").targetId(50L).caseId(6L).build(),
                ModerationAuditLog.builder().id(5L).targetType("DENYLIST_TERM").targetId(1L).caseId(6L).build(),
                ModerationAuditLog.builder().id(6L).targetType("USER").targetId(99L).build());
        var affected = new AuditAffectedUsers(users, sanctions, cases).forRows(rows);
        assertThat(affected).containsOnlyKeys(1L, 2L, 3L, 4L);
        assertThat(affected.get(1L)).isEqualTo(new AuditAffectedUsers.Person(7L, "Lan", "lan@test.vn"));
        assertThat(affected.get(2L).id()).isEqualTo(8L);
        assertThat(affected.get(3L).id()).isEqualTo(8L);
        assertThat(affected.get(4L).id()).isEqualTo(9L);
    }

    @Test void overviewCountsEveryPendingQueue() {
        var reports = mock(ReportReviewService.class);
        var queue = mock(ModerationAdminService.class);
        var cases = mock(ReviewCaseRepository.class);
        var sanctions = mock(UserSanctionService.class);
        var denylist = mock(DenylistService.class);
        when(reports.available()).thenReturn(true);
        when(reports.pending()).thenReturn(List.of(mock(com.jlas.moderation.report.ReportedTarget.class)));
        when(queue.listContentQueue()).thenReturn(List.of());
        when(queue.listDictionaryContributions()).thenReturn(List.of());
        when(cases.countByCaseTypeAndStatus("APPEAL", "OPEN")).thenReturn(4L);
        when(sanctions.allActive()).thenReturn(List.of());
        when(denylist.current()).thenReturn(new DenylistService.Snapshot(List.of("a", "b"), List.of("c"), List.of("d"), "v"));
        var overview = new ModerationOverviewService(reports, queue, cases, sanctions, denylist).overview();
        assertThat(overview).isEqualTo(new ModerationOverviewService.Overview(true, 1, 0, 0, 4, 0, 4));
    }
}
