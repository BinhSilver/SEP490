package com.jlas.allowance.service;

import com.jlas.admin.service.SystemConfigService;
import com.jlas.allowance.config.AiAllowanceProperties;
import com.jlas.allowance.dto.AllowanceExceeded;
import com.jlas.allowance.dto.AllowanceStatus;
import com.jlas.allowance.service.AllowanceWallet.Row;
import com.jlas.auth.entity.User;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.common.security.ContentReviewAccess;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.moderation.credit.service.CpAutoPayService;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiAllowanceService {
    private final AiAllowanceProperties settings;
    private final AllowanceWallet wallets;
    private final UserCreditService credits;
    private final JdbcTemplate jdbc;
    private final SystemConfigService config;
    private final CpAutoPayService autoPay;

    public record Reference(String type, String id) {
        public static Reference of(String type, long id) {
            return new Reference(type, Long.toString(id));
        }

        public static Reference operation(String type, UUID requestId) {
            return new Reference(type, (requestId == null ? UUID.randomUUID() : requestId).toString());
        }
    }

    public record Charge(long id, int cpPaid, boolean duplicate) {
        public void requireNew() {
            if (duplicate) {
                throw new ApiException(ErrorCode.CONFLICT, "Thao tác này đã được gửi.");
            }
        }
    }

    private record Entry(long id, LocalDateTime start, int bar, int earned, int purchased,
                         int unitPoints, boolean settled) {
    }

    public boolean enabled() {
        return settings.enabled();
    }

    public double proMultiple() {
        return settings.proMultiple();
    }

    public int unitPoints(AllowanceFeature feature) {
        return Integer.parseInt(config.value(feature.configKey(), Integer.toString(feature.defaultPoints(settings))));
    }

    @Transactional
    public AllowanceStatus status(long userId) {
        if (!enabled()) {
            return new AllowanceStatus(false, false, false, 100, false, null);
        }
        User user = credits.lockUser(userId);
        LocalDateTime now = now();
        Row row = wallets.lock(user);
        if (legacy(row, now)) {
            return new AllowanceStatus(true, true, PremiumAccess.isActive(user, now), 100, false, null);
        }
        row = period(user, row, now, false);
        if (ContentReviewAccess.allowed(userId)) {
            return new AllowanceStatus(true, false, row.pro(), 100, false, refillAt(row));
        }
        return statusOf(row);
    }

    @Transactional
    public boolean usesShared(long userId) {
        return enabled() && !ContentReviewAccess.allowed(userId) && !legacy(wallets.lock(credits.lockUser(userId)), now());
    }

    /** Giữ mốc kích hoạt mới kể cả khi người học chưa mở màn hình AI. Gia hạn sớm giữ nguyên mốc. */
    @Transactional
    public void activatePro(User user, LocalDateTime activatedAt) {
        if (!enabled()) return;
        Row row = wallets.lock(user);
        if (!legacy(row, activatedAt)) {
            wallets.period(user.getId(), reset(row, true, activatedAt.truncatedTo(ChronoUnit.MICROS)));
        }
    }

    /** null khi dùng cơ chế cũ hoặc thao tác được miễn. */
    @Transactional
    public Charge charge(long userId, AllowanceFeature feature, int units, Reference reference, Integer maxCp) {
        return charge(userId, feature, units, reference, maxCp, false);
    }

    @Transactional
    public Charge charge(long userId, AllowanceFeature feature, int units, Reference reference, Integer maxCp,
                         boolean automatic) {
        if (!enabled() || ContentReviewAccess.allowed(userId)) {
            return null;
        }
        if (units < 0) throw new IllegalArgumentException("units");
        User user = credits.lockUser(userId);
        Row row = wallets.lock(user);
        Entry prior = find(userId, feature, reference, true);
        if (prior != null) return new Charge(prior.id(), prior.earned() + prior.purchased(), true);
        LocalDateTime now = now();
        if (legacy(row, now)) return null;
        row = period(user, row, now, units > 0);

        int unitPrice = unitPoints(feature);
        int total = Math.multiplyExact(units, unitPrice);
        int bar = Math.min(total, remaining(row));
        int needed = total - bar;
        int balance = user.getCreditBalance();
        int earnedBalance = balance - row.purchasedCp();
        int eligibleEarned = Math.min(earnedBalance, Math.max(0, settings.earnedCpPerPeriod() - row.earnedCpUsed()));
        int shortfall = Math.max(0, needed - eligibleEarned - row.purchasedCp());
        if (needed > 0 && (maxCp == null || maxCp < needed || shortfall > 0
                || (automatic && !autoPay.coversAllowance(userId, needed)))) {
            AllowanceStatus status = statusOf(row);
            throw new AllowanceExceeded(new AllowanceExceeded.Details(status.percentLeft(), status.lowerThanOne(),
                    needed, balance, shortfall, shortfall > 0 && earnedBalance > eligibleEarned, status.refillAt(),
                    status.pro()));
        }
        int earned = Math.min(eligibleEarned, needed);
        int purchased = needed - earned;
        long id = insert(userId, feature, reference, row.periodStart() == null ? now : row.periodStart(), bar, earned, purchased, unitPrice);
        wallets.usage(userId, bar, earned);
        if (purchased > 0) wallets.changePurchased(userId, row.purchasedCp() - purchased);
        credits.applyAllowanceCredit(user, -needed, feature.creditReason(), id, feature.label());
        return new Charge(id, needed, false);
    }

    @Transactional
    public boolean refund(long userId, AllowanceFeature feature, Reference reference) {
        return settle(userId, feature, reference, 0);
    }

    /** Chốt một lần, chỉ giữ phần của số đơn vị đã tạo thành công. */
    @Transactional
    public boolean settle(long userId, AllowanceFeature feature, Reference reference, int completedUnits) {
        if (!enabled()) return false;
        User user = credits.lockUser(userId);
        Entry entry = find(userId, feature, reference, true);
        if (entry == null) return false;
        if (entry.settled()) return true;
        Row row = period(user, wallets.lock(user), now(), false);
        int total = entry.bar() + entry.earned() + entry.purchased();
        int returned = total - (int) Math.min(total, (long) Math.max(0, completedUnits) * entry.unitPoints());
        int purchased = Math.min(returned, entry.purchased());
        int earned = Math.min(returned - purchased, entry.earned());
        int bar = returned - purchased - earned;
        if (entry.start().equals(row.periodStart())) wallets.usage(userId, -bar, -earned);
        if (purchased > 0) wallets.changePurchased(userId, Math.addExact(row.purchasedCp(), purchased));
        credits.applyAllowanceCredit(user, earned + purchased, CreditReason.REFUND, entry.id(),
                "Hoàn CP: " + feature.label());
        jdbc.update("""
                UPDATE ai_allowance_charge SET status = ?, refunded_points = ?, refunded_at = ?,
                    active_video_id = NULL WHERE id = ?
                """, returned == total ? "REFUNDED" : "CHARGED", returned, now(), entry.id());
        return true;
    }

    public void rememberVideoRequest(Charge charge, UUID requestId) {
        if (requestId != null) {
            jdbc.update("UPDATE ai_allowance_charge SET client_request_id = ? WHERE id = ?",
                    requestId.toString(), charge.id());
        }
    }

    public Long existingVideo(long userId, UUID requestId) {
        if (requestId == null || !enabled()) return null;
        List<String> ids = jdbc.queryForList("""
                SELECT reference_id FROM ai_allowance_charge WHERE user_id = ? AND client_request_id = ?
                """, String.class, userId, requestId.toString());
        return ids.isEmpty() ? null : Long.valueOf(ids.getFirst());
    }

    public boolean wasCharged(long userId, AllowanceFeature feature, Reference reference) {
        return enabled() && find(userId, feature, reference, false) != null;
    }

    public void attachQuestionJob(Charge charge, long videoId) {
        jdbc.update("UPDATE ai_allowance_charge SET active_video_id = ? WHERE id = ?", videoId, charge.id());
    }

    public void questionSaved(long videoId) {
        if (!enabled()) return;
        jdbc.update("UPDATE ai_allowance_charge SET completed_units = completed_units + 1 WHERE active_video_id = ?",
                videoId);
    }

    @Transactional
    public void finishQuestionJob(long videoId) {
        if (!enabled()) return;
        // Khóa video ở luồng gọi để đếm số câu đã lưu kể cả khi worker chạy lại.
        List<QuestionCharge> jobs = jdbc.query("""
                SELECT user_id, reference_type, reference_id, completed_units
                FROM ai_allowance_charge WHERE active_video_id = ?
                """, (rs, index) -> new QuestionCharge(rs.getLong(1), new Reference(rs.getString(2), rs.getString(3)),
                rs.getInt(4)), videoId);
        jobs.forEach(job -> settle(job.userId(), AllowanceFeature.VIDEO_QUESTION, job.reference(), job.completed()));
    }

    private record QuestionCharge(long userId, Reference reference, int completed) {
    }

    public int creditPaid(long userId, AllowanceFeature feature, Reference reference) {
        if (!enabled()) return 0;
        Entry entry = find(userId, feature, reference, false);
        return entry == null ? 0 : entry.earned() + entry.purchased();
    }

    private Entry find(long userId, AllowanceFeature feature, Reference reference, boolean lock) {
        List<Entry> rows = jdbc.query("""
                SELECT id, period_start, points_bar, cp_earned, cp_purchased, unit_points, refunded_at
                FROM ai_allowance_charge WHERE user_id = ? AND feature = ? AND reference_type = ? AND reference_id = ?
                """ + (lock ? " FOR UPDATE" : ""), (rs, index) -> new Entry(rs.getLong("id"), rs.getObject("period_start", LocalDateTime.class),
                rs.getInt("points_bar"), rs.getInt("cp_earned"), rs.getInt("cp_purchased"),
                rs.getInt("unit_points"), rs.getTimestamp("refunded_at") != null),
                userId, feature.name(), reference.type(), reference.id());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private long insert(long userId, AllowanceFeature feature, Reference reference, LocalDateTime start,
                        int bar, int earned, int purchased, int unitPrice) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO ai_allowance_charge
                    (user_id, feature, reference_type, reference_id, period_start, points_bar, cp_earned, cp_purchased, unit_points)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, new String[]{"id"});
            statement.setLong(1, userId);
            statement.setString(2, feature.name());
            statement.setString(3, reference.type());
            statement.setString(4, reference.id());
            statement.setObject(5, start);
            statement.setInt(6, bar);
            statement.setInt(7, earned);
            statement.setInt(8, purchased);
            statement.setInt(9, unitPrice);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    private Row period(User user, Row row, LocalDateTime now, boolean startFree) {
        boolean pro = PremiumAccess.isActive(user, now);
        LocalDateTime start = row.periodStart();
        LocalDateTime nextStart = start;
        if (row.pro() != pro) {
            LocalDateTime expiredAt = user.getPremiumExpiredAt();
            nextStart = !pro && expiredAt != null && !expiredAt.isAfter(now)
                    ? expiredAt.truncatedTo(ChronoUnit.MICROS) : now;
            if (pro && row.legacyUntil() != null && !row.legacyUntil().isAfter(now)) {
                nextStart = row.legacyUntil();
            }
        } else if (start == null && (pro || startFree)) {
            nextStart = row.legacyUntil() != null && !row.legacyUntil().isAfter(now) ? row.legacyUntil() : now;
        }
        if (nextStart != null) {
            long elapsed = ChronoUnit.DAYS.between(nextStart, now) / settings.periodDays();
            nextStart = nextStart.plusDays(elapsed * settings.periodDays());
        }
        if (row.pro() != pro || !java.util.Objects.equals(start, nextStart)) {
            row = reset(row, pro, nextStart);
            wallets.period(user.getId(), row);
        }
        return row;
    }

    private static Row reset(Row row, boolean pro, LocalDateTime start) {
        return new Row(pro, start, 0, 0, row.purchasedCp(), row.legacyUntil());
    }

    private static boolean legacy(Row row, LocalDateTime now) {
        return row.legacyUntil() != null && row.legacyUntil().isAfter(now);
    }

    private int limit(Row row) {
        return row.pro() ? settings.proPoints() : settings.freePoints();
    }

    private int remaining(Row row) {
        return Math.max(0, limit(row) - row.pointsUsed());
    }

    private LocalDateTime refillAt(Row row) {
        return row.periodStart() == null ? null : row.periodStart().plusDays(settings.periodDays());
    }

    private AllowanceStatus statusOf(Row row) {
        int remaining = remaining(row);
        int percent = (int) (100L * remaining / limit(row));
        return new AllowanceStatus(true, false, row.pro(), percent, percent == 0 && remaining > 0, refillAt(row));
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
