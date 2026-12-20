package com.jlas.allowance.dto;

import com.jlas.auth.enums.PlanTier;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.LocalDateTime;

public class AllowanceExceeded extends ApiException {
    public record Details(int percentLeft, boolean lowerThanOne, int cpNeeded, int creditBalance,
                          int cpShort, boolean earnedCapReached, LocalDateTime refillAt, boolean pro,
                          PlanTier tier) {
    }

    private final Details details;

    public AllowanceExceeded(Details details) {
        super(ErrorCode.AI_ALLOWANCE_EXCEEDED);
        this.details = details;
    }

    public Details details() {
        return details;
    }
}
