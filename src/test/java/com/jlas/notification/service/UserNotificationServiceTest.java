package com.jlas.notification.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.notification.entity.UserNotification;
import com.jlas.notification.repository.UserNotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserNotificationServiceTest {
    @Mock UserNotificationRepository notifications;
    @Mock UserRepository users;
    @InjectMocks UserNotificationService service;

    @Test
    void nullRecipientAndDuplicateEventDoNotCreateNotification() {
        service.notifyUser(null, "MISSION", "title", "message", "/goals", "event");
        when(notifications.findByUserIdAndEventKey(7L, "event")).thenReturn(Optional.of(UserNotification.builder().build()));
        service.notifyUser(7L, "MISSION", "title", "message", "/goals", "event");
        verify(notifications, never()).save(any());
        verifyNoInteractions(users);
    }

    @Test
    void notifyStoresRecipientAndAllPayloadFields() {
        User user = User.builder().id(7L).build();
        when(users.getReferenceById(7L)).thenReturn(user);
        service.notifyUser(7L, "MISSION", "title", "message", "/goals", null);
        ArgumentCaptor<UserNotification> saved = ArgumentCaptor.forClass(UserNotification.class);
        verify(notifications).save(saved.capture());
        assertThat(saved.getValue()).satisfies(item -> {
            assertThat(item.getUser()).isSameAs(user);
            assertThat(item.getType()).isEqualTo("MISSION");
            assertThat(item.getTitle()).isEqualTo("title");
            assertThat(item.getMessage()).isEqualTo("message");
            assertThat(item.getTargetUrl()).isEqualTo("/goals");
            assertThat(item.getEventKey()).isNull();
        });
        verify(notifications, never()).findByUserIdAndEventKey(anyLong(), anyString());
    }

    @Test
    void greetingUsesDailyDedupeKeyAndTrimmedName() {
        when(users.getReferenceById(7L)).thenReturn(User.builder().id(7L).build());
        service.greetDaily(7L, "  Aki  ", true);
        ArgumentCaptor<UserNotification> saved = ArgumentCaptor.forClass(UserNotification.class);
        verify(notifications).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo("WELCOME");
        assertThat(saved.getValue().getEventKey()).isEqualTo("WELCOME_" + LocalDate.now());
        assertThat(saved.getValue().getMessage()).contains("Aki");
    }

    @Test
    void feedMapsSecurityNotificationWithoutShowingIpAndCountsUnread() {
        UserNotification item = UserNotification.builder().id(1L).user(User.builder().id(7L).build())
                .type("SECURITY").title("Login").message("New login · IP 2001:db8::1. Check activity")
                .targetUrl("/profile?tab=security").createdAt(LocalDateTime.of(2026, 1, 2, 3, 4)).build();
        when(notifications.findTop50ByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(item));
        when(notifications.countByUserIdAndReadAtIsNull(7L)).thenReturn(1L);
        var feed = service.feed(7L);
        assertThat(feed.getUnreadCount()).isEqualTo(1);
        assertThat(feed.getItems()).hasSize(1);
        assertThat(feed.getItems().getFirst().getMessage()).isEqualTo("New login. Check activity");
        assertThat(feed.getItems().getFirst().getTargetUrl()).isEqualTo("/profile/security/login-alerts");
        assertThat(feed.getItems().getFirst().isRead()).isFalse();
    }

    @Test
    void historyClampsPageAndSizeAndUsesUnreadQuery() {
        when(notifications.findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(eq(7L), any()))
                .thenAnswer(inv -> new PageImpl<UserNotification>(List.of(), inv.getArgument(1), 0));
        var result = service.history(7L, true, -5, 999);
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(50);
        verify(notifications).findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(7L, PageRequest.of(0, 50));
    }

    @Test
    void markReadHonorsOwnershipAndNullMeansAll() {
        UserNotification own = UserNotification.builder().user(User.builder().id(7L).build()).build();
        UserNotification other = UserNotification.builder().user(User.builder().id(8L).build()).build();
        when(notifications.findById(1L)).thenReturn(Optional.of(own));
        when(notifications.findById(2L)).thenReturn(Optional.of(other));
        service.markRead(7L, 1L);
        service.markRead(7L, 2L);
        assertThat(own.getReadAt()).isNotNull();
        assertThat(other.getReadAt()).isNull();
        service.markRead(7L, null);
        verify(notifications).markAllRead(eq(7L), any(LocalDateTime.class));
    }

    @Test
    void purgeAndUnreadCountForwardResults() {
        LocalDateTime cutoff = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(notifications.deleteOlderThan(cutoff)).thenReturn(2);
        when(notifications.countByUserIdAndReadAtIsNull(7L)).thenReturn(3L);
        assertThat(service.purgeOlderThan(cutoff)).isEqualTo(2);
        assertThat(service.unreadCount(7L)).isEqualTo(3);
    }
}
