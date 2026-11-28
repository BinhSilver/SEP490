package com.jlas.jlptpath.controller;

import com.jlas.auth.dto.ApiResponse;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathCheckIssueRequest;
import com.jlas.jlptpath.dto.JpathCheckView;
import com.jlas.jlptpath.enums.JpathCheckKind;
import com.jlas.jlptpath.enums.JpathCheckSource;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.service.JpathCheckService;
import com.jlas.jlptpath.service.impl.JpathWarmupRules;
import com.jlas.jlptpath.service.impl.JpathWarmupService;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** [JLAS-W0108] Owner 28/11: the Smart Test warm-up library of the active path (status, attempts, decisions). */
@RestController
@RequestMapping("/api/learning/jlpt/warmup")
@RequiredArgsConstructor
public class JpathWarmupController {
    private final JpathWarmupService warmups;
    private final JpathCheckService checks;

    @GetMapping
    public ResponseEntity<ApiResponse<JpathWarmupService.View>> view(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.ok("OK", warmups.view(user.userId())));
    }

    /** One attempt of {@code tab} (VOCAB, KANJI, GRAMMAR): a 20-question quiz of the level below. */
    @PostMapping("/start")
    public ResponseEntity<ApiResponse<JpathCheckView>> start(@AuthenticationPrincipal UserPrincipal user,
            @RequestBody Map<String, String> body) {
        JpathTab tab = parse(JpathTab.class, body == null ? null : body.get("tab"));
        if (tab != JpathTab.VOCAB && tab != JpathTab.KANJI && tab != JpathTab.GRAMMAR) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Kỹ năng không hợp lệ.");
        }
        JpathCheckView view = checks.issue(user.userId(), new JpathCheckIssueRequest(JpathCheckKind.FREE_QUIZ, tab,
                null, null, null, null, JpathCheckSource.WARMUP, JpathWarmupRules.QUESTIONS, null, false, null, null));
        return ResponseEntity.ok(ApiResponse.ok("OK", view));
    }

    /** {@code action}: LOWER, DECLINE, MORE or SELF. */
    @PostMapping("/decision")
    public ResponseEntity<ApiResponse<JpathWarmupService.View>> decide(@AuthenticationPrincipal UserPrincipal user,
            @RequestBody Map<String, String> body) {
        JpathWarmupService.Action action = parse(JpathWarmupService.Action.class, body == null ? null : body.get("action"));
        return ResponseEntity.ok(ApiResponse.ok("OK", warmups.decide(user.userId(), action)));
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Lựa chọn không hợp lệ.");
        }
    }
}
