package com.jlas.billing.service;

import com.jlas.auth.entity.Payment;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.enums.PlanTier;
import com.jlas.auth.repository.PremiumPlanRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.billing.entity.CreditPackage;
import com.jlas.billing.repository.CreditPackageRepository;
import com.jlas.billing.config.PayOsProperties;
import com.jlas.billing.payos.PayOsClient;
import com.jlas.billing.repository.BillingPaymentRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.kaiwa.config.AiCallQuotaProperties;
import com.jlas.notification.service.UserNotificationPort;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Premium checkout through PayOS without webhooks (JLAS2-49).
 * <p>
 * The buyer's browser never decides anything: the return page and the polling only ask the server to check,
 * and the server reads the order from PayOS itself. Premium is granted while the payment row is locked and
 * still PENDING, so repeated or concurrent checks grant it exactly once. A PAID order only counts when PayOS
 * reports the full amount of this order.
 */
@Service
public class PremiumCheckoutService {
    @Autowired
    private com.jlas.allowance.service.AiAllowanceService allowance;
    static final String PROVIDER = "PAYOS";
    /** PayOS limits the transfer note to 9 characters for bank accounts not linked through PayOS. */
    static final String DESCRIPTION = "KOTSU PRM";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
    private static final DateTimeFormatter DATE_ONLY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Logger log = LoggerFactory.getLogger(PremiumCheckoutService.class);

    private final BillingPaymentRepository payments;
    private final PremiumPlanRepository plans;
    private final CreditPackageRepository packages;
    private final CouponService coupons;
    private final UserCreditService credits;
    private final UserRepository users;
    private final PayOsClient payos;
    private final PayOsProperties properties;
    private final AiCallQuotaProperties quota;
    private final UserNotificationPort notifications;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Autowired
    public PremiumCheckoutService(BillingPaymentRepository payments, PremiumPlanRepository plans, CreditPackageRepository packages,
                                  CouponService coupons, UserCreditService credits, UserRepository users,
                                  PayOsClient payos, PayOsProperties properties, AiCallQuotaProperties quota,
                                  UserNotificationPort notifications, PlatformTransactionManager transactionManager) {
        this(payments, plans, packages, coupons, credits, users, payos, properties, quota, notifications,
                transactionManager, Clock.systemDefaultZone());
    }

    PremiumCheckoutService(BillingPaymentRepository payments, PremiumPlanRepository plans, CreditPackageRepository packages,
                           CouponService coupons, UserCreditService credits, UserRepository users,
                           PayOsClient payos, PayOsProperties properties, AiCallQuotaProperties quota,
                           UserNotificationPort notifications, PlatformTransactionManager transactionManager, Clock clock) {
        this.payments = payments;
        this.plans = plans;
        this.packages = packages;
        this.coupons = coupons;
        this.credits = credits;
        this.users = users;
        this.payos = payos;
        this.properties = properties;
        this.quota = quota;
        this.notifications = notifications;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    void setAllowance(com.jlas.allowance.service.AiAllowanceService allowance) {
        this.allowance = allowance;
    }

    // ── Views ───────────────────────────────────────────────────────────────

    public record PlanView(Long id, String name, String description, BigDecimal price, int durationDays, PlanTier tier) {
    }

    public record CurrentPlan(String planName, PlanTier tier, boolean premiumActive, LocalDateTime expiresAt) {
    }

    /** What Premium actually changes today: the AI conversation allowance (0 monthly = unlimited). */
    public record AiAllowance(double freeDailyMinutes, double freeMonthlyMinutes,
                              double premiumDailyMinutes, double premiumMonthlyMinutes) {
    }

    public record Pricing(List<PlanView> plans, CurrentPlan current, AiAllowance aiCall, boolean paymentsEnabled) {
    }

    public record OrderView(long orderCode, String status, String planName, PlanTier tier, Integer durationDays,
                            BigDecimal amount, String currency, String checkoutUrl, String qrCode,
                            LocalDateTime expiresAt, LocalDateTime createdAt, LocalDateTime paidAt,
                            LocalDateTime premiumUntil, String productType, Integer creditAmount,
                            BigDecimal originalAmount, BigDecimal discountAmount, String couponCode,
                            BigDecimal prorationAmount, Integer prorationExtraDays) {
        static OrderView from(Payment p) {
            return from(p, p.getPremiumPlan() == null ? null : p.getPremiumPlan().getTier());
        }

        static OrderView from(Payment p, PlanTier tier) {
            boolean payable = "PENDING".equals(p.getStatus());
            return new OrderView(Long.parseLong(p.getOrderCode()), p.getStatus(), p.getPlanNameSnapshot(),
                    tier,
                    p.getDurationDaysSnapshot(), p.getAmountPaid(), p.getCurrency(),
                    payable ? p.getCheckoutUrl() : null, payable ? p.getQrCode() : null, p.getExpiresAt(),
                    p.getCreatedAt(), p.getPaidAt(), p.getPremiumUntil(), p.getProductType(),
                    p.getCreditAmountSnapshot(), p.getOriginalAmount() == null ? p.getAmountPaid() : p.getOriginalAmount(),
                    p.getDiscountAmount(), p.getCouponCodeSnapshot(),
                    p.getProrationAmount() == null ? BigDecimal.ZERO : p.getProrationAmount(),
                    p.getProrationExtraDays() == null ? 0 : p.getProrationExtraDays());
        }
    }

    public record ProrationResult(BigDecimal prorationAmount, int extraDays, BigDecimal payable) {
    }

    // ── Queries ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true) // reads the account's current plan (lazy)
    public Pricing pricing(Long userId) {
        List<PlanView> onSale = plans.findAll(Sort.by("durationDays", "price")).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()) && p.getTier() != PlanTier.FREE)
                .map(p -> new PlanView(p.getId(), p.getName(), p.getDescription(), p.getPrice(), p.getDurationDays(), p.getTier()))
                .toList();
        CurrentPlan current = userId == null ? null : users.findById(userId).map(this::current).orElse(null);
        return new Pricing(onSale, current, new AiAllowance(quota.freeDailyMinutes(), quota.freeMonthlyMinutes(),
                quota.premiumDailyMinutes(), quota.premiumMonthlyMinutes()), properties.configured());
    }

    public List<OrderView> history(Long userId) {
        return payments.findTop50ByUser_IdOrderByCreatedAtDescIdDesc(userId).stream().map(OrderView::from).toList();
    }

    public record PackageView(Long id, String name, String description, int creditAmount, BigDecimal price) { }
    public record CreditPricing(List<PackageView> packages, Long balance, boolean paymentsEnabled) { }

    public CreditPricing creditPricing(Long userId) {
        return new CreditPricing(packages.findAll(Sort.by("price", "id")).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()))
                .map(p -> new PackageView(p.getId(), p.getName(), p.getDescription(), p.getCreditAmount(), p.getPrice()))
                .toList(), userId == null ? null : credits.balance(userId), properties.configured());
    }

    public record CouponPreview(String code, BigDecimal originalAmount, BigDecimal discountAmount, BigDecimal finalAmount,
                                BigDecimal prorationAmount, int extraDays) { }

    @Transactional(readOnly = true)
    public CouponPreview preview(Long userId, String code, String productType, Long productId) {
        return preview(userId, code, productType, productId, false);
    }

    private CouponPreview preview(Long userId, String code, String productType, Long productId, boolean replacingSameCoupon) {
        if ("PREMIUM".equals(productType)) {
            PremiumPlan plan = plans.findById(productId)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy gói Premium."));
            if (!Boolean.TRUE.equals(plan.getIsActive()) || plan.getTier() == PlanTier.FREE) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "Gói này hiện không bán.");
            }
            BigDecimal amount = plan.getPrice();
            vnd(amount);
            LocalDateTime now = now();
            User user = userId == null ? null : users.findById(userId).orElse(null);
            PlanTier currentTier = PremiumAccess.tier(user, now);
            if (currentTier == PlanTier.PRO && plan.getTier() == PlanTier.PLUS) {
                throw downgradeBlocked(user.getPremiumExpiredAt());
            }
            var q = replacingSameCoupon ? coupons.quoteForReuse(code, productType, amount, userId)
                    : coupons.preview(code, productType, amount, userId);
            if (currentTier == PlanTier.PLUS && plan.getTier() == PlanTier.PRO) {
                ProrationResult upgrade = calculateUpgrade(userId, plan, q.finalAmount(), now);
                return new CouponPreview(q.code(), q.originalAmount(), q.discountAmount(), upgrade.payable(),
                        upgrade.prorationAmount(), upgrade.extraDays());
            }
            return new CouponPreview(q.code(), q.originalAmount(), q.discountAmount(), q.finalAmount(),
                    BigDecimal.ZERO, 0);
        } else if ("CREDIT".equals(productType)) {
            CreditPackage p = packages.findById(productId)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy gói CP."));
            if (!Boolean.TRUE.equals(p.getIsActive())) throw new ApiException(ErrorCode.BAD_REQUEST, "Gói này hiện không bán.");
            BigDecimal amount = p.getPrice();
            vnd(amount);
            var q = replacingSameCoupon ? coupons.quoteForReuse(code, productType, amount, userId)
                    : coupons.preview(code, productType, amount, userId);
            return new CouponPreview(q.code(), q.originalAmount(), q.discountAmount(), q.finalAmount(),
                    BigDecimal.ZERO, 0);
        } else {
            throw new ApiException(ErrorCode.BAD_REQUEST, "Loại sản phẩm không hợp lệ.");
        }
    }

    /** Tính phần trừ từ các đơn Plus còn hiệu lực (chưa tiêu thụ cho lần nâng gói nào) khi nâng sang Pro. */
    public BigDecimal calculatePlusProration(Long userId, LocalDateTime now) {
        if (userId == null) return BigDecimal.ZERO;
        return sumPlusProration(payments.findActivePaidPlusOrders(userId, now), now);
    }

    private static BigDecimal sumPlusProration(List<Payment> activePlusOrders, LocalDateTime now) {
        if (activePlusOrders == null || activePlusOrders.isEmpty()) return BigDecimal.ZERO;
        LocalDate today = now.toLocalDate();
        BigDecimal total = BigDecimal.ZERO;
        for (Payment p : activePlusOrders) {
            if (p.getProratedByPaymentId() != null
                    || p.getAmountPaid() == null || p.getAmountPaid().signum() <= 0
                    || p.getDurationDaysSnapshot() == null || p.getDurationDaysSnapshot() <= 0
                    || p.getPremiumUntil() == null) {
                continue;
            }
            int duration = p.getDurationDaysSnapshot();
            LocalDate startDate = p.getPremiumUntil().minusDays(duration).toLocalDate();
            LocalDate endDate = p.getPremiumUntil().toLocalDate();
            LocalDate effectiveStart = today.isAfter(startDate) ? today : startDate;
            long remainingDays = Math.max(0L, Math.min((long) duration, ChronoUnit.DAYS.between(effectiveStart, endDate)));
            if (remainingDays <= 0) continue;
            BigDecimal credit = p.getAmountPaid()
                    .multiply(BigDecimal.valueOf(remainingDays))
                    .divide(BigDecimal.valueOf(duration), 0, RoundingMode.FLOOR);
            total = total.add(credit);
        }
        return total;
    }

    ProrationResult calculateUpgrade(Long userId, PremiumPlan proPlan, BigDecimal afterCoupon, LocalDateTime now) {
        BigDecimal proration = calculatePlusProration(userId, now);
        return applyProration(afterCoupon, proration, proPlan);
    }

    static ProrationResult applyProration(BigDecimal afterCoupon, BigDecimal proration, PremiumPlan proPlan) {
        BigDecimal rawPayable = afterCoupon.subtract(proration);
        if (rawPayable.signum() <= 0) {
            BigDecimal excess = proration.subtract(afterCoupon);
            int extraDays = excess.signum() > 0
                    ? excess.multiply(BigDecimal.valueOf(proPlan.getDurationDays()))
                            .divide(proPlan.getPrice(), 0, RoundingMode.FLOOR)
                            .intValueExact()
                    : 0;
            return new ProrationResult(proration, extraDays, BigDecimal.ZERO);
        }
        if (rawPayable.compareTo(CouponService.MIN_PAYABLE) < 0) {
            // PayOS cần tối thiểu 2.000đ: phần còn lại nhỏ hơn 2.000đ làm tròn về 0đ để cấp ngay.
            return new ProrationResult(proration, 0, BigDecimal.ZERO);
        }
        return new ProrationResult(proration, 0, rawPayable);
    }

    /** Reads an order of this buyer; a pending one is first checked with PayOS (throttled). */
    public OrderView order(Long userId, long orderCode) {
        Payment payment = owned(userId, orderCode);
        LocalDateTime now = now();
        if ("PENDING".equals(payment.getStatus()) && (payment.getCheckedAt() == null
                || payment.getCheckedAt().isBefore(now.minusSeconds(properties.checkThrottleSeconds())))) {
            try {
                check(payment.getId());
            } catch (ApiException exception) {
                // PayOS unreachable for a moment: keep showing the pending order, the next poll retries.
                log.info("PayOS check of {} failed: {}", orderCode, exception.getMessage());
            }
            payment = owned(userId, orderCode);
        }
        return OrderView.from(payment);
    }

    // ── Commands ────────────────────────────────────────────────────────────

    /** Opens a PayOS order for an active plan, or returns the buyer's still-payable order for it. */
    public OrderView start(Long userId, Long planId) {
        return start(userId, planId, null);
    }

    public OrderView start(Long userId, Long planId, String couponCode) {
        PremiumPlan plan = planId == null ? null : plans.findById(planId).orElse(null);
        if (plan == null || !Boolean.TRUE.equals(plan.getIsActive()) || plan.getTier() == PlanTier.FREE) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "Gói này hiện không bán.");
        }
        vnd(plan.getPrice());
        String normalized = CouponService.normalize(couponCode);
        LocalDateTime now = now();

        record PreCheck(boolean initiallyUpgrade, Payment reusable) { }
        PreCheck preCheck = tx.execute(status -> {
            User snapshotUser = users.findById(userId)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy người dùng."));
            PlanTier initialTier = PremiumAccess.tier(snapshotUser, now);
            if (initialTier == PlanTier.PRO && plan.getTier() == PlanTier.PLUS) {
                throw downgradeBlocked(snapshotUser.getPremiumExpiredAt());
            }
            if (initialTier == PlanTier.PLUS && plan.getTier() == PlanTier.PRO) {
                // Nếu đã có đơn nâng gói khớp giá và proration đang chờ thì dùng lại, không huỷ.
                var reuseCheck = coupons.quoteForReuse(normalized, "PREMIUM", plan.getPrice(), userId);
                ProrationResult calc = calculateUpgrade(userId, plan, reuseCheck.finalAmount(), now);
                Payment match = findReusableMatch(userId, planId, now, reuseCheck.code(),
                        calc.payable(), calc.prorationAmount(), calc.extraDays());
                return new PreCheck(true, match);
            }
            return new PreCheck(false, null);
        });
        if (preCheck.reusable() != null) {
            return finishOrder(preCheck.reusable());
        }
        boolean initiallyUpgrade = preCheck.initiallyUpgrade();

        record StartOutcome(Payment payment, boolean isUpgrade, boolean reused) { }
        StartOutcome outcome = tx.execute(status -> {
            User user = payments.lockUser(userId)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy người dùng."));
            LocalDateTime txNow = now();
            PlanTier currentTier = PremiumAccess.tier(user, txNow);
            if (currentTier == PlanTier.PRO && plan.getTier() == PlanTier.PLUS) {
                throw downgradeBlocked(user.getPremiumExpiredAt());
            }
            if (initiallyUpgrade && currentTier == PlanTier.PRO) {
                throw new ApiException(ErrorCode.CONFLICT,
                        "Đơn Pro trước đó của bạn vừa thanh toán thành công. Vui lòng tải lại trang.");
            }
            boolean isUpgrade = currentTier == PlanTier.PLUS && plan.getTier() == PlanTier.PRO;
            var reuseQuote = coupons.quoteForReuse(normalized, "PREMIUM", plan.getPrice(), userId);
            ProrationResult reuseUpgrade = isUpgrade
                    ? calculateUpgrade(userId, plan, reuseQuote.finalAmount(), txNow)
                    : new ProrationResult(BigDecimal.ZERO, 0, reuseQuote.finalAmount());
            Payment reusable = findReusableMatch(userId, planId, txNow, reuseQuote.code(),
                    reuseUpgrade.payable(), reuseUpgrade.prorationAmount(), reuseUpgrade.extraDays());
            if (reusable != null) {
                return new StartOutcome(reusable, isUpgrade, true);
            }
            var quote = coupons.reserve(normalized, "PREMIUM", plan.getPrice(), userId);
            ProrationResult upgrade = isUpgrade
                    ? calculateUpgrade(userId, plan, quote.finalAmount(), txNow)
                    : new ProrationResult(BigDecimal.ZERO, 0, quote.finalAmount());
            Payment opened = openOrder(userId, plan, null, quote, upgrade.payable(),
                    upgrade.prorationAmount(), upgrade.extraDays(), txNow);
            if (upgrade.payable().signum() == 0) {
                grant(opened, null, txNow);
            }
            return new StartOutcome(opened, isUpgrade, false);
        });
        OrderView view = finishOrder(outcome.payment());
        if (outcome.isUpgrade() && !outcome.reused()) {
            // Chỉ huỷ các đơn PREMIUM đang chờ khác SAU KHI đơn nâng gói mới đã mở/cấp thành công (và loại trừ chính nó).
            cancelOtherPendingPremiumOrders(userId, outcome.payment().getId());
        }
        return view;
    }

    private OrderView finishOrder(Payment payment) {
        if ("PAID".equals(payment.getStatus())) return OrderView.from(payment);
        if (payment.getCheckoutUrl() != null) return OrderView.from(payment);
        return createLink(payment, DESCRIPTION);
    }

    private Payment findReusableMatch(Long userId, Long planId, LocalDateTime now, String couponCode,
                                      BigDecimal payable, BigDecimal prorationAmount, int extraDays) {
        return payments.findReusable(PROVIDER, userId, planId, now.plusMinutes(1)).stream()
                .filter(p -> p.getAmountPaid().compareTo(payable) == 0
                        && safeMoney(p.getProrationAmount()).compareTo(prorationAmount) == 0
                        && safeInt(p.getProrationExtraDays()) == extraDays
                        && Objects.equals(p.getCouponCodeSnapshot(), couponCode))
                .findFirst()
                .orElse(null);
    }

    private void cancelOtherPendingPremiumOrders(Long userId, Long excludePaymentId) {
        for (Payment pending : payments.findPendingPremium(PROVIDER, userId)) {
            if (Objects.equals(pending.getId(), excludePaymentId)) continue;
            if (pending.getCheckoutUrl() != null || pending.getPaymentLinkId() != null) {
                try {
                    cancel(userId, Long.parseLong(pending.getOrderCode()));
                } catch (ApiException exception) {
                    log.info("Could not cancel pending order {} after upgrade: {}",
                            pending.getOrderCode(), exception.getMessage());
                }
            } else {
                tx.executeWithoutResult(status -> payments.findForUpdate(pending.getId()).ifPresent(locked -> {
                    if ("PENDING".equals(locked.getStatus())) {
                        locked.setStatus("CANCELLED");
                        locked.setResponseCode("CANCELLED");
                    }
                }));
            }
        }
    }

    public OrderView startCredit(Long userId, Long packageId, String couponCode) {
        CreditPackage pack = packageId == null ? null : packages.findById(packageId).orElse(null);
        if (pack == null || !Boolean.TRUE.equals(pack.getIsActive()))
            throw new ApiException(ErrorCode.BAD_REQUEST, "Gói CP này hiện không bán.");
        vnd(pack.getPrice());
        String normalized = CouponService.normalize(couponCode);
        LocalDateTime now = now();
        Payment payment = tx.execute(status -> {
            var reuseQuote = coupons.quoteForReuse(normalized, "CREDIT", pack.getPrice(), userId);
            var reusable = payments.findReusableCredit(PROVIDER, userId, packageId, now.plusMinutes(1)).stream()
                    .filter(p -> p.getAmountPaid().compareTo(reuseQuote.finalAmount()) == 0
                            && Objects.equals(p.getCouponCodeSnapshot(), reuseQuote.code())).findFirst();
            if (reusable.isPresent()) return reusable.get();
            var quote = coupons.reserve(normalized, "CREDIT", pack.getPrice(), userId);
            Payment opened = openOrder(userId, null, pack, quote, quote.finalAmount(), BigDecimal.ZERO, 0, now);
            if (quote.finalAmount().signum() == 0) grantCredit(opened, null, now);
            return opened;
        });
        if ("PAID".equals(payment.getStatus())) return OrderView.from(payment);
        if (payment.getCheckoutUrl() != null) return OrderView.from(payment);
        return createLink(payment, "KOTSU CP");
    }

    private OrderView createLink(Payment payment, String description) {
        long amount = vnd(payment.getAmountPaid());
        long orderCode = Long.parseLong(payment.getOrderCode());
        String page = properties.appBaseUrl() + "/premium/checkout/" + orderCode;
        PayOsClient.CreatedLink link;
        try {
            link = payos.create(orderCode, amount, description, page, page + "?cancel=1",
                    Instant.now().plusSeconds(properties.linkTtlMinutes() * 60L).getEpochSecond());
        } catch (ApiException exception) {
            payment.setStatus("FAILED");
            payment.setResponseCode("CREATE_FAILED");
            payments.save(payment);
            throw exception;
        }
        PlanTier tier = payment.getPremiumPlan() == null ? null : payment.getPremiumPlan().getTier();
        payment.setPaymentLinkId(link.paymentLinkId());
        payment.setCheckoutUrl(link.checkoutUrl());
        payment.setQrCode(link.qrCode());
        return OrderView.from(payments.save(payment), tier);
    }

    /** The buyer gives up: cancel at PayOS, then settle from PayOS's answer (it may already be paid). */
    public OrderView cancel(Long userId, long orderCode) {
        Payment payment = owned(userId, orderCode);
        if (!"PENDING".equals(payment.getStatus())) return OrderView.from(payment);
        try {
            payos.cancel(orderCode, "Nguoi mua huy");
        } catch (ApiException exception) {
            log.info("PayOS cancel of {} failed, checking its status instead: {}", orderCode, exception.getMessage());
        }
        check(payment.getId());
        return OrderView.from(owned(userId, orderCode));
    }

    /** Replace a pending PayOS link only after the coupon is valid for its product. */
    public OrderView applyCoupon(Long userId, long orderCode, String code) {
        Payment payment = owned(userId, orderCode);
        if (!"PENDING".equals(payment.getStatus())) return OrderView.from(payment);
        String normalized = CouponService.normalize(code);
        if (normalized == null) throw new ApiException(ErrorCode.BAD_REQUEST, "Vui lòng nhập mã giảm giá.");
        boolean credit = "CREDIT".equals(payment.getProductType());
        Long productId = credit ? payment.getCreditPackage().getId() : payment.getPremiumPlan().getId();
        preview(userId, normalized, payment.getProductType(), productId,
                normalized.equals(payment.getCouponCodeSnapshot()) && payment.getExpiresAt() != null
                        && payment.getExpiresAt().isAfter(now()));

        OrderView cancelled = cancel(userId, orderCode);
        if ("PAID".equals(cancelled.status())) return cancelled;
        if (!"CANCELLED".equals(cancelled.status()) && !"EXPIRED".equals(cancelled.status()))
            throw new ApiException(ErrorCode.CONFLICT, "Không thể đổi mã giảm giá cho đơn này. Vui lòng tải lại trang.");
        return credit ? startCredit(userId, productId, normalized) : start(userId, productId, normalized);
    }

    /** Server-side polling for buyers who closed the page: asks PayOS about pending orders. */
    @Scheduled(fixedDelayString = "${payos.reconcile-delay-ms:60000}", initialDelayString = "${payos.reconcile-delay-ms:60000}")
    public void reconcile() {
        if (!properties.configured()) return;
        LocalDateTime now = now();
        for (Long id : payments.findDueForCheck(PROVIDER, now.minusSeconds(20), now.minusSeconds(30), Limit.of(20))) {
            try {
                check(id);
            } catch (RuntimeException exception) {
                log.warn("PayOS check of payment {} failed: {}", id, exception.getMessage());
            }
        }
    }

    /** Reads the order from PayOS and applies the result while the payment row is locked. */
    void check(Long paymentId) {
        Payment current = payments.findById(paymentId).orElseThrow();
        if (!"PENDING".equals(current.getStatus())) return; // settled: no need to ask PayOS again
        String orderCode = current.getOrderCode();
        PayOsClient.RemotePayment remote = payos.fetch(Long.parseLong(orderCode));
        tx.executeWithoutResult(status -> {
            Payment payment = payments.findForUpdate(paymentId).orElseThrow();
            if (!"PENDING".equals(payment.getStatus())) return; // already settled: never grant twice
            LocalDateTime now = now();
            payment.setCheckedAt(now);
            long amount = vnd(payment.getAmountPaid());
            switch (remote.status()) {
                case "PAID" -> {
                    if (remote.amount() == amount && remote.amountPaid() >= amount) {
                        if ("CREDIT".equals(payment.getProductType())) grantCredit(payment, remote.reference(), now);
                        else grant(payment, remote.reference(), now);
                    } else {
                        log.warn("PayOS order {} is PAID with amount {}/{} but expected {}", orderCode,
                                remote.amountPaid(), remote.amount(), amount);
                        payment.setStatus("FAILED");
                        payment.setResponseCode("AMOUNT_MISMATCH");
                    }
                }
                case "CANCELLED" -> {
                    payment.setStatus("CANCELLED");
                    payment.setResponseCode("CANCELLED");
                }
                case "EXPIRED" -> {
                    payment.setStatus("EXPIRED");
                    payment.setResponseCode("EXPIRED");
                }
                default -> { /* PENDING / PROCESSING: keep waiting */ }
            }
        });
    }

    private void grant(Payment payment, String bankReference, LocalDateTime now) {
        User user = payments.lockUser(payment.getUser().getId()).orElseThrow();
        PlanTier currentTier = PremiumAccess.tier(user, now);
        PremiumPlan orderPlan = payment.getPremiumPlan();
        PlanTier orderTier = orderPlan.getTier();
        BigDecimal proration = safeMoney(payment.getProrationAmount());
        int extraDays = safeInt(payment.getProrationExtraDays());
        boolean wasUpgradeOrder = proration.signum() > 0 || extraDays > 0;

        LocalDateTime until;
        PremiumPlan nextPlan;
        PlanTier activateTier = null;

        if (currentTier == PlanTier.PLUS && orderTier == PlanTier.PRO) {
            // Tính lại phần Plus còn hiệu lực (chưa tiêu thụ) lúc cấp để không làm mất ngày Plus mới mua sau khi mở đơn Pro.
            List<Payment> activePlusOrders = payments.findActivePaidPlusOrders(user.getId(), now);
            BigDecimal currentProration = sumPlusProration(activePlusOrders, now);
            BigDecimal diff = currentProration.subtract(proration);
            int latePlusExtraDays = 0;
            if (diff.signum() > 0) {
                latePlusExtraDays = convertAmountToDays(diff, orderPlan);
                log.warn("Upgrade order {} (user {}) found extra PLUS value {} VND at grant time (quoted {} VND): adding {} PRO days",
                        payment.getOrderCode(), user.getId(), currentProration, proration, latePlusExtraDays);
                if (latePlusExtraDays > 0) {
                    payment.setProrationExtraDays(extraDays + latePlusExtraDays);
                }
            }
            for (Payment consumed : activePlusOrders) {
                if (consumed.getProratedByPaymentId() == null) {
                    consumed.setProratedByPaymentId(payment.getId());
                }
            }
            // Nâng gói từ Plus lên Pro: hiệu lực Pro ngay + ngày dư quy đổi (không cộng nối hạn Plus cũ).
            until = now.plusDays(payment.getDurationDaysSnapshot() + (long) extraDays + (long) latePlusExtraDays);
            nextPlan = orderPlan;
            activateTier = PlanTier.PRO;
        } else if (currentTier == PlanTier.PRO && orderTier == PlanTier.PLUS) {
            // Tiền về muộn: đơn Plus cũ được trả khi Pro đang còn hạn -> quy amount_paid ra ngày Pro.
            PremiumPlan refPlan = referencePlanForConversion(user.getPremiumPlan(), PlanTier.PRO);
            int convertedDays = convertAmountToDays(payment.getAmountPaid(), refPlan);
            until = user.getPremiumExpiredAt().plusDays(convertedDays);
            nextPlan = user.getPremiumPlan();
            log.warn("Late PLUS order {} paid while PRO active (user {}): converted {} VND to {} PRO days (refPlan={})",
                    payment.getOrderCode(), user.getId(), payment.getAmountPaid(), convertedDays,
                    refPlan == null ? null : refPlan.getName());
        } else if (wasUpgradeOrder && currentTier == PlanTier.FREE) {
            // Tiền về muộn: đơn nâng gói được trả sau khi Plus đã hết hạn -> quy amount_paid ra ngày Pro, không trừ lại.
            boolean couponCoveredAll = payment.getAmountPaid().signum() == 0
                    && payment.getOriginalAmount() != null
                    && payment.getDiscountAmount() != null
                    && payment.getDiscountAmount().compareTo(payment.getOriginalAmount()) >= 0;
            int convertedDays = couponCoveredAll
                    ? payment.getDurationDaysSnapshot()
                    : convertAmountToDays(payment.getAmountPaid(), orderPlan);
            until = convertedDays > 0 ? now.plusDays(convertedDays) : now;
            nextPlan = convertedDays > 0 ? orderPlan : user.getPremiumPlan();
            activateTier = convertedDays > 0 ? PlanTier.PRO : null;
            log.warn("Late upgrade order {} paid after PLUS expired (user {}): converted {} VND to {} PRO days",
                    payment.getOrderCode(), user.getId(), payment.getAmountPaid(), convertedDays);
        } else if (wasUpgradeOrder && currentTier == PlanTier.PRO) {
            // Tiền về muộn: đơn nâng gói được trả khi user đã là Pro -> quy amount_paid ra ngày Pro, không cộng lại extraDays.
            PremiumPlan refPlan = referencePlanForConversion(user.getPremiumPlan(), PlanTier.PRO);
            int convertedDays = convertAmountToDays(payment.getAmountPaid(), refPlan);
            until = user.getPremiumExpiredAt().plusDays(convertedDays);
            nextPlan = user.getPremiumPlan();
            log.warn("Late upgrade order {} paid while already PRO (user {}): converted {} VND to {} PRO days (refPlan={})",
                    payment.getOrderCode(), user.getId(), payment.getAmountPaid(), convertedDays,
                    refPlan == null ? null : refPlan.getName());
        } else {
            // Cùng bậc hoặc kích hoạt mới từ FREE: cộng nối ngày nếu đang còn hạn, tính từ now nếu hết hạn/FREE.
            boolean active = currentTier.isPaid();
            until = (active ? user.getPremiumExpiredAt() : now).plusDays(payment.getDurationDaysSnapshot());
            nextPlan = orderPlan;
            if (!active) {
                activateTier = orderTier;
            }
        }

        user.setPremiumPlan(nextPlan);
        user.setPremiumExpiredAt(until);
        if (activateTier != null && allowance != null) {
            allowance.activate(user, activateTier, now);
        }
        payment.setStatus("PAID");
        boolean free = payment.getAmountPaid().signum() == 0;
        boolean couponUsed = payment.getCouponCodeSnapshot() != null || safeMoney(payment.getDiscountAmount()).signum() > 0;
        payment.setResponseCode(free ? (couponUsed ? "COUPON_FREE" : "PRORATION_FREE") : "00");
        payment.setPaidAt(now);
        // PayOS's payment link id is unique per order (the column is unique); the bank reference is only logged.
        payment.setProviderTransactionId(free ? ((couponUsed ? "COUPON-" : "PRORATION-") + payment.getOrderCode()) : payment.getPaymentLinkId());
        if (free) log.info("Zero-amount order {} granted ({})", payment.getOrderCode(), payment.getResponseCode());
        else log.info("PayOS order {} paid, bank reference {}", payment.getOrderCode(), bankReference);
        payment.setPremiumUntil(until);
        String tierLabel = nextPlan == null ? "Premium" : nextPlan.getTier().labelVi();
        notifications.notifyUser(user.getId(), "PREMIUM",
                free ? "Đã kích hoạt gói " + tierLabel : "Thanh toán thành công",
                "Gói " + tierLabel + " (" + payment.getPlanNameSnapshot() + ") có hiệu lực đến " + DATE.format(until) + ".",
                "/premium/billing", "PREMIUM_PAID_" + payment.getOrderCode());
    }

    private PremiumPlan referencePlanForConversion(PremiumPlan currentPlan, PlanTier targetTier) {
        if (currentPlan != null && Boolean.TRUE.equals(currentPlan.getIsActive())
                && currentPlan.getTier() == targetTier && currentPlan.getPrice() != null
                && currentPlan.getPrice().signum() > 0) {
            return currentPlan;
        }
        List<PremiumPlan> activeOfTier = plans.findByTierAndIsActiveTrueOrderByDurationDaysAscPriceAsc(targetTier);
        return activeOfTier.isEmpty() ? currentPlan : activeOfTier.getFirst();
    }

    static int convertAmountToDays(BigDecimal amount, PremiumPlan referencePlan) {
        if (amount == null || amount.signum() <= 0 || referencePlan == null
                || referencePlan.getPrice() == null || referencePlan.getPrice().signum() <= 0
                || referencePlan.getDurationDays() == null || referencePlan.getDurationDays() <= 0) {
            return 0;
        }
        int floored = amount.multiply(BigDecimal.valueOf(referencePlan.getDurationDays()))
                .divide(referencePlan.getPrice(), 0, RoundingMode.FLOOR)
                .intValueExact();
        return Math.max(1, floored);
    }

    private void grantCredit(Payment payment, String bankReference, LocalDateTime now) {
        credits.earn(payment.getUser().getId(), payment.getCreditAmountSnapshot(), CreditReason.CREDIT_PURCHASE,
                "PAYMENT", payment.getId(), "Mua " + payment.getCreditAmountSnapshot() + " CP");
        payment.setStatus("PAID");
        boolean free = payment.getAmountPaid().signum() == 0;
        payment.setResponseCode(free ? "COUPON_FREE" : "00");
        payment.setPaidAt(now);
        payment.setProviderTransactionId(free ? "COUPON-" + payment.getOrderCode() : payment.getPaymentLinkId());
        if (free) log.info("Coupon CP order {} granted", payment.getOrderCode());
        else log.info("PayOS CP order {} paid, bank reference {}", payment.getOrderCode(), bankReference);
        notifications.notifyUser(payment.getUser().getId(), "CREDIT", "Đã cộng " + payment.getCreditAmountSnapshot() + " CP",
                (free ? "Đã áp dụng mã giảm giá cho gói " : "Thanh toán gói ") + payment.getPlanNameSnapshot()
                        + (free ? "." : " thành công."),
                "/premium/billing", "CREDIT_PAID_" + payment.getOrderCode());
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private Payment openOrder(Long userId, PremiumPlan plan, CreditPackage pack, CouponService.Quote quote,
                              BigDecimal payable, BigDecimal prorationAmount, int extraDays, LocalDateTime now) {
        for (int attempt = 0; ; attempt++) {
            // Unique per provider (DB key); millisecond-based, well under PayOS's 2^53 order code limit.
            long orderCode = (System.currentTimeMillis() % 1_000_000_000_000L) * 100
                    + ThreadLocalRandom.current().nextInt(100);
            try {
                return payments.saveAndFlush(Payment.builder().user(users.getReferenceById(userId)).premiumPlan(plan)
                        .productType(plan == null ? "CREDIT" : "PREMIUM").creditPackage(pack)
                        .creditAmountSnapshot(pack == null ? null : pack.getCreditAmount())
                        .coupon(quote.coupon()).couponCodeSnapshot(quote.code())
                        .originalAmount(quote.originalAmount()).discountAmount(quote.discountAmount())
                        .prorationAmount(prorationAmount == null ? BigDecimal.ZERO : prorationAmount)
                        .prorationExtraDays(Math.max(0, extraDays))
                        .provider(PROVIDER).orderCode(Long.toString(orderCode)).status("PENDING")
                        .amountPaid(payable).currency("VND").planNameSnapshot(plan == null ? pack.getName() : plan.getName())
                        .durationDaysSnapshot(plan == null ? null : plan.getDurationDays())
                        .expiresAt(now.plusMinutes(properties.linkTtlMinutes())).build());
            } catch (DataIntegrityViolationException duplicate) {
                if (attempt >= 2) throw duplicate;
            }
        }
    }

    private Payment owned(Long userId, long orderCode) {
        return payments.findByProviderAndOrderCodeAndUser_Id(PROVIDER, Long.toString(orderCode), userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy đơn thanh toán."));
    }

    private CurrentPlan current(User user) {
        LocalDateTime now = now();
        PlanTier tier = PremiumAccess.tier(user, now);
        boolean active = tier.isPaid();
        return new CurrentPlan(active ? user.getPremiumPlan().getName() : null, tier, active,
                active ? user.getPremiumExpiredAt() : null);
    }

    private static ApiException downgradeBlocked(LocalDateTime expiresAt) {
        return new ApiException(ErrorCode.PREMIUM_DOWNGRADE_BLOCKED,
                "Gói Pro của bạn còn hạn đến " + DATE_ONLY.format(expiresAt) + ". Bạn có thể mua Plus sau ngày này.");
    }

    private static BigDecimal safeMoney(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static int safeInt(Integer value) {
        return value == null ? 0 : value;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** PayOS takes whole VND amounts. */
    private static long vnd(BigDecimal price) {
        if (price == null || price.signum() <= 0 || price.stripTrailingZeros().scale() > 0) {
            throw new ApiException(ErrorCode.CONFLICT, "Giá gói chưa hợp lệ để thanh toán (cần số tiền VND nguyên).");
        }
        return price.longValueExact();
    }
}
