package com.jlas.allowance.service;

import com.jlas.allowance.config.AiAllowanceProperties;
import com.jlas.auth.entity.User;
import com.jlas.auth.enums.PlanTier;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AllowanceWallet {
    private final JdbcTemplate jdbc;
    private final AiAllowanceProperties settings;

    record Row(PlanTier kind, LocalDateTime periodStart, int pointsUsed, int earnedCpUsed,
               int purchasedCp, LocalDateTime legacyUntil) {
    }

    // Khóa users trước ví ở mọi nơi, kể cả khi chưa có dòng ví.
    Row lock(User user) {
        List<Row> rows = jdbc.query("""
                SELECT plan_kind, period_start, points_used, earned_cp_used, purchased_cp, legacy_until
                FROM ai_allowance WHERE user_id = ? FOR UPDATE
                """, (rs, index) -> new Row(parseKind(rs.getString("plan_kind")),
                rs.getObject("period_start", LocalDateTime.class), rs.getInt("points_used"),
                rs.getInt("earned_cp_used"), Math.min(user.getCreditBalance(), rs.getInt("purchased_cp")),
                rs.getObject("legacy_until", LocalDateTime.class)), user.getId());
        if (!rows.isEmpty()) {
            return rows.getFirst();
        }
        Long acquired = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM user_credit_transaction
                WHERE user_id = ? AND reason IN ('CREDIT_PURCHASE', 'ADMIN_GRANT') AND amount > 0
                """, Long.class, user.getId());
        int purchased = (int) Math.min(user.getCreditBalance(), acquired == null ? 0 : acquired);
        jdbc.update("INSERT INTO ai_allowance (user_id, plan_kind, purchased_cp) VALUES (?, 'FREE', ?)",
                user.getId(), purchased);
        return new Row(PlanTier.FREE, null, 0, 0, purchased, null);
    }

    private static PlanTier parseKind(String value) {
        if (value == null) return PlanTier.FREE;
        try {
            return PlanTier.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return PlanTier.FREE;
        }
    }

    /** Trả phần CP mua đã chi hoặc null khi ví chưa theo dõi nguồn CP. */
    public Integer creditChanged(User user, int amount, CreditReason reason) {
        if (!settings.enabled()) {
            return null;
        }
        int purchased = lock(user).purchasedCp();
        int after = purchased;
        if (amount < 0) {
            after = Math.min(purchased, user.getCreditBalance() + amount);
        } else if (reason == CreditReason.CREDIT_PURCHASE || reason == CreditReason.ADMIN_GRANT) {
            after = Math.addExact(purchased, amount);
        }
        if (after != purchased) {
            changePurchased(user.getId(), after);
        }
        return Math.max(0, purchased - after);
    }

    public void restorePurchased(User user, int amount) {
        if (settings.enabled() && amount > 0) {
            changePurchased(user.getId(), Math.addExact(lock(user).purchasedCp(), amount));
        }
    }

    void changePurchased(long userId, int purchased) {
        jdbc.update("UPDATE ai_allowance SET purchased_cp = ?, updated_at = CURRENT_TIMESTAMP WHERE user_id = ?",
                purchased, userId);
    }

    void period(long userId, Row row) {
        jdbc.update("""
                UPDATE ai_allowance SET plan_kind = ?, period_start = ?, points_used = ?, earned_cp_used = ?,
                updated_at = CURRENT_TIMESTAMP WHERE user_id = ?
                """, row.kind().name(), row.periodStart(), row.pointsUsed(), row.earnedCpUsed(), userId);
    }

    void usage(long userId, int bar, int earned) {
        jdbc.update("""
                UPDATE ai_allowance SET points_used = points_used + ?, earned_cp_used = earned_cp_used + ?,
                updated_at = CURRENT_TIMESTAMP WHERE user_id = ?
                """, bar, earned, userId);
    }
}
