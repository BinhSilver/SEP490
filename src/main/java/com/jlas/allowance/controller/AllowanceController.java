package com.jlas.allowance.controller;

import com.jlas.allowance.dto.AllowanceStatus;
import com.jlas.allowance.service.AiAllowanceService;
import com.jlas.auth.dto.ApiResponse;
import com.jlas.auth.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/allowance")
@RequiredArgsConstructor
public class AllowanceController {
    private final AiAllowanceService allowance;

    @GetMapping
    public ResponseEntity<ApiResponse<AllowanceStatus>> status() {
        return ResponseEntity.ok(ApiResponse.ok("Dung lượng AI", allowance.status(CurrentUser.requireUserId())));
    }
}
