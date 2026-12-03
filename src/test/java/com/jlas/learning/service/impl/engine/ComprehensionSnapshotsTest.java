package com.jlas.learning.service.impl.engine;

import com.jlas.learning.dto.ComprehensionExercise;
import com.jlas.learning.dto.ComprehensionExerciseSource;
import com.jlas.learning.enums.LearningActivityType;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComprehensionSnapshotsTest {
    private static ComprehensionExercise exercise(String fingerprint, String revision) {
        return new ComprehensionExercise(fingerprint, "READING", "N5", "text", "O1", "T1", List.of(), revision);
    }

    @Test void combinedRevisionIsStableAndChangesWithAnyExercise() {
        var a = ComprehensionRevision.combined(LearningActivityType.READING, List.of(exercise("f1", "r1"), exercise("f2", "r1")));
        assertThat(a).hasSize(64).isEqualTo(
                ComprehensionRevision.combined(LearningActivityType.READING, List.of(exercise("f1", "r1"), exercise("f2", "r1"))));
        assertThat(ComprehensionRevision.combined(LearningActivityType.READING, List.of(exercise("f1", "r2"), exercise("f2", "r1"))))
                .isNotEqualTo(a);
        assertThat(ComprehensionRevision.combined(LearningActivityType.LISTENING, List.of(exercise("f1", "r1"), exercise("f2", "r1"))))
                .isNotEqualTo(a);
    }

    @Test void sourceSnapshotRoundTripsAndRejectsEmptyOrBrokenJson() {
        String json = ComprehensionSourceSnapshot.toJson(LearningActivityType.LISTENING, 2, "rev",
                new ComprehensionExerciseSource(null, "/audio/a.mp3", "ききます"));
        assertThat(json).contains("\"batchIndex\":2", "\"activityType\":\"LISTENING\"");
        assertThat(ComprehensionSourceSnapshot.parse(json)).contains(new ComprehensionExerciseSource(null, "/audio/a.mp3", "ききます"));
        assertThat(ComprehensionSourceSnapshot.parse("{\"passage\":\" \",\"audioUrl\":null}")).isEmpty();
        assertThat(ComprehensionSourceSnapshot.parse("not json")).isEmpty();
        assertThat(ComprehensionSourceSnapshot.parse(null)).isEmpty();
    }
}
