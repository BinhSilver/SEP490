package com.jlas.common.ai;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiCostReportServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    // 1 USD = 25 000 VND, markup 3, 1 CP = 100 VND
    private final AiCostReportService service = new AiCostReportService(jdbc, 25_000, 10, 1.2, 3, 100, 10);

    @Test void costIsTakenFromUsdOrProviderUnits() {
        assertThat(service.costVnd("openrouter", new BigDecimal("0.002"), null, null)).isCloseTo(50, within(1e-9));
        assertThat(service.costVnd("fish-audio", null, 500_000, null)).isCloseTo(125_000, within(1e-6));
        assertThat(service.costVnd("azure", null, null, new BigDecimal("3600"))).isCloseTo(30_000, within(1e-6));
        assertThat(service.costVnd("openrouter", null, null, null)).isNull();
    }

    @Test void suggestedCreditRoundsUpToMultiplesOfFiveWithMinimumFive() {
        assertThat(service.suggest(1)).isEqualTo(5);
        assertThat(service.suggest(200)).isEqualTo(10);
        assertThat(service.suggest(201)).isEqualTo(10);
        assertThat(service.suggest(334)).isEqualTo(15);
    }

    @Test void percentileUsesNearestRank() {
        assertThat(AiCostReportService.percentile(List.of(), 0.9)).isZero();
        assertThat(AiCostReportService.percentile(List.of(5.0, 1.0, 3.0, 2.0, 4.0, 6.0, 7.0, 8.0, 9.0, 10.0), 0.9)).isEqualTo(9.0);
        assertThat(AiCostReportService.percentile(List.of(7.0), 0.9)).isEqualTo(7.0);
    }

    @Test void monthlyReportGroupsFeaturesAndSpreadsHelpersOverTurns() throws Exception {
        String[][] rows = {{"AI_CALL_REPLY", "0.004"}, {"AI_CALL_REPLY", "0.004"}, {"AI_CALL_TRANSLATE", "0.004"},
                {"TUTOR", null}};
        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            for (String[] r : rows) {
                ResultSet rs = mock(ResultSet.class);
                when(rs.getString("feature")).thenReturn(r[0]);
                when(rs.getString("provider")).thenReturn("openrouter");
                when(rs.getBigDecimal("cost_usd")).thenReturn(r[1] == null ? null : new BigDecimal(r[1]));
                handler.processRow(rs);
            }
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class), any(), any());
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(), any())).thenReturn(0L);
        var report = service.report(YearMonth.of(2026, 11));
        assertThat(report.month()).isEqualTo("2026-11");
        assertThat(report.features()).extracting(AiCostReportService.Line::feature)
                .containsExactly("AI_CALL_REPLY", "AI_CALL_TRANSLATE", "TUTOR");
        var tutor = report.features().get(2);
        assertThat(tutor.calls()).isEqualTo(1);
        assertThat(tutor.pricedCalls()).isZero();
        var turn = report.aiCallTurn();
        assertThat(turn.calls()).isEqualTo(2);
        // each reply costs 100 VND, plus 100 VND of translate spread over 2 turns
        assertThat(turn.averageVnd()).isCloseTo(150, within(1e-6));
        assertThat(turn.currentCredit()).isEqualTo(10);
        assertThat(report.shadowingMinute().calls()).isZero();
        assertThat(report.shadowingMinute().suggestedCredit()).isNull();
    }
}
