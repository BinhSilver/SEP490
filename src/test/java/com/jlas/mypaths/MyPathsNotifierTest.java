package com.jlas.mypaths;

import com.jlas.notification.service.UserNotificationPort;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MyPathsNotifierTest {
    @SuppressWarnings("unchecked")
    private final ObjectProvider<UserNotificationPort> provider = mock(ObjectProvider.class);
    private final UserNotificationPort port = mock(UserNotificationPort.class);
    private final MyPathsNotifier notifier = new MyPathsNotifier(provider);

    @Test void messagesUseDashboardLinkAndStableEventKeys() {
        when(provider.getIfAvailable()).thenReturn(port);
        notifier.added(7L, "Lộ trình N4", 30, "s1");
        verify(port).notifyUser(7L, "LEARNING_PATHS", "Đã thêm lộ trình",
                "Đã thêm Lộ trình N4. Mỗi ngày tổng khoảng 30 phút.", "/learning/my", "mypaths-added-s1");
        notifier.paceChanged(7L, "Lộ trình N4", LocalDate.of(2027, 3, 5), "s2");
        verify(port).notifyUser(eq(7L), anyString(), eq("Đã đổi nhịp học"), eq("Lộ trình N4 dự kiến xong ngày 05/03/2027."),
                anyString(), eq("mypaths-pace-s2"));
        notifier.idle(7L, "jlpt", "Lộ trình N4", LocalDate.of(2026, 11, 30));
        verify(port).notifyUser(eq(7L), anyString(), anyString(), anyString(), anyString(), eq("mypaths-idle-jlpt-2026-11-30"));
        notifier.finished(7L, "jlpt", "Lộ trình N4", null);
        verify(port).notifyUser(7L, "LEARNING_PATHS", "Chúc mừng bạn đã học xong Lộ trình N4",
                "Bạn đã học xong Lộ trình N4.", "/learning/my", "mypaths-finished-jlpt");
    }

    @Test void paceWithoutFinishDateIsSkipped() {
        when(provider.getIfAvailable()).thenReturn(port);
        notifier.paceChanged(7L, "x", null, "s");
        verify(port, never()).notifyUser(any(), any(), any(), any(), any(), any());
    }

    @Test void missingOrFailingNotificationPortIsIgnored() {
        when(provider.getIfAvailable()).thenReturn(null);
        assertThatCode(() -> notifier.paused(7L, "x", "s")).doesNotThrowAnyException();
        when(provider.getIfAvailable()).thenReturn(port);
        doThrow(new IllegalStateException("db")).when(port).notifyUser(any(), any(), any(), any(), any(), any());
        assertThatCode(() -> notifier.resumed(7L, "x", "bài 3", "s")).doesNotThrowAnyException();
    }
}
