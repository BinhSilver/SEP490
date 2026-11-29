package com.jlas.billing.service;

import com.jlas.auth.entity.Payment;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.PremiumPlanRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.billing.config.PayOsProperties;
import com.jlas.billing.controller.CreditCheckoutController;
import com.jlas.billing.controller.PremiumController;
import com.jlas.billing.entity.Coupon;
import com.jlas.billing.entity.CreditPackage;
import com.jlas.billing.payos.PayOsClient;
import com.jlas.billing.repository.BillingPaymentRepository;
import com.jlas.billing.repository.CouponRepository;
import com.jlas.billing.repository.CreditPackageRepository;
import com.jlas.common.GlobalApiExceptionHandler;
import com.jlas.kaiwa.config.AiCallQuotaProperties;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.notification.service.UserNotificationPort;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BillingCheckoutReport5ApiTest {
    private static final long BUYER_ID = 7L;
    private static final long PLAN_ID = 3L;
    private static final long PACKAGE_ID = 4L;
    private static final long ORDER_CODE = 10831L;
    private static final BigDecimal PRICE = new BigDecimal("20000");
    private static final String CHECKOUT_URL = "https://payos.test/payment/checkout";

    private final BillingPaymentRepository payments = mock(BillingPaymentRepository.class);
    private final PremiumPlanRepository plans = mock(PremiumPlanRepository.class);
    private final CreditPackageRepository packages = mock(CreditPackageRepository.class);
    private final CouponRepository couponRepository = mock(CouponRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PayOsClient payos = mock(PayOsClient.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final User buyer = User.builder().id(BUYER_ID).build();
    private final PremiumPlan plan = PremiumPlan.builder().id(PLAN_ID).name("Premium")
            .price(PRICE).durationDays(30).isActive(true).build();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var checkout = new PremiumCheckoutService(payments, plans, packages,
                new CouponService(couponRepository, payments), mock(UserCreditService.class), users,
                payos, new PayOsProperties("id", "key", "checksum", "https://payos.test", "http://localhost:8080", 15, 3),
                mock(AiCallQuotaProperties.class), mock(UserNotificationPort.class), transactions);
        mvc = MockMvcBuilders.standaloneSetup(new PremiumController(checkout), new CreditCheckoutController(checkout))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
        var role = List.of(new SimpleGrantedAuthority("ROLE_USER"));
        var user = new UserPrincipal(BUYER_ID, "buyer@example.test", "", role);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, "", role));
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FE-130 UTCID02: checkout for an active Premium plan creates a PayOS QR and link")
    void createsPremiumCheckoutLink() throws Exception {
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        stubNewPayment();
        stubCheckoutLink("KOTSU PRM");

        mvc.perform(post("/api/premium/checkout").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planId":3,"couponCode":null}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Đã tạo đơn thanh toán"))
                .andExpect(jsonPath("$.data.productType").value("PREMIUM"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.amount").value(20000))
                .andExpect(jsonPath("$.data.checkoutUrl").value(CHECKOUT_URL))
                .andExpect(jsonPath("$.data.qrCode").value("provider-qr"));
        verify(payos).create(anyLong(), eq(20000L), eq("KOTSU PRM"), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("FE-130 UTCID03: FREE100 immediately grants Premium without a PayOS link")
    void aFullCouponGrantsPremiumImmediately() throws Exception {
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        stubNewPayment();
        when(payments.lockUser(BUYER_ID)).thenReturn(Optional.of(buyer));
        var coupon = Coupon.builder().id(2L).code("FREE100").discountType("PERCENT")
                .discountValue(new BigDecimal("100")).appliesTo("PREMIUM").isActive(true).build();
        when(couponRepository.findByCode("FREE100")).thenReturn(Optional.of(coupon));
        when(couponRepository.lockByCode("FREE100")).thenReturn(Optional.of(coupon));

        mvc.perform(post("/api/premium/checkout").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"planId":3,"couponCode":"FREE100"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.amount").value(0))
                .andExpect(jsonPath("$.data.checkoutUrl").doesNotExist())
                .andExpect(jsonPath("$.data.qrCode").doesNotExist())
                .andExpect(jsonPath("$.data.premiumUntil").exists());
        var saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).saveAndFlush(saved.capture());
        assertEquals("COUPON_FREE", saved.getValue().getResponseCode());
        assertEquals(plan, buyer.getPremiumPlan());
        assertTrue(buyer.getPremiumExpiredAt().isAfter(LocalDateTime.now()));
        verifyNoInteractions(payos);
    }

    @Test
    @DisplayName("FE-130 UTCID05: an inactive Premium plan returns 400")
    void excludesInactivePremiumPlanFromCheckout() throws Exception {
        plan.setIsActive(false);
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(plan));

        mvc.perform(post("/api/premium/checkout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Gói này hiện không bán."));
        verifyNoInteractions(payments, payos);
    }

    @Test
    @DisplayName("FE-130 UTCID08: polling the buyer's order checks PayOS and activates a paid plan")
    void pollsPayOsForOwnPendingOrder() throws Exception {
        var payment = stubOwnPendingPayment();
        when(payments.lockUser(BUYER_ID)).thenReturn(Optional.of(buyer));
        when(payos.fetch(ORDER_CODE)).thenReturn(
                new PayOsClient.RemotePayment(ORDER_CODE, 20000, 20000, "PAID", "bank-reference"));

        mvc.perform(get("/api/premium/orders/{orderCode}", ORDER_CODE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderCode").value((int) ORDER_CODE))
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.premiumUntil").exists());
        verify(payos).fetch(ORDER_CODE);
        assertEquals("00", payment.getResponseCode());
        assertEquals(plan, buyer.getPremiumPlan());
        assertEquals(payment.getPremiumUntil(), buyer.getPremiumExpiredAt());
    }

    @Test
    @DisplayName("FE-130 UTCID10: cancelling a pending order displays the PayOS cancellation")
    void cancelsOwnPendingOrder() throws Exception {
        var payment = stubOwnPendingPayment();
        when(payos.fetch(ORDER_CODE)).thenReturn(
                new PayOsClient.RemotePayment(ORDER_CODE, 20000, 0, "CANCELLED", null));

        mvc.perform(post("/api/premium/orders/{orderCode}/cancel", ORDER_CODE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.checkoutUrl").doesNotExist());
        var payOsCalls = inOrder(payos);
        payOsCalls.verify(payos).cancel(ORDER_CODE, "Nguoi mua huy");
        payOsCalls.verify(payos).fetch(ORDER_CODE);
        assertEquals("CANCELLED", payment.getResponseCode());
    }

    @Test
    @DisplayName("FE-131 UTCID02: checkout for an active CP package creates a PayOS QR and link")
    void createsCreditCheckoutLink() throws Exception {
        when(packages.findById(PACKAGE_ID)).thenReturn(Optional.of(creditPackage(true)));
        stubNewPayment();
        stubCheckoutLink("KOTSU CP");

        mvc.perform(post("/api/credits/checkout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Đã tạo đơn thanh toán"))
                .andExpect(jsonPath("$.data.productType").value("CREDIT"))
                .andExpect(jsonPath("$.data.creditAmount").value(100))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.checkoutUrl").value(CHECKOUT_URL))
                .andExpect(jsonPath("$.data.qrCode").value("provider-qr"));
        verify(payos).create(anyLong(), eq(20000L), eq("KOTSU CP"), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("FE-131 UTCID05: an inactive CP package returns 400")
    void excludesInactiveCreditPackageFromCheckout() throws Exception {
        when(packages.findById(PACKAGE_ID)).thenReturn(Optional.of(creditPackage(false)));

        mvc.perform(post("/api/credits/checkout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":4}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Gói CP này hiện không bán."));
        verifyNoInteractions(payments, payos);
    }

    private void stubNewPayment() {
        when(users.getReferenceById(BUYER_ID)).thenReturn(buyer);
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> {
            Payment payment = invocation.getArgument(0);
            payment.setId(42L);
            return payment;
        });
    }

    private void stubCheckoutLink(String description) {
        when(payos.create(anyLong(), eq(20000L), eq(description), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.CreatedLink("provider-link", CHECKOUT_URL, "provider-qr", "PENDING"));
        when(payments.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Payment stubOwnPendingPayment() {
        var payment = Payment.builder().id(42L).orderCode(Long.toString(ORDER_CODE)).status("PENDING")
                .user(buyer).provider("PAYOS").productType("PREMIUM").premiumPlan(plan).planNameSnapshot("Premium")
                .durationDaysSnapshot(30).amountPaid(PRICE).currency("VND").paymentLinkId("provider-link")
                .checkoutUrl(CHECKOUT_URL).build();
        when(payments.findByProviderAndOrderCodeAndUser_Id("PAYOS", Long.toString(ORDER_CODE), BUYER_ID))
                .thenReturn(Optional.of(payment));
        when(payments.findById(42L)).thenReturn(Optional.of(payment));
        when(payments.findForUpdate(42L)).thenReturn(Optional.of(payment));
        return payment;
    }

    private CreditPackage creditPackage(boolean active) {
        return CreditPackage.builder().id(PACKAGE_ID).name("100 CP").creditAmount(100)
                .price(PRICE).isActive(active).build();
    }
}
