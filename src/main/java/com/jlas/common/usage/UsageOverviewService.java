package com.jlas.common.usage;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jlas.allowance.dto.AllowanceStatus;
import com.jlas.allowance.service.AiAllowanceService;
import com.jlas.auth.enums.PlanTier;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.dictionary.service.QuickLookupAllowance;
import com.jlas.kaiwa.service.quota.AiCallQuotaService;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.shadowing.service.PronunciationQuotaService;
import com.jlas.shadowing.service.ShadowingCreateQuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mức sử dụng của một tài khoản, gom từ các hạn mức của kế hoạch Pro/CP để hiện trong trang hồ sơ: AI Call,
 * chấm phát âm, tra từ nhanh và tạo video Shadowing.
 */
@Service
@RequiredArgsConstructor
public class UsageOverviewService {
    @org.springframework.beans.factory.annotation.Autowired
    private AiAllowanceService allowance;
    private final PremiumAccess premium;
    private final AiCallQuotaService aiCall;
    private final PronunciationQuotaService pronunciation;
    private final QuickLookupAllowance quickLookups;
    private final ShadowingCreateQuotaService shadowingCreate;
    private final UserCreditService credits;

    /**
     * {@code monthlyLimitMinutes} null = không giới hạn tháng; {@code turnsLeft} null = không giới hạn (admin).
     * {@code minutesPerTurn}: một lượt hội thoại tính bao nhiêu phút hạn mức.
     */
    public record AiCall(double minutesToday, double dailyLimitMinutes, double minutesThisMonth,
                         Double monthlyLimitMinutes, Integer turnsLeft, double minutesPerTurn, int creditPerTurn,
                         boolean unlimited) {
    }

    public record Pronunciation(int usedToday, int dailyLimit, int creditPrice) {
    }

    public record QuickLookup(boolean unlimited, int remaining, int packLookups, int packPrice) {
    }

    /** Video minutes made this week (week starts on Monday) out of the weekly allowance; content creators are not counted. */
    public record ShadowingCreate(boolean unlimited, int usedMinutes, int weeklyMinutes, int creditPerMinute) {
    }

    public record UsageOverview(boolean pro, PlanTier tier, long creditBalance, AiCall aiCall, Pronunciation pronunciation,
                                QuickLookup quickLookup, ShadowingCreate shadowingCreate,
                                @JsonInclude(JsonInclude.Include.NON_NULL) AllowanceStatus allowance) {
    }

    @Transactional
    public UsageOverview overview(UserPrincipal user) {
        Long userId = user.userId();
        if (allowance != null && allowance.enabled()) {
            AllowanceStatus shared = allowance.status(userId);
            if (!shared.legacy()) {
                QuickLookupAllowance.Status lookups = quickLookups.status(userId);
                return new UsageOverview(shared.pro(), shared.tier(), credits.balance(userId), null, null,
                        new QuickLookup(lookups.unlimited(), lookups.remaining(), lookups.packLookups(), lookups.packPrice()),
                        null, shared);
            }
        }
        AiCallQuotaService.UsageSnapshot calls = aiCall.snapshot(user);
        boolean callsUnlimited = calls.dailyLimitMin() == Double.MAX_VALUE;
        AiCall aiCallUsage = new AiCall(calls.dailyMinutes(), callsUnlimited ? 0 : calls.dailyLimitMin(),
                calls.monthlyMinutes(), calls.monthlyLimitMin() == Double.MAX_VALUE ? null : calls.monthlyLimitMin(),
                aiCall.turnsLeft(user), aiCall.minutesPerTurn(), aiCall.creditPerTurn(), callsUnlimited);
        PronunciationQuotaService.Status checks = pronunciation.status(userId);
        QuickLookupAllowance.Status lookups = quickLookups.status(userId);
        ShadowingCreateQuotaService.Status videos = shadowingCreate.status(userId);
        PlanTier tier = premium.tier(userId);
        return new UsageOverview(tier.isPaid(), tier, credits.balance(userId), aiCallUsage,
                new Pronunciation(checks.usedToday(), checks.dailyLimit(), checks.creditPrice()),
                new QuickLookup(lookups.unlimited(), lookups.remaining(), lookups.packLookups(), lookups.packPrice()),
                new ShadowingCreate(videos.unlimited(), videos.usedMinutes(), videos.weeklyMinutes(), videos.creditPerMinute()), null);
    }
}
