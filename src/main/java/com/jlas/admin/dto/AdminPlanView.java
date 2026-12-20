package com.jlas.admin.dto;

import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.enums.PlanTier;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A Premium plan with the number of accounts whose Premium on it is still running. */
public record AdminPlanView(Long id, String name, String description, BigDecimal price, Integer durationDays,
                            PlanTier tier, boolean active, boolean free, long activeSubscribers,
                            LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static AdminPlanView from(PremiumPlan plan, long activeSubscribers) {
        boolean isFree = plan.getTier() == PlanTier.FREE
                || AdminUserView.FREE_PLAN.equalsIgnoreCase(plan.getName());
        return new AdminPlanView(plan.getId(), plan.getName(), plan.getDescription(), plan.getPrice(),
                plan.getDurationDays(), plan.getTier(), Boolean.TRUE.equals(plan.getIsActive()),
                isFree, activeSubscribers, plan.getCreatedAt(), plan.getUpdatedAt());
    }
}
