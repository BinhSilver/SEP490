package com.jlas.pathio;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PathIoServiceTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 20);

    @Test void stepsStartAtKanaOrEntryLevelAndNeverGoBelowEntry() {
        assertThat(PathIoService.steps(PathIoService.entry("KANA", "Nhập môn", "", null), "N4"))
                .containsExactly("Nhập môn", "N5", "N4");
        assertThat(PathIoService.steps(PathIoService.smartEntry("N4", null), "N2")).containsExactly("N4", "N3", "N2");
        assertThat(PathIoService.steps(PathIoService.smartEntry("N3", null), "N5")).containsExactly("N3");
    }

    @Test void currentLevelIsFirstUnpassedStepOrKanaWhileKanaIsOpen() {
        var entry = PathIoService.smartEntry("N5", DAY);
        var io = PathIoService.jlptIo(entry, "N3", "N4", Map.of("N5", DAY), false);
        assertThat(io.get("current")).isEqualTo("N4");
        assertThat(io.get("passed")).isEqualTo(List.of("N5"));
        assertThat(io.get("progress")).isEqualTo("Đang học N4 · đã qua N5");
        assertThat(((Map<?, ?>) io.get("exit")).get("condition")).isEqualTo("đạt khi đậu Thi thử N3 (≥80%)");

        var kana = PathIoService.jlptIo(PathIoService.entry("KANA", "Nhập môn", "", null), "N5", "N5", Map.of(), true);
        assertThat(kana.get("current")).isEqualTo("Nhập môn");
    }

    @Test void passingTheTargetFinishesThePath() {
        var io = PathIoService.jlptIo(PathIoService.smartEntry("N5", null), "N5", "N5", Map.of("N5", DAY), false);
        assertThat(io.get("current")).isNull();
        assertThat(io.get("progress")).isEqualTo("Đã hoàn thành ngày 20/11/2026");
        assertThat(((Map<?, ?>) io.get("exit")).get("done")).isEqualTo(true);
        assertThat(PathIoService.progressLine(null, List.of(), null)).isNull();
    }

    @Test void smartEntryReasonMentionsTestDay() {
        assertThat(PathIoService.smartEntry("N4", DAY).get("reason")).isEqualTo("theo Smart Test 20/11");
        assertThat(PathIoService.smartEntry("N4", null).get("reason")).isEqualTo("theo Smart Test");
    }

    @Test void communicationSummaryUsesSelfLevelAndCapsDoneCount() {
        var io = PathIoService.commIo("TRAVEL", "Du lịch", "ELEMENTARY", 10, 12, null);
        assertThat(((Map<?, ?>) io.get("entry")).get("label")).isEqualTo("Sơ cấp (tự khai) · Du lịch");
        assertThat(io.get("progress")).isEqualTo("Đã xong 10/10 tình huống");
        assertThat(((Map<?, ?>) io.get("exit")).get("label")).isEqualTo("10 tình huống");
        var unknown = PathIoService.commIo("BA", "BA", null, 5, 1, DAY);
        assertThat(((Map<?, ?>) unknown.get("entry")).get("level")).isEqualTo("Mới bắt đầu");
        assertThat(unknown.get("progress")).isEqualTo("Đã hoàn thành ngày 20/11/2026");
    }

    @Test void helpersParseDatabaseValues() {
        assertThat(PathIoService.truthy(1)).isTrue();
        assertThat(PathIoService.truthy(0L)).isFalse();
        assertThat(PathIoService.truthy("TRUE")).isTrue();
        assertThat(PathIoService.truthy(null)).isFalse();
        assertThat(PathIoService.day(Timestamp.valueOf(LocalDateTime.of(2026, 11, 20, 23, 0)))).isEqualTo(DAY);
        assertThat(PathIoService.day(java.sql.Date.valueOf(DAY))).isEqualTo(DAY);
        assertThat(PathIoService.day("2026-11-20 08:00:00")).isEqualTo(DAY);
        assertThat(PathIoService.day("short")).isNull();
        assertThat(PathIoService.day(null)).isNull();
        assertThat(PathIoService.str(null)).isNull();
    }
}
