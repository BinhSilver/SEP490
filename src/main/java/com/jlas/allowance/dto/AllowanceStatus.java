package com.jlas.allowance.dto;

import com.jlas.auth.enums.PlanTier;
import java.time.LocalDateTime;

public record AllowanceStatus(boolean enabled, boolean legacy, boolean pro, PlanTier tier,
                              int percentLeft, boolean lowerThanOne, LocalDateTime refillAt) {
}
