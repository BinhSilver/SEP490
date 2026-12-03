package com.jlas.admin.service;

import com.jlas.admin.repository.AdminPaymentRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminPaymentServiceTest {
    private final AdminPaymentRepository payments = mock(AdminPaymentRepository.class);
    private final AdminPaymentService service = new AdminPaymentService(payments);

    private static void assertBadRequest(Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }

    @Test @SuppressWarnings("unchecked")
    void listValidatesFiltersBeforeQuerying() {
        var now = LocalDateTime.of(2026, 12, 3, 12, 0);
        assertBadRequest(() -> service.list(null, "DONE", null, null, null, 0, 20));
        assertBadRequest(() -> service.list(null, null, null, null, "COURSE", 0, 20));
        assertBadRequest(() -> service.list(null, null, now, now.minusDays(1), null, 0, 20));
        verify(payments, never()).findAll(any(Specification.class), any(Pageable.class));

        when(payments.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
        assertThat(service.list("abc", "PAID", now.minusDays(1), now, "PREMIUM", 0, 20)).isEmpty();
        verify(payments).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void detailOfUnknownPaymentIsNotFound() {
        when(payments.findWithUserById(5L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.detail(5L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThat(AdminPaymentService.STATUSES).contains("PAID", "REFUNDED").doesNotContain("DONE");
    }
}
