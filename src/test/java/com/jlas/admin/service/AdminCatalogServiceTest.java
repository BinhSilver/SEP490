package com.jlas.admin.service;

import com.jlas.admin.repository.AdminUserRepository;
import com.jlas.admin.service.AdminCatalogService.CouponInput;
import com.jlas.admin.service.AdminCatalogService.PackageInput;
import com.jlas.billing.entity.Coupon;
import com.jlas.billing.entity.CreditPackage;
import com.jlas.billing.repository.BillingPaymentRepository;
import com.jlas.billing.repository.CouponRepository;
import com.jlas.billing.repository.CreditPackageRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminCatalogServiceTest {
    private static final String REASON = "Khuyến mãi tháng 12";
    @Mock CouponRepository coupons;
    @Mock CreditPackageRepository packages;
    @Mock BillingPaymentRepository payments;
    @Mock AdminUserRepository users;
    @Mock AdminAuditService audit;
    AdminCatalogService service;

    @BeforeEach void setUp() {
        service = new AdminCatalogService(coupons, packages, payments, users, audit);
        when(coupons.findByCode(anyString())).thenReturn(Optional.empty());
        when(coupons.saveAndFlush(any())).thenAnswer(inv -> {
            Coupon c = inv.getArgument(0);
            c.setId(1L);
            return c;
        });
        when(packages.saveAndFlush(any())).thenAnswer(inv -> {
            CreditPackage p = inv.getArgument(0);
            p.setId(2L);
            return p;
        });
    }

    private static CouponInput coupon(String code, String type, String value, String max) {
        return new CouponInput(code, "mô tả", type, new BigDecimal(value), max == null ? null : new BigDecimal(max), null, "ALL",
                null, null, null, null, REASON);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void invalidCouponsAreRejectedAndAudited() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.createCoupon(9L, new CouponInput("SALE10", null, "PERCENT",
                BigDecimal.TEN, null, null, "ALL", null, null, null, null, "abc")));
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, coupon("SALE10", "PERCENT", "101", null)));
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, coupon("SALE10", "PERCENT", "0.5", null)));
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, coupon("SALE10", "FIXED", "1000.50", null)));
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, coupon("SALE10", "FIXED", "1000", "500")));
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, coupon("SALE10", "BOGO", "10", null)));
        var now = LocalDateTime.now();
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, new CouponInput("SALE10", null, "PERCENT", BigDecimal.TEN,
                null, null, "ALL", now, now, null, null, REASON)));
        verify(audit, org.mockito.Mockito.atLeast(6)).recordRejected(eq(9L), eq("COUPON_CREATE"), eq("COUPON"), any(), eq(REASON), anyMap());
        verify(coupons, never()).saveAndFlush(any());
    }

    @Test void duplicateCodeIsRejectedButValidCouponIsCreatedActive() {
        var taken = new Coupon();
        taken.setId(5L);
        when(coupons.findByCode("SALE10")).thenReturn(Optional.of(taken));
        assertCode(ErrorCode.CONFLICT, () -> service.createCoupon(9L, coupon("sale10", "PERCENT", "10", "50000")));
        when(coupons.findByCode("SALE10")).thenReturn(Optional.empty());
        var view = service.createCoupon(9L, coupon(" sale10 ", "PERCENT", "10", "50000"));
        assertThat(view.code()).isEqualTo("SALE10");
        assertThat(view.active()).isTrue();
        verify(audit).record(eq(9L), eq("COUPON_CREATE"), eq("COUPON"), eq("1"), eq(REASON), eq("SUCCESS"), anyMap());
    }

    @Test void usedCouponCannotChangeCodeOrBeDeleted() {
        var existing = new Coupon();
        existing.setId(1L);
        existing.setCode("SALE10");
        existing.setIsActive(true);
        when(coupons.findById(1L)).thenReturn(Optional.of(existing));
        when(payments.countByCoupon_Id(1L)).thenReturn(3L);
        assertCode(ErrorCode.CONFLICT, () -> service.updateCoupon(9L, 1L, coupon("SALE20", "PERCENT", "10", null)));
        assertCode(ErrorCode.CONFLICT, () -> service.deleteCoupon(9L, 1L, REASON));
        assertCode(ErrorCode.CONFLICT, () -> service.activeCoupon(9L, 1L, true, REASON));
        assertThat(service.activeCoupon(9L, 1L, false, REASON).active()).isFalse();
        when(coupons.findById(2L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.deleteCoupon(9L, 2L, REASON));
    }

    @Test void creditPackagesValidatePriceAndUniqueName() {
        assertCode(ErrorCode.CONFLICT, () -> service.createPackage(9L, new PackageInput("Gói 100", null, 100, new BigDecimal("1999"), REASON)));
        assertCode(ErrorCode.CONFLICT, () -> service.createPackage(9L, new PackageInput("Gói 100", null, 0, new BigDecimal("20000"), REASON)));
        var other = new CreditPackage();
        other.setId(5L);
        other.setName("Gói 100");
        when(packages.findAll()).thenReturn(List.of(other));
        assertCode(ErrorCode.CONFLICT, () -> service.createPackage(9L, new PackageInput(" gói 100 ", null, 100, new BigDecimal("20000"), REASON)));
        when(packages.findAll()).thenReturn(List.of());
        var view = service.createPackage(9L, new PackageInput(" Gói 200 ", null, 200, new BigDecimal("40000"), REASON));
        assertThat(view.name()).isEqualTo("Gói 200");
        assertThat(view.active()).isTrue();
    }

    @Test void soldPackageCannotBeDeleted() {
        var sold = new CreditPackage();
        sold.setId(5L);
        sold.setName("Gói 100");
        when(packages.findById(5L)).thenReturn(Optional.of(sold));
        when(payments.countByCreditPackage_Id(5L)).thenReturn(1L);
        assertCode(ErrorCode.CONFLICT, () -> service.deletePackage(9L, 5L, REASON));
        verify(packages, never()).delete(any());
    }
}
