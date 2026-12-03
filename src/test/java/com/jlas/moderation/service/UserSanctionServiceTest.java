package com.jlas.moderation.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.entity.UserSanction;
import com.jlas.moderation.repository.UserSanctionRepository;
import com.jlas.moderation.service.UserSanctionService.SanctionType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserSanctionServiceTest {
    @Mock UserSanctionRepository sanctions;
    @Mock UserRepository users;
    @Mock ModerationAuditService audit;
    @Mock ModerationNotifier notifier;
    @Mock SanctionStatusService status;
    @Mock ApplicationEventPublisher events;
    UserSanctionService service;
    User user = User.builder().id(7L).build();

    @BeforeEach void setUp() {
        service = new UserSanctionService(sanctions, users, audit, notifier, status, events);
        when(users.findById(7L)).thenReturn(Optional.of(user));
        when(users.findById(9L)).thenReturn(Optional.of(User.builder().id(9L).build()));
        when(sanctions.save(any())).thenAnswer(inv -> {
            UserSanction s = inv.getArgument(0);
            if (s.getId() == null) s.setId(40L);
            return s;
        });
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void applyValidatesActorDurationAndReason() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.apply(7L, 7L, SanctionType.MUTE, 3, "spam"));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.apply(7L, 9L, SanctionType.MUTE, 5, "spam"));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.apply(7L, 9L, SanctionType.MUTE, null, "spam"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.apply(7L, 9L, SanctionType.MUTE, 3, " "));
        verify(sanctions, never()).save(any());
    }

    @Test void muteReplacesActiveMuteAndNotifies() {
        var existing = UserSanction.builder().id(20L).user(user).sanctionType("MUTE").build();
        when(sanctions.findActiveByUserIdAndType(eq(7L), eq("MUTE"), any())).thenReturn(Optional.of(existing));
        var view = service.apply(7L, 9L, SanctionType.MUTE, 7, "spam bình luận");
        assertThat(existing.getRevokedAt()).isNotNull();
        assertThat(view.endsAt()).isAfter(LocalDateTime.now().plusDays(6));
        assertThat(view.automatic()).isFalse();
        verify(status).invalidate(7L);
        verify(notifier).sanctionApplied(eq(7L), eq(40L), eq("MUTE"), any(), eq("spam bình luận"));
        verify(events, never()).publishEvent(any());
        var entry = ArgumentCaptor.forClass(ModerationAuditService.Entry.class);
        verify(audit, org.mockito.Mockito.times(2)).record(eq(9L), entry.capture());
        assertThat(entry.getAllValues().get(0).action()).isEqualTo("SANCTION_REPLACE");
        assertThat(entry.getAllValues().get(1).toState()).isEqualTo("MUTE:7D");
    }

    @Test void banWithoutDurationIsPermanentAndPublishesEvent() {
        var view = service.apply(7L, 9L, SanctionType.BAN, null, "lừa đảo");
        assertThat(view.endsAt()).isNull();
        verify(events).publishEvent(new UserBanActivatedEvent(7L));
        var entry = ArgumentCaptor.forClass(ModerationAuditService.Entry.class);
        verify(audit).record(eq(9L), entry.capture());
        assertThat(entry.getValue().toState()).isEqualTo("BAN:PERMANENT");
    }

    @Test void automaticBanHasNoCreatorAndUsesSystemAudit() {
        var view = service.applyAutomaticBan(7L, LocalDateTime.now().plusHours(24), "tải hàng loạt");
        assertThat(view.automatic()).isTrue();
        verify(audit).recordSystem(any());
        verify(audit, never()).record(anyLong(), any());
    }

    @Test void revokeOnlyActiveSanctionAndAppealRevokeDoesNotNotify() {
        var active = UserSanction.builder().id(40L).user(user).sanctionType("BAN").build();
        when(sanctions.findById(40L)).thenReturn(Optional.of(active));
        service.revoke(40L, 9L, "gỡ", 5L);
        assertThat(active.getRevokedAt()).isNotNull();
        verify(notifier, never()).sanctionRevoked(anyLong(), anyLong());
        assertCode(ErrorCode.CONFLICT, () -> service.revoke(40L, 9L, "gỡ lại"));

        var other = UserSanction.builder().id(41L).user(user).sanctionType("MUTE").build();
        when(sanctions.findById(41L)).thenReturn(Optional.of(other));
        service.revoke(41L, 9L, "gỡ");
        verify(notifier).sanctionRevoked(7L, 41L);
    }

    @Test void reinstateOnlyWhileSanctionWouldStillRun() {
        var expired = UserSanction.builder().id(40L).user(user).sanctionType("BAN")
                .endsAt(LocalDateTime.now().minusDays(1)).revokedAt(LocalDateTime.now().minusDays(2)).build();
        when(sanctions.findById(40L)).thenReturn(Optional.of(expired));
        assertThat(service.reinstate(40L, 9L, "x", 5L)).isFalse();

        var running = UserSanction.builder().id(41L).user(user).sanctionType("BAN")
                .endsAt(LocalDateTime.now().plusDays(3)).revokedAt(LocalDateTime.now()).build();
        when(sanctions.findById(41L)).thenReturn(Optional.of(running));
        assertThat(service.reinstate(41L, 9L, "x", 5L)).isTrue();
        assertThat(running.getRevokedAt()).isNull();
        verify(events).publishEvent(new UserBanActivatedEvent(7L));
    }

    @Test void assertCanActBlocksSanctionedUsers() {
        when(sanctions.findLatestActiveByUserId(eq(7L), any())).thenReturn(Optional.of(
                UserSanction.builder().sanctionType("MUTE").build()));
        assertThatThrownBy(() -> service.assertCanAct(7L)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN);
            assertThat(e.getMessage()).contains("mute", "vô thời hạn");
        });
        when(sanctions.findLatestActiveByUserId(eq(8L), any())).thenReturn(Optional.empty());
        assertThatCode(() -> service.assertCanAct(8L)).doesNotThrowAnyException();
    }

    @Test void activeSanctionMustBelongToUserAndBeRunning() {
        var running = UserSanction.builder().id(40L).user(user).build();
        when(sanctions.findById(40L)).thenReturn(Optional.of(running));
        assertThat(service.activeSanction(40L, 7L)).isSameAs(running);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.activeSanction(40L, 8L));
        running.setRevokedAt(LocalDateTime.now());
        assertCode(ErrorCode.BAD_REQUEST, () -> service.activeSanction(40L, 7L));
    }
}
