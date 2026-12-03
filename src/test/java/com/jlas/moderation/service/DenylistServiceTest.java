package com.jlas.moderation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.entity.ModerationPolicy;
import com.jlas.moderation.repository.ModerationPolicyRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DenylistServiceTest {
    private final ModerationPolicyRepository policies = mock(ModerationPolicyRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ModerationAuditService audit = mock(ModerationAuditService.class);
    private final DenylistService service = new DenylistService(policies, users, audit, new ObjectMapper());

    @BeforeEach void setUp() {
        when(users.findById(9L)).thenReturn(Optional.of(User.builder().id(9L).build()));
        when(policies.save(any())).thenAnswer(inv -> {
            ModerationPolicy p = inv.getArgument(0);
            p.setId(30L);
            return p;
        });
    }

    private static ModerationPolicy term(String key, String action, String config) {
        return ModerationPolicy.builder().policyType("TERM").policyKey(key).action(action).configJson(config)
                .isActive(true).build();
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void snapshotSplitsTermsByActionAndAccentAndIsCached() {
        when(policies.findByPolicyTypeAndIsActiveTrue("TERM")).thenReturn(List.of(
                term("đéo", "BLOCK", "{\"accentSensitive\": true}"), term("scam", "BLOCK", null),
                term("hack", "REVIEW", "not json")));
        var snapshot = service.current();
        assertThat(snapshot.block()).containsExactly("scam");
        assertThat(snapshot.accentSensitiveBlock()).containsExactly("đéo");
        assertThat(snapshot.review()).containsExactly("hack");
        assertThat(snapshot.version()).isNotEqualTo("0");
        assertThat(service.current()).isSameAs(snapshot);
        verify(policies, times(1)).findByPolicyTypeAndIsActiveTrue("TERM");
    }

    @Test void emptyDenylistHasVersionZero() {
        when(policies.findByPolicyTypeAndIsActiveTrue("TERM")).thenReturn(List.of());
        assertThat(service.current().version()).isEqualTo("0");
    }

    @Test void createNormalisesTermAuditsAndRefreshesSnapshot() {
        when(policies.findByPolicyTypeAndIsActiveTrue("TERM")).thenReturn(List.of());
        service.current();
        var view = service.create("  SCAM  ", "block", true, " spam lừa đảo ", 9L);
        assertThat(view.term()).isEqualTo("scam");
        assertThat(view.action()).isEqualTo("BLOCK");
        assertThat(view.accentSensitive()).isTrue();
        var entry = ArgumentCaptor.forClass(ModerationAuditService.Entry.class);
        verify(audit).record(eq(9L), entry.capture());
        assertThat(entry.getValue().reason()).isEqualTo("spam lừa đảo | scam");
        service.current();
        verify(policies, times(2)).findByPolicyTypeAndIsActiveTrue("TERM");
    }

    @Test void createRejectsBadInputAndDuplicates() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.create(" ", "BLOCK", false, "x", 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.create("a".repeat(256), "BLOCK", false, "x", 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.create("x", "HIDE", false, "x", 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.create("x", "BLOCK", false, " ", 9L));
        when(policies.findByPolicyTypeAndPolicyKeyAndLanguage("TERM", "scam", "ALL")).thenReturn(Optional.of(term("scam", "BLOCK", null)));
        assertCode(ErrorCode.CONFLICT, () -> service.create("Scam", "BLOCK", false, "x", 9L));
        verify(policies, never()).save(any());
    }

    @Test void disablingATermIsAuditedAsDisable() {
        var policy = term("scam", "BLOCK", null);
        policy.setId(30L);
        when(policies.findById(30L)).thenReturn(Optional.of(policy));
        var view = service.update(30L, "review", false, false, "sai", 9L);
        assertThat(view.active()).isFalse();
        assertThat(view.action()).isEqualTo("REVIEW");
        var entry = ArgumentCaptor.forClass(ModerationAuditService.Entry.class);
        verify(audit).record(eq(9L), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("DENYLIST_DISABLE");
        assertThat(entry.getValue().fromState()).isEqualTo("BLOCK");
        assertThat(entry.getValue().toState()).isEqualTo("OFF:REVIEW");
        when(policies.findById(31L)).thenReturn(Optional.of(ModerationPolicy.builder().policyType("DOMAIN").build()));
        assertCode(ErrorCode.NOT_FOUND, () -> service.update(31L, "BLOCK", false, true, "x", 9L));
    }
}
