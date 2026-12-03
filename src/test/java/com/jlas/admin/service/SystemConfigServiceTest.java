package com.jlas.admin.service;

import com.jlas.admin.entity.SystemConfig;
import com.jlas.admin.enums.SystemConfigKey;
import com.jlas.admin.repository.SystemConfigRepository;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SystemConfigServiceTest {
    private static final SystemConfigKey KEY = SystemConfigKey.DASHBOARD_RECENT_ACTIONS_LIMIT;
    @Mock SystemConfigRepository configs;
    @Mock UserRepository users;
    @Mock AdminAuditService audit;
    @Mock PlatformTransactionManager transactions;
    @Mock Environment environment;
    SystemConfigService service;

    @BeforeEach
    void setUp() {
        service = new SystemConfigService(configs, users, audit, transactions, environment);
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void valueUsesDefaultAndCachesRepositoryRead() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        assertThat(service.intValue(KEY)).isEqualTo(8);
        assertThat(service.intValue(KEY)).isEqualTo(8);
        verify(configs, times(1)).findById(KEY.key());
    }

    @Test
    void invalidStoredOverrideFallsBackToDefault() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        SystemConfig row = new SystemConfig(KEY.key());
        row.setConfigValue("999");
        when(configs.findById(KEY.key())).thenReturn(Optional.of(row));
        assertThat(service.intValue(KEY)).isEqualTo(8);
    }

    @Test
    void listShowsStoredOverrideAndVersion() {
        SystemConfig row = new SystemConfig(KEY.key());
        row.setConfigValue("12");
        row.setVersion(2L);
        row.setUpdatedBy(User.builder().email("admin@example.com").build());
        when(configs.findAllBy()).thenReturn(List.of(row));
        var view = service.list().stream().filter(item -> item.key().equals(KEY.key())).findFirst().orElseThrow();
        assertThat(view.value()).isEqualTo("12");
        assertThat(view.version()).isEqualTo(3);
        assertThat(view.overridden()).isTrue();
        assertThat(view.updatedBy()).isEqualTo("admin@example.com");
    }

    @Test
    void integrationsMaskConfiguredSecretsAndCheckGeminiFallback() {
        when(environment.getProperty(anyString())).thenAnswer(inv ->
                "GEMINI_API_KEY".equals(inv.getArgument(0)) ? "secret" : null);
        var gemini = service.integrations().stream().filter(item -> item.key().equals("gemini-api-key")).findFirst().orElseThrow();
        assertThat(gemini.configured()).isTrue();
        assertThat(gemini.value()).isEqualTo("********");
        assertThat(service.integrations().stream().filter(item -> item.key().equals("payos.api-key"))
                .findFirst().orElseThrow().value()).isNull();
    }

    @Test
    void updateRejectsMissingReasonVersionUnknownKeyAndInvalidValue() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.update(1L, KEY.key(), 12, 0L, "bad"));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.update(1L, KEY.key(), 12, null, "Valid reason"));
        assertCode(ErrorCode.NOT_FOUND, () -> service.update(1L, "unknown", 12, 0L, "Valid reason"));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.update(1L, KEY.key(), 21, 0L, "Valid reason"));
        verify(audit).recordRejected(eq(1L), eq("CONFIG_UPDATE"), eq("SYSTEM_CONFIG"), eq(KEY.key()),
                eq("Valid reason"), argThat(map -> "21".equals(map.get("attempted"))));
        verifyNoInteractions(configs);
    }

    @Test
    void staleVersionIsConflictAndAuditedAfterTransaction() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        assertCode(ErrorCode.CONFLICT, () -> service.update(1L, KEY.key(), 12, 1L, "Valid reason"));
        verify(audit).recordRejected(eq(1L), eq("CONFIG_UPDATE"), eq("SYSTEM_CONFIG"), eq(KEY.key()), anyString(), anyMap());
        verify(configs, never()).saveAndFlush(any());
    }

    @Test
    void updateNormalizesSavesAndAuditsBeforeAndAfter() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        TransactionSynchronizationManager.initSynchronization();
        when(users.getReferenceById(1L)).thenReturn(User.builder().id(1L).email("admin@example.com").build());
        when(configs.saveAndFlush(any())).thenAnswer(inv -> {
            SystemConfig row = inv.getArgument(0);
            row.setVersion(0L);
            return row;
        });
        var view = service.update(1L, KEY.key(), " 12 ", 0L, "  Valid reason  ");
        assertThat(view.value()).isEqualTo("12");
        assertThat(view.version()).isEqualTo(1);
        ArgumentCaptor<SystemConfig> saved = ArgumentCaptor.forClass(SystemConfig.class);
        verify(configs).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getConfigValue()).isEqualTo("12");
        assertThat(saved.getValue().getUpdatedBy().getId()).isEqualTo(1L);
        verify(audit).record(eq(1L), eq("CONFIG_UPDATE"), eq("SYSTEM_CONFIG"), eq(KEY.key()),
                eq("Valid reason"), eq("SUCCESS"), argThat(map -> "8".equals(map.get("before")) && "12".equals(map.get("after"))));
    }

    @Test
    void resetRejectsAlreadyDefault() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        assertCode(ErrorCode.BAD_REQUEST, () -> service.reset(1L, KEY.key(), 0L, "Valid reason"));
        verify(configs, never()).saveAndFlush(any());
    }

    @Test
    void resetStoresNullOverrideAndKeepsVersionHistory() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        TransactionSynchronizationManager.initSynchronization();
        SystemConfig row = new SystemConfig(KEY.key());
        row.setConfigValue("12");
        row.setVersion(2L);
        when(configs.findById(KEY.key())).thenReturn(Optional.of(row));
        when(users.getReferenceById(1L)).thenReturn(User.builder().id(1L).build());
        when(configs.saveAndFlush(row)).thenAnswer(inv -> { row.setVersion(3L); return row; });
        var view = service.reset(1L, KEY.key(), 3L, "Valid reason");
        assertThat(row.getConfigValue()).isNull();
        assertThat(view.value()).isEqualTo("8");
        assertThat(view.version()).isEqualTo(4);
        verify(audit).record(eq(1L), eq("CONFIG_RESET"), eq("SYSTEM_CONFIG"), eq(KEY.key()), anyString(),
                eq("SUCCESS"), argThat(map -> "12".equals(map.get("before")) && "8".equals(map.get("after"))));
    }

    private static void assertCode(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
