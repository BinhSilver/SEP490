package com.jlas.notification.service;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class NotificationRetentionJobTest {
    @Test void purgesNotificationsOlderThanConfiguredRetention() {
        var notifications = mock(UserNotificationService.class);
        var job = new NotificationRetentionJob(notifications);
        ReflectionTestUtils.setField(job, "retentionDays", 30);
        job.purge();
        var cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(notifications).purgeOlderThan(cutoff.capture());
        assertThat(cutoff.getValue()).isCloseTo(LocalDateTime.now().minusDays(30), within(5, java.time.temporal.ChronoUnit.SECONDS));
    }
}
