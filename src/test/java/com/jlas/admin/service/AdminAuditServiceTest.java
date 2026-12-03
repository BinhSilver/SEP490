package com.jlas.admin.service;

import com.jlas.admin.entity.AdminAuditChain;
import com.jlas.admin.entity.AdminAuditLog;
import com.jlas.admin.repository.AdminAuditChainRepository;
import com.jlas.admin.repository.AdminAuditLogRepository;
import com.jlas.auth.entity.Role;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminAuditServiceTest {
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 3, 10, 0, 0, 123_456_000);
    private final AdminAuditLogRepository logs = mock(AdminAuditLogRepository.class);
    private final AdminAuditChainRepository chain = mock(AdminAuditChainRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AdminAuditService service = new AdminAuditService(logs, chain, users);
    private final User admin = User.builder().id(9L).role(Role.builder().name("ADMIN").build()).build();

    @BeforeEach void setUp() {
        when(users.findById(9L)).thenReturn(Optional.of(admin));
        when(users.getReferenceById(9L)).thenReturn(admin);
    }

    /** A correctly chained row as record() would have written it. */
    private static AdminAuditLog row(long id, String prev, String reason) {
        String hash = AdminAuditService.hash(prev, 9L, "ADMIN", "USER_LOCK", "USER", "7", reason, "SUCCESS", null, T, null);
        return AdminAuditLog.builder().id(id).actor(User.builder().id(9L).build()).actorRole("ADMIN").action("USER_LOCK")
                .targetType("USER").targetId("7").reason(reason).result("SUCCESS").createdAt(T).prevHash(prev).rowHash(hash).build();
    }

    private void stored(List<AdminAuditLog> rows, Long headId, String headHash) {
        when(logs.findTop500ByIdGreaterThanOrderByIdAsc(anyLong())).thenAnswer(inv -> {
            long after = inv.getArgument(0);
            return rows.stream().filter(r -> r.getId() > after).toList();
        });
        var head = AdminAuditChain.head();
        head.setLastLogId(headId);
        head.setLastHash(headHash);
        when(chain.findById(AdminAuditChain.HEAD_ID)).thenReturn(Optional.of(head));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void hashIsDeterministicAndFieldBoundariesCannotBeShifted() {
        String a = AdminAuditService.hash(null, 1L, "ADMIN", "X", "USER", "7", "a|b", "SUCCESS", null, T, null);
        assertThat(a).hasSize(64).isEqualTo(AdminAuditService.hash(null, 1L, "ADMIN", "X", "USER", "7", "a|b", "SUCCESS", null, T, null));
        assertThat(AdminAuditService.hash(null, 1L, "ADMIN", "X", "USER", "7a", "|b", "SUCCESS", null, T, null)).isNotEqualTo(a);
    }

    @Test void sensitiveKeysAreMaskedRecursively() {
        var masked = AdminAuditService.mask(Map.of("before", Map.of("passwordHash", "x", "email", "a@b"),
                "list", List.of(Map.of("apiKey", "k"))));
        assertThat(masked.toString()).contains("passwordHash=***", "email=a@b", "apiKey=***").doesNotContain("=x,", "=k");
    }

    @Test void recordLinksNewRowToChainHead() {
        var head = AdminAuditChain.head();
        head.setLastHash("prev");
        when(chain.lockHead()).thenReturn(Optional.of(head));
        when(logs.save(any())).thenAnswer(inv -> {
            AdminAuditLog log = inv.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(log, "id", 50L);
            return log;
        });
        service.record(9L, "USER_LOCK", "USER", "7", "Spam", "SUCCESS", Map.of("token", "secret"));
        var saved = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(logs).save(saved.capture());
        assertThat(saved.getValue().getPrevHash()).isEqualTo("prev");
        assertThat(saved.getValue().getActorRole()).isEqualTo("ADMIN");
        assertThat(saved.getValue().getChangesJson()).contains("***").doesNotContain("secret");
        assertThat(head.getLastLogId()).isEqualTo(50L);
        assertThat(head.getLastHash()).isEqualTo(saved.getValue().getRowHash());
    }

    @Test void intactChainWithLegacyRowsIsValid() {
        var legacy = AdminAuditLog.builder().id(1L).actor(admin).build();
        var first = row(2, null, "a");
        var second = row(3, first.getRowHash(), "b");
        stored(List.of(legacy, first, second), 3L, second.getRowHash());
        var integrity = service.verifyIntegrity();
        assertThat(integrity.valid()).isTrue();
        assertThat(integrity.checked()).isEqualTo(3);
        assertThat(integrity.legacyUnhashed()).isEqualTo(1);
    }

    @Test void editedDeletedOrTruncatedRowsAreDetected() {
        var first = row(2, null, "a");
        var second = row(3, first.getRowHash(), "b");
        var edited = AdminAuditLog.builder().id(3L).actor(User.builder().id(9L).build()).actorRole("ADMIN")
                .action("USER_LOCK").targetType("USER").targetId("7").reason("đã sửa").result("SUCCESS").createdAt(T)
                .prevHash(first.getRowHash()).rowHash(second.getRowHash()).build();
        stored(List.of(first, edited), 3L, second.getRowHash());
        assertThat(service.verifyIntegrity()).satisfies(i -> {
            assertThat(i.valid()).isFalse();
            assertThat(i.firstBrokenId()).isEqualTo(3L);
            assertThat(i.reason()).contains("bị sửa");
        });

        var third = row(4, second.getRowHash(), "c");
        stored(new ArrayList<>(List.of(first, third)), 4L, third.getRowHash());
        assertThat(service.verifyIntegrity().reason()).contains("không nối");

        stored(List.of(first, second), 4L, "gone");
        assertThat(service.verifyIntegrity().reason()).contains("Bản ghi cuối");
    }

    @Test void listValidatesFiltersAndRefusesOversizedPages() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, null, null, null, null, "DONE", null, null, 0, 20));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, "ROOT", null, null, null, null, null, null, 0, 20));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, null, null, "TEXTBOOK", null, null, null, null, 0, 20));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, null, null, null, null, null, T, T.minusDays(1), 0, 20));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.list(null, null, null, null, null, null, null, null, null, 0, 101));
    }
}
