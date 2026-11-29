package com.jlas.billing.service;

import com.jlas.admin.controller.AdminCatalogController;
import com.jlas.admin.controller.AdminPlanController;
import com.jlas.admin.repository.AdminUserRepository;
import com.jlas.admin.service.AdminAuditService;
import com.jlas.admin.service.AdminCatalogService;
import com.jlas.admin.service.AdminPlanService;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.repository.PremiumPlanRepository;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.billing.entity.Coupon;
import com.jlas.billing.entity.CreditPackage;
import com.jlas.billing.repository.BillingPaymentRepository;
import com.jlas.billing.repository.CouponRepository;
import com.jlas.billing.repository.CreditPackageRepository;
import com.jlas.common.GlobalApiExceptionHandler;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminBillingCatalogReport5ApiTest {
    private static final long ADMIN_ID = 7L;
    private static final String SYSTEM_PATH = "/api/admin/system";
    private static final String REASON = "Cập nhật danh mục bán";
    private static final String REASON_BODY = """
            {"reason":"Cập nhật danh mục bán"}
            """;
    private static final String COUPON_BODY = """
            {"code":"SALE10","discountType":"PERCENT","discountValue":10,
             "appliesTo":"ALL","reason":"Cập nhật danh mục bán"}
            """;

    private final PremiumPlanRepository plans = mock(PremiumPlanRepository.class);
    private final CouponRepository coupons = mock(CouponRepository.class);
    private final CreditPackageRepository packs = mock(CreditPackageRepository.class);
    private final BillingPaymentRepository payments = mock(BillingPaymentRepository.class);
    private final AdminUserRepository users = mock(AdminUserRepository.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var plan = new AdminPlanController(new AdminPlanService(plans, users, audit));
        var catalog = new AdminCatalogController(new AdminCatalogService(coupons, packs, payments, users, audit));
        mvc = MockMvcBuilders.standaloneSetup(secured(plan), secured(catalog))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
        var role = List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
        var admin = new UserPrincipal(ADMIN_ID, "admin@example.test", "", role);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(admin, "", role));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FE-134 UTCID02: deactivating a Premium plan updates the active state")
    void deactivatesPremiumPlan() throws Exception {
        var plan = PremiumPlan.builder().id(3L).name("Premium").price(new BigDecimal("20000"))
                .durationDays(30).isActive(true).build();
        when(plans.findById(3L)).thenReturn(Optional.of(plan));

        mvc.perform(post(SYSTEM_PATH + "/premium-plans/{id}/deactivate", 3)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));
        assertFalse(plan.getIsActive());
        verify(audit).record(ADMIN_ID, "PREMIUM_PLAN_DEACTIVATE", "PREMIUM_PLAN", "3", REASON, "SUCCESS",
                Map.of("before", Map.of("active", true), "after", Map.of("active", false)));
    }

    @Test
    @DisplayName("FE-134 UTCID03: SALE10 is created as an active ten percent coupon")
    void createsSale10Coupon() throws Exception {
        when(coupons.saveAndFlush(any(Coupon.class))).thenAnswer(invocation -> {
            Coupon coupon = invocation.getArgument(0);
            coupon.setId(5L);
            assertEquals("SALE10", coupon.getCode());
            assertEquals(new BigDecimal("10"), coupon.getDiscountValue());
            return coupon;
        });

        mvc.perform(post(SYSTEM_PATH + "/coupons").contentType(MediaType.APPLICATION_JSON).content(COUPON_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("SALE10"))
                .andExpect(jsonPath("$.data.discountType").value("PERCENT"))
                .andExpect(jsonPath("$.data.discountValue").value(10))
                .andExpect(jsonPath("$.data.active").value(true));
        verify(coupons).saveAndFlush(any(Coupon.class));
        verify(audit).record(ADMIN_ID, "COUPON_CREATE", "COUPON", "5", REASON, "SUCCESS", Map.of("code", "SALE10"));
    }

    @Test
    @DisplayName("FE-134 UTCID04: updating coupon 999999 returns 404")
    void rejectsUnknownCouponUpdate() throws Exception {
        mvc.perform(put(SYSTEM_PATH + "/coupons/{id}", 999999)
                        .contentType(MediaType.APPLICATION_JSON).content(COUPON_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy mã giảm giá."));
        verify(coupons).findById(999999L);
        verifyNoInteractions(audit, payments);
    }

    @Test
    @DisplayName("FE-134 UTCID05: deactivating an active CP package stops its sale")
    void deactivatesCreditPackage() throws Exception {
        var pack = CreditPackage.builder().id(4L).name("100 CP").price(new BigDecimal("20000"))
                .creditAmount(100).isActive(true).build();
        when(packs.findById(4L)).thenReturn(Optional.of(pack));

        mvc.perform(post(SYSTEM_PATH + "/credit-packages/{id}/deactivate", 4)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));
        assertFalse(pack.getIsActive());
        verify(audit).record(ADMIN_ID, "CREDIT_PACKAGE_ACTIVE", "CREDIT_PACKAGE", "4", REASON,
                "SUCCESS", Map.of("active", false));
    }

    @Test
    @DisplayName("FE-134 UTCID06: deleting CP package 999999 returns 404")
    void rejectsUnknownCreditPackageDeletion() throws Exception {
        mvc.perform(delete(SYSTEM_PATH + "/credit-packages/{id}", 999999)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy gói CP."));
        verify(packs).findById(999999L);
        verifyNoInteractions(audit, payments);
    }

    private Object secured(Object controller) {
        var proxy = new ProxyFactory(controller);
        proxy.setProxyTargetClass(true);
        proxy.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        return proxy.getProxy();
    }
}
