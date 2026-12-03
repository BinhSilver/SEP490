package com.jlas.moderation.credit.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CpAutoPayServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CpAutoPayService service = new CpAutoPayService(jdbc);

    @Test void everyFeatureIsOffByDefault() {
        var today = service.today(7L);
        assertThat(today).containsOnlyKeys("aiCall", "pronunciation", "quickLookup", "shadowingCreate");
        assertThat(today.values()).allMatch(s -> !s.on() && s.cap() == CpAutoPayService.DAILY_CAP);
    }

    @Test void unknownFeatureIsRejected() {
        assertThatThrownBy(() -> service.set(7L, "games", true, 5)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test void turningOnUpdatesOrInsertsWithCostClampedToCap() {
        when(jdbc.update(contains("UPDATE cp_auto_pay"), any(Object[].class))).thenReturn(0);
        service.set(7L, "aiCall", true, 500);
        verify(jdbc).update(contains("UPDATE cp_auto_pay"), eq(100), eq(7L), eq("aiCall"), any(LocalDate.class));
        verify(jdbc).update(contains("INSERT IGNORE INTO cp_auto_pay"), eq(7L), eq("aiCall"), any(LocalDate.class), eq(100));

        when(jdbc.update(contains("UPDATE cp_auto_pay"), any(Object[].class))).thenReturn(1);
        service.set(7L, "pronunciation", true, -3);
        verify(jdbc).update(contains("UPDATE cp_auto_pay"), eq(0), eq(7L), eq("pronunciation"), any(LocalDate.class));
        verify(jdbc, never()).update(contains("INSERT IGNORE INTO cp_auto_pay"), eq(7L), eq("pronunciation"), any(), any());
    }

    @Test void turningOffDeletesTodaysRow() {
        service.set(7L, "quickLookup", false, 0);
        verify(jdbc).update(contains("DELETE FROM cp_auto_pay"), eq(7L), eq("quickLookup"), any(LocalDate.class));
        verify(jdbc, org.mockito.Mockito.times(1)).query(anyString(), any(RowCallbackHandler.class), eq(7L), any(LocalDate.class));
    }
}
