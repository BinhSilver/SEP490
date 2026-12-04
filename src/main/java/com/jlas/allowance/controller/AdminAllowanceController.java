package com.jlas.allowance.controller;

import com.jlas.allowance.service.AllowanceCostReport;
import com.jlas.auth.dto.ApiResponse;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/system/allowance")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminAllowanceController {
    private final AllowanceCostReport report;

    @GetMapping
    public ResponseEntity<ApiResponse<List<AllowanceCostReport.Item>>> report(@RequestParam(required = false) String month) {
        YearMonth period;
        try {
            period = month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month.trim());
        } catch (DateTimeParseException invalid) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Tháng không hợp lệ, ví dụ 2026-11.");
        }
        return ResponseEntity.ok(ApiResponse.ok("Chi phí theo dung lượng AI", report.report(period)));
    }
}
