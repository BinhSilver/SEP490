package com.jlas.allowance.service;

import com.jlas.allowance.config.AiAllowanceProperties;
import com.jlas.common.ai.AiCostReportService;
import com.jlas.common.ai.AiCostReportService.Line;
import com.jlas.common.ai.AiFeature;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AllowanceCostReport {
    private static final int MAX_VND_PER_POINT = 25;
    private final AiAllowanceService allowance;
    private final AiAllowanceProperties settings;
    private final AiCostReportService aiCosts;
    private final JdbcTemplate jdbc;

    public record Item(String feature, String label, int points, double proPercent, double plusPercent,
                       double freePercent, Double costVnd, int budgetVnd, boolean overBudget) {
    }

    @Transactional(readOnly = true)
    public List<Item> report(YearMonth month) {
        AiCostReportService.Report report = aiCosts.report(month);
        Map<String, Line> lines = report.features().stream()
                .collect(Collectors.toMap(Line::feature, Function.identity()));
        Double caption = perUnit(lines.get(AiFeature.SHADOWING_SUBTITLES.name()), videoMinutes(month));
        Double stt = perUnit(lines.get(AiFeature.SHADOWING_STT.name()),
                aiCosts.audioUnits(month, AiFeature.SHADOWING_STT, 60, false));
        Double pronunciation = perUnit(lines.get(AiFeature.PRONUNCIATION_CHECK.name()),
                aiCosts.audioUnits(month, AiFeature.PRONUNCIATION_CHECK, 10, true));
        return Arrays.stream(AllowanceFeature.values()).map(feature -> {
            int points = allowance.unitPoints(feature);
            Double measured = switch (feature) {
                case AI_CALL_TURN -> average(report.aiCallTurn());
                case PRONUNCIATION_10S -> pronunciation;
                case VIDEO_MINUTE -> caption;
                case VIDEO_MINUTE_STT -> stt == null ? null : stt + (caption == null ? 0 : caption);
                case VIDEO_QUESTION -> average(lines.get(AiFeature.SHADOWING_QUESTIONS.name()));
                case AI_EXPLAIN -> average(lines.get(AiFeature.LEARNING_AI_EXPLAIN.name()));
                case TUTOR_QUESTION -> average(lines.get(AiFeature.TUTOR_REPLY.name()));
                case JLPT_EXPLAIN -> average(lines.get(AiFeature.JLPT_EXPLAIN.name()));
                case FLASHCARD_LOOKUP -> average(lines.get(AiFeature.FLASHCARD_AI_LOOKUP.name()));
                case FLASHCARD_HAN_VIET_5 -> null;
            };
            int budget = points * MAX_VND_PER_POINT;
            return new Item(feature.name(), feature.label(), points, points * 100.0 / settings.proPoints(),
                    points * 100.0 / settings.plusPoints(), points * 100.0 / settings.freePoints(),
                    measured, budget, measured != null && measured > budget);
        }).toList();
    }

    private double videoMinutes(YearMonth month) {
        Double minutes = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CEIL(duration_seconds / 60)), 0)
                FROM video WHERE created_at >= ? AND created_at < ? AND owner_id IS NOT NULL
                AND generate_furigana = TRUE AND duration_seconds > 0
                """, Double.class, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay());
        return minutes == null ? 0 : minutes;
    }

    private static Double average(Line line) {
        return line == null || line.pricedCalls() == 0 ? null : line.averageVnd();
    }

    private static Double perUnit(Line line, double units) {
        return line == null || line.pricedCalls() == 0 || units <= 0 ? null : line.totalVnd() / units;
    }
}
