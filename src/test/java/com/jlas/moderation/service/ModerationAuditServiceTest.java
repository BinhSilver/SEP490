package com.jlas.moderation.service;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.entity.ModerationAuditLog;
import com.jlas.moderation.repository.ModerationAuditLogRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ModerationAuditServiceTest {
    private final ModerationAuditLogRepository audits = mock(ModerationAuditLogRepository.class);
    private final AuditAffectedUsers affected = mock(AuditAffectedUsers.class);
    private final ModerationAuditService service = new ModerationAuditService(audits, affected);
    private final ModerationAuditService.Entry entry =
            new ModerationAuditService.Entry("QUEUE_REJECT", "COMMENT", 5L, "OPEN", "REJECTED", " spam ", 3L);

    @BeforeEach void setUp() {
        when(audits.save(any())).thenAnswer(inv -> {
            ModerationAuditLog row = inv.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(row, "id", 77L);
            return row;
        });
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static ModerationAuditLog row(long id, String action, Long caseId, Long actor) {
        return ModerationAuditLog.builder().id(id).action(action).caseId(caseId).actorUserId(actor).build();
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void recordStoresActorRolesAndTrimmedReason() {
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_MODERATOR"), new SimpleGrantedAuthority("ROLE_ADMIN"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(9L, "m", "x", authorities), null, authorities));
        assertThat(service.record(9L, entry)).isEqualTo(77L);
        var saved = ArgumentCaptor.forClass(ModerationAuditLog.class);
        verify(audits).save(saved.capture());
        assertThat(saved.getValue().getActorRole()).isEqualTo("MODERATOR,ADMIN");
        assertThat(saved.getValue().getReason()).isEqualTo("spam");
    }

    @Test void systemRecordHasNoActorAndSystemRole() {
        service.recordSystem(entry);
        var saved = ArgumentCaptor.forClass(ModerationAuditLog.class);
        verify(audits).save(saved.capture());
        assertThat(saved.getValue().getActorUserId()).isNull();
        assertThat(saved.getValue().getActorRole()).isEqualTo("SYSTEM");
        service.record(9L, entry);
        verify(audits, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getValue().getActorRole()).isEqualTo("SYSTEM");
    }

    @Test void reasonIsRequiredAndCapped() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> ModerationAuditService.requireReason(null));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> ModerationAuditService.requireReason("x".repeat(1001)));
        assertThat(ModerationAuditService.requireReason(" " + "x".repeat(1000) + " ")).hasSize(1000);
    }

    @Test void onlyTheDecisionInForceIsRevisableByItsAuthorOrAdmin() {
        var current = row(10, "QUEUE_REJECT", 3L, 9L);
        when(audits.findById(10L)).thenReturn(Optional.of(current));
        when(audits.findFirstByCaseIdAndActionInOrderByIdDesc(eq(3L), any())).thenReturn(Optional.of(current));
        assertThat(service.requireRevisable(10L, 9L, false)).isSameAs(current);
        assertThat(service.requireRevisable(10L, 8L, true)).isSameAs(current);
        assertCode(ErrorCode.FORBIDDEN, () -> service.requireRevisable(10L, 8L, false));

        when(audits.findFirstByCaseIdAndActionInOrderByIdDesc(eq(3L), any())).thenReturn(Optional.of(row(11, "QUEUE_REVISE", 3L, 9L)));
        assertCode(ErrorCode.CONFLICT, () -> service.requireRevisable(10L, 9L, false));

        when(audits.findById(12L)).thenReturn(Optional.of(row(12, "DENYLIST_CREATE", 3L, 9L)));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.requireRevisable(12L, 9L, true));
        when(audits.findById(13L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.requireRevisable(13L, 9L, true));
    }

    @Test void searchClampsPagingNormalisesFiltersAndFlagsRevisableRows() {
        var current = row(10, "QUEUE_REJECT", 3L, 9L);
        var other = row(5, "DENYLIST_CREATE", null, 9L);
        when(audits.search(isNull(), eq("QUEUE_REJECT"), isNull(), isNull(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(current, other)));
        when(audits.findFirstByCaseIdAndActionInOrderByIdDesc(eq(3L), any())).thenReturn(Optional.of(current));
        when(affected.forRows(any())).thenReturn(Map.of());
        var page = service.search(null, " queue_reject ", " ", null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1),
                -1, 500, 9L, false);
        assertThat(page.items()).extracting(v -> v.revisable()).containsExactly(true, false);
        var pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(audits).search(isNull(), eq("QUEUE_REJECT"), isNull(), isNull(),
                eq(LocalDate.of(2026, 12, 1).atStartOfDay()), eq(LocalDate.of(2026, 12, 2).atStartOfDay()), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(100);
    }
}
