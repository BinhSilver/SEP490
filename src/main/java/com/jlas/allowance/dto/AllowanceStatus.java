package com.jlas.allowance.dto;

import java.time.LocalDateTime;

public record AllowanceStatus(boolean enabled, boolean legacy, boolean pro, int percentLeft,
                              boolean lowerThanOne, LocalDateTime refillAt) {
}
