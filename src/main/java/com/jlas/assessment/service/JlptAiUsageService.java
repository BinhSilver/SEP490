package com.jlas.assessment.service;

import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.moderation.credit.service.UserCreditPort;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Monthly Pro allowance and pay-as-you-go CP billing for JLPT AI explanations. */
@Service
@RequiredArgsConstructor
public class JlptAiUsageService {

    public static final int PRO_MONTHLY_ALLOWANCE = 80;
    public static final int EXTRA_COST_CP = 5;
    private static final String FREE_PLAN = "FREE";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final UserCreditPort credits;

    /** Reserves one included Pro use or charges 5 CP before an AI request starts. */
    @Transactional
    public Reservation reserve(Long userId) {
        User user = users.findForCreditUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        LocalDate usageMonth = YearMonth.now(BUSINESS_ZONE).atDay(1);
        boolean pro = isPro(user);
        Integer includedCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM jlpt_ai_explanation_usage
                WHERE user_id=? AND usage_month=? AND included_in_plan=TRUE
                """, Integer.class, userId, usageMonth);
        boolean included = pro && includedCount != null && includedCount < PRO_MONTHLY_ALLOWANCE;

        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO jlpt_ai_explanation_usage(user_id, usage_month, included_in_plan)
                    VALUES (?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setObject(2, usageMonth);
            statement.setBoolean(3, included);
            return statement;
        }, key);
        long usageId = Optional.ofNullable(key.getKey()).orElseThrow().longValue();
        if (!included) credits.spendJlptExplanation(userId, usageId);
        return new Reservation(userId, usageId, included);
    }

    /** Releases the reservation if the AI provider failed and fallback text was returned. */
    @Transactional
    public void release(Reservation reservation) {
        if (reservation == null) return;
        jdbc.update("DELETE FROM jlpt_ai_explanation_usage WHERE id=? AND user_id=?",
                reservation.usageId(), reservation.userId());
        if (!reservation.included()) {
            credits.refundJlptExplanation(reservation.userId(), reservation.usageId());
        }
    }

    private boolean isPro(User user) {
        PremiumPlan plan = user.getPremiumPlan();
        return plan != null && plan.getName() != null && !FREE_PLAN.equalsIgnoreCase(plan.getName())
                && user.getPremiumExpiredAt() != null
                && user.getPremiumExpiredAt().isAfter(LocalDateTime.now(BUSINESS_ZONE));
    }

    public record Reservation(Long userId, long usageId, boolean included) { }
}
