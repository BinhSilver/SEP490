package com.jlas.learning.service.impl;

import com.jlas.learning.entity.LearningPathPackage;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LearningPaceMeasurementPolicyTest {
    private static LearningPathPackage completed(int day, int estimated, int actual) {
        LocalDateTime start = LocalDate.of(2026, 11, day).atTime(9, 0);
        return LearningPathPackage.builder().estimatedMinutes(estimated)
                .startedAt(start).completedAt(start.plusMinutes(actual)).build();
    }

    @Test void requiresFiveDistinctStudyDays() {
        List<LearningPathPackage> packages = new ArrayList<>();
        for (int day = 1; day <= 4; day++) packages.add(completed(day, 100, 50));
        packages.add(completed(4, 100, 50));

        var insufficient = LearningPaceMeasurementPolicy.measure(packages, 30);
        assertThat(insufficient.measuredPackages()).isEqualTo(5);
        assertThat(insufficient.studyDays()).isEqualTo(4);
        assertThat(insufficient.percentOfEstimate()).isNull();
        assertThat(insufficient.suggestion()).isNull();

        packages.add(completed(5, 100, 50));
        var enough = LearningPaceMeasurementPolicy.measure(packages, 30);
        assertThat(enough.studyDays()).isEqualTo(5);
        assertThat(enough.percentOfEstimate()).isEqualTo(50);
        assertThat(enough.suggestion()).isEqualTo("FASTER");
        assertThat(enough.suggestedMinutesPerDay()).isEqualTo(45);
    }

    @Test void suggestionUsesDeviationBoundariesAndRespectsEndPresets() {
        assertThat(measureFive(76, 30).suggestion()).isNull();
        assertThat(measureFive(75, 30).suggestion()).isEqualTo("FASTER");
        assertThat(measureFive(124, 30).suggestion()).isNull();
        assertThat(measureFive(125, 30).suggestion()).isEqualTo("LIGHTER");
        assertThat(measureFive(75, 90).suggestion()).isNull();
        assertThat(measureFive(125, 15).suggestion()).isNull();
    }

    @Test void excludesIncompleteCrossDayAndBreakLengthSessions() {
        var packages = new ArrayList<LearningPathPackage>();
        packages.add(completed(1, 100, 240));
        packages.add(completed(2, 100, 241));
        packages.add(completed(3, 100, 0));
        packages.add(completed(4, 100, -1));
        packages.add(completed(5, 100, 30));
        packages.add(LearningPathPackage.builder().estimatedMinutes(100)
                .startedAt(LocalDate.of(2026, 11, 6).atTime(23, 59))
                .completedAt(LocalDate.of(2026, 11, 7).atTime(0, 1)).build());
        packages.add(LearningPathPackage.builder().estimatedMinutes(100).build());
        packages.add(completed(7, 0, 30));

        var result = LearningPaceMeasurementPolicy.measure(packages, 30);
        assertThat(result.measuredPackages()).isEqualTo(2);
        assertThat(result.studyDays()).isEqualTo(2);
        assertThat(result.estimatedMinutes()).isEqualTo(200);
        assertThat(result.actualMinutes()).isEqualTo(270);
        assertThat(result.percentOfEstimate()).isNull();
    }

    private static com.jlas.learning.dto.LearningPaceMeasurement measureFive(int actual, int pace) {
        List<LearningPathPackage> packages = new ArrayList<>();
        for (int day = 1; day <= 5; day++) packages.add(completed(day, 100, actual));
        return LearningPaceMeasurementPolicy.measure(packages, pace);
    }
}
