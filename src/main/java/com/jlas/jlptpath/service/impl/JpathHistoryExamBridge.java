package com.jlas.jlptpath.service.impl;

import com.jlas.assessment.dto.JlptHistoryEntryResponse;
import com.jlas.assessment.dto.JlptMockResultResponse;
import com.jlas.assessment.service.impl.JlptHistoryService;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.entity.JpathUserLevelId;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathStage;
import com.jlas.jlptpath.repository.JpathMockResultRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.service.JpathLevelUpService;
import com.jlas.jlptpath.service.JpathPathService;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Applies the server-graded JLPT history result to the selected learning path exactly once. */
@Service
@RequiredArgsConstructor
public class JpathHistoryExamBridge {
    // jpath_mock_result has no FK to an attempt table. Reserve a separate ID range for history rows.
    private static final long HISTORY_ID_BASE = 1L << 62;

    private final JlptHistoryService history;
    private final JpathUserPathRepository paths;
    private final JpathUserLevelRepository levels;
    private final JpathMockResultRepository results;
    private final JpathPathService pathViews;
    private final JpathLevelUpService levelUp;

    public record SyncResult(boolean passed, String level) { }

    public SyncResult apply(Long userId, long historyId) {
        var path = paths.findFirstByUserIdAndStatusOrderByIdDesc(userId, JpathPathStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
        JlptHistoryEntryResponse attempt = history.detail(userId, historyId).attempt();
        var level = levels.findById(new JpathUserLevelId(path.getId(), path.getOpenLevel()))
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_MOCK_NOT_APPLICABLE));
        if (!"EXAM".equals(attempt.mode()) || !attempt.fullAttempt()
                || !path.getOpenLevel().equalsIgnoreCase(attempt.level())
                || attempt.submittedAt() == null || level.getOpenedAt() == null
                || attempt.submittedAt().isBefore(level.getOpenedAt())
                || historyId <= 0 || historyId >= HISTORY_ID_BASE) {
            throw new ApiException(ErrorCode.JPATH_MOCK_NOT_APPLICABLE);
        }
        long resultId = HISTORY_ID_BASE + historyId;
        var applied = results.findById(resultId);
        if (applied.isPresent()) {
            if (!path.getId().equals(applied.get().getPathId()))
                throw new ApiException(ErrorCode.JPATH_MOCK_NOT_APPLICABLE);
            return new SyncResult(attempt.passed(), attempt.level());
        }
        var view = pathViews.current(userId);
        if (view == null || view.mockExamUrl() == null || level.getStage() == JpathStage.PASSED) {
            throw new ApiException(ErrorCode.JPATH_MOCK_NOT_APPLICABLE);
        }
        String expectedCode = URI.create(view.mockExamUrl()).getQuery();
        if (expectedCode != null) {
            String actual = "code=" + attempt.examCode();
            if (java.util.Arrays.stream(expectedCode.split("&")).anyMatch(part -> part.startsWith("code="))
                    && java.util.Arrays.stream(expectedCode.split("&")).noneMatch(actual::equals))
                throw new ApiException(ErrorCode.JPATH_MOCK_NOT_APPLICABLE);
        }
        Map<String, JlptMockResultResponse.SectionResult> sections = new LinkedHashMap<>();
        if (attempt.sectionScores() != null) attempt.sectionScores().forEach((name, score) -> {
            int maximum = "language_reading".equals(name) ? 120 : 60;
            int percent = (int) Math.round(score * 100.0 / maximum);
            sections.put(name, new JlptMockResultResponse.SectionResult(0, 0, percent,
                    score >= (maximum == 120 ? 38 : 19)));
        });
        int scorePercent = attempt.totalScore() == null ? 0
                : (int) Math.round(attempt.totalScore() * 100.0 / 180);
        var saved = levelUp.apply(userId, new JlptMockResultResponse(resultId, attempt.examCode(), attempt.level(),
                attempt.correctAnswers(), attempt.totalQuestions(), scorePercent, attempt.passed(), sections,
                attempt.submittedAt()));
        if (!path.getId().equals(saved.getPathId()))
            throw new ApiException(ErrorCode.JPATH_MOCK_NOT_APPLICABLE);
        return new SyncResult(attempt.passed(), attempt.level());
    }
}
