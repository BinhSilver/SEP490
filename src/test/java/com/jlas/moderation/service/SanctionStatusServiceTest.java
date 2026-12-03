package com.jlas.moderation.service;

import com.jlas.moderation.entity.UserSanction;
import com.jlas.moderation.repository.UserSanctionRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SanctionStatusServiceTest {
    private final UserSanctionRepository sanctions = mock(UserSanctionRepository.class);
    private final SanctionStatusService service = new SanctionStatusService(sanctions);

    @AfterEach void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    private void banned(LocalDateTime endsAt) {
        when(sanctions.findActiveByUserIdAndType(eq(7L), eq("BAN"), any())).thenReturn(Optional.of(
                UserSanction.builder().id(3L).endsAt(endsAt).reason("spam").build()));
    }

    @Test void activeBanIsCachedUntilInvalidated() {
        banned(null);
        assertThat(service.activeBan(7L)).get().satisfies(b -> assertThat(b.reason()).isEqualTo("spam"));
        service.activeBan(7L);
        verify(sanctions, times(1)).findActiveByUserIdAndType(eq(7L), eq("BAN"), any());
        service.invalidate(7L);
        service.activeBan(7L);
        verify(sanctions, times(2)).findActiveByUserIdAndType(eq(7L), eq("BAN"), any());
        assertThat(service.activeBan(null)).isEmpty();
    }

    @Test void cachedBanThatHasRunOutIsReloaded() {
        banned(LocalDateTime.now().plusNanos(1_000_000));
        service.activeBan(7L);
        when(sanctions.findActiveByUserIdAndType(eq(7L), eq("BAN"), any())).thenReturn(Optional.empty());
        try { Thread.sleep(5); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        assertThat(service.activeBan(7L)).isEmpty();
    }

    @Test void invalidationInsideTransactionWaitsForCommit() {
        banned(null);
        service.activeBan(7L);
        TransactionSynchronizationManager.initSynchronization();
        service.invalidate(7L);
        service.activeBan(7L);
        verify(sanctions, times(1)).findActiveByUserIdAndType(eq(7L), eq("BAN"), any());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        service.activeBan(7L);
        verify(sanctions, times(2)).findActiveByUserIdAndType(eq(7L), eq("BAN"), any());
    }
}
