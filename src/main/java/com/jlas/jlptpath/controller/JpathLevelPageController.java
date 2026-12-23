package com.jlas.jlptpath.controller;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.service.JpathLevelUpService;
import com.jlas.jlptpath.service.JpathPathService;
import com.jlas.jlptpath.util.JpathPathSelection;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * [JLAS-W0108] Plan 3 Task 18 — certificate of a passed JLPT path level. Renders the shared template
 * {@code learning/certificate.html} read-only with its own model ({@code targetLevel}, {@code completedAt}); only when the
 * level's stage is PASSED, otherwise back to {@code /learning}. Guest → {@code /login}. The flag is checked by
 * {@code JpathFeatureInterceptor}.
 */
@Controller
@RequiredArgsConstructor
public class JpathLevelPageController {

    private final JpathPathService paths;
    private final JpathLevelUpService levelUp;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.auth.repository.UserRepository users;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.jlptpath.repository.JpathMockResultRepository mockResults;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.assessment.service.impl.JlptHistoryService examHistory;

    /** Level summary page (Plan 3 Task 23); jpath-level-summary.js reads GET /api/learning/jlpt/levels/{level}/summary. */
    @GetMapping("/learning/jlpt/levels/{level}/summary")
    public String summary(@AuthenticationPrincipal UserPrincipal user, @PathVariable String level,
            @RequestParam(required = false) Long pathId, Model model) {
        return JpathPathSelection.with(pathId, () -> renderSummary(user, level, model));
    }

    private String renderSummary(UserPrincipal user, String level, Model model) {
        if (user == null) {
            return "redirect:/login";
        }
        if (paths.entryStatus(user.userId()).pathStatus() != JpathPathStatus.ACTIVE) {
            return "redirect:/learning?view=jlpt";
        }
        String lvl = level == null ? "" : level.trim().toUpperCase(Locale.ROOT);
        if (!lvl.matches("N[1-5]")) {
            return "redirect:/learning?view=jlpt";
        }
        model.addAttribute("level", lvl);
        return "jlptpath/level-summary";
    }

    @GetMapping("/learning/jlpt/levels/{level}/certificate")
    public String certificate(@AuthenticationPrincipal UserPrincipal user, @PathVariable String level,
            @RequestParam(required = false) Long pathId, Model model) {
        return JpathPathSelection.with(pathId, () -> renderCertificate(user, level, pathId, model));
    }

    private String renderCertificate(UserPrincipal user, String level, Long pathId, Model model) {
        if (user == null) {
            return "redirect:/login";
        }
        if (paths.entryStatus(user.userId()).pathStatus() != JpathPathStatus.ACTIVE) {
            return "redirect:/learning?view=jlpt";
        }
        String lvl = level == null ? "" : level.trim().toUpperCase(Locale.ROOT);
        Optional<LocalDateTime> passedAt;
        try {
            passedAt = levelUp.passedAt(user.userId(), lvl);
        } catch (RuntimeException ex) {
            passedAt = Optional.empty();
        }
        if (passedAt.isEmpty()) {
            return "redirect:/learning?view=jlpt";
        }
        model.addAttribute("targetLevel", lvl);
        model.addAttribute("pathId", pathId);
        model.addAttribute("completedAt", passedAt.get());
        model.addAttribute("learnerName", certificateName(user));
        model.addAttribute("certificateMascot", certificateMascot(lvl));
        model.addAttribute("examUrl", passedExamUrl(user.userId(), lvl));
        try {
            var summary = levelUp.summary(user.userId(), lvl);
            if (summary != null) {
                model.addAttribute("mockScore", summary.mockScore());
                model.addAttribute("nextLevel", summary.nextLevel());
            }
        } catch (RuntimeException ignored) {
            // keep certificate working even if summary lookup fails
        }
        return "learning/certificate";
    }

    /** The passed exam behind the certificate, opened in review; null when it is not a JLPT history attempt. */
    private String passedExamUrl(Long userId, String level) {
        if (mockResults == null || examHistory == null) return null;
        final long base = 1L << 62; // JpathHistoryExamBridge: history rows are stored as base + history id
        try {
            return mockResults.findByUserIdAndLevel(userId, level).stream()
                    .filter(r -> r.getOutcome() != null
                            && r.getOutcome() == com.jlas.jlptpath.enums.JpathMockOutcome.PASSED
                            && r.getMockAttemptId() != null && r.getMockAttemptId() > base)
                    .max(java.util.Comparator.comparing(r -> r.getSubmittedAt() == null ? LocalDateTime.MIN : r.getSubmittedAt()))
                    .map(r -> {
                        long historyId = r.getMockAttemptId() - base;
                        String code = examHistory.detail(userId, historyId).attempt().examCode();
                        return "/jlpt/exam?code=" + java.net.URLEncoder.encode(code, java.nio.charset.StandardCharsets.UTF_8)
                                + "&mode=practice&history=" + historyId;
                    }).orElse(null);
        } catch (RuntimeException ex) {
            return null; // the certificate stays readable without the link
        }
    }

    private String certificateName(UserPrincipal user) {
        if (users == null) return user.username();
        return users.findById(user.userId()).map(u -> u.getFullName() == null || u.getFullName().isBlank()
                ? user.username() : u.getFullName()).orElse(user.username());
    }

    private static String certificateMascot(String level) {
        return switch (level == null ? "" : level) {
            case "N5" -> "/images/mascots/certificates/kitsu-daily-life.png";
            case "N4" -> "/images/mascots/certificates/kitsu-travel.png";
            case "N3" -> "/images/mascots/certificates/kitsu-work.png";
            case "N2", "N1" -> "/images/mascots/certificates/kitsu-brse.png";
            default -> "/images/mascots/fox/kitsu-celebrate-30.webp";
        };
    }
}
