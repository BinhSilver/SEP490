package com.jlas.learning.service.impl;

import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.enums.LearningMemberType;
import com.jlas.learning.service.impl.LearningWorkloadPolicy.ActivityPlan;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.jlas.learning.enums.LearningActivityType.*;

class LearningDailyWorkloadPackerTest {
    private final LearningDailyWorkloadPacker packer = new LearningDailyWorkloadPacker();

    private ActivityPlan activity(LearningActivityType type, int minutes, Long... ids) {
        return new ActivityPlan(type, LearningMemberType.VOCABULARY_ENTRY, List.of(ids), minutes);
    }

    @Test void packsInCurriculumOrderAtMinuteBoundaryWithoutDroppingMembers() {
        var first = activity(VOCABULARY, 5, 1L);
        var second = activity(KANJI, 5, 2L);
        var third = activity(GRAMMAR, 1, 3L);
        var days = packer.pack(List.of(first, second, third), 10);
        assertThat(days).extracting(LearningDailyWorkloadPacker.PackageSegment::activities)
                .containsExactly(List.of(first, second), List.of(third));
        assertThat(days).extracting(LearningDailyWorkloadPacker.PackageSegment::estimatedMinutes)
                .containsExactly(10, 1);
    }

    @Test void enforcesMemberAndActivityLimitsSeparately() {
        var first = activity(VOCABULARY, 1, 1L, 2L);
        var second = activity(VOCABULARY, 1, 3L);
        var third = activity(READING, 1, 4L);
        var fourth = activity(READING, 1, 5L);
        var days = packer.pack(List.of(first, second, third, fourth), 10,
                Map.of(VOCABULARY, 2), Map.of(READING, 1));
        assertThat(days).extracting(LearningDailyWorkloadPacker.PackageSegment::activities)
                .containsExactly(List.of(first), List.of(second, third), List.of(fourth));
        assertThatThrownBy(() -> packer.pack(List.of(first), 10, Map.of(VOCABULARY, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void continuingChapterUsesRemainingMinutesOnlyWhenFirstActivityFits() {
        var small = activity(VOCABULARY, 3, 1L);
        var large = activity(KANJI, 8, 2L);
        var continued = packer.packContinuing(List.of(small, large), 10, 7);
        assertThat(continued.firstContinuesDay()).isTrue();
        assertThat(continued.segments()).extracting(LearningDailyWorkloadPacker.PackageSegment::estimatedMinutes)
                .containsExactly(3, 8);
        var fresh = packer.packContinuing(List.of(large), 10, 7);
        assertThat(fresh.firstContinuesDay()).isFalse();
        assertThat(fresh.segments()).extracting(LearningDailyWorkloadPacker.PackageSegment::estimatedMinutes)
                .containsExactly(8);
        assertThat(packer.packContinuing(List.of(small), 10, 10).firstContinuesDay()).isFalse();
    }

    @Test void validatesAtomicActivitiesAndBudgets() {
        var oversized = activity(VOCABULARY, 11, 1L);
        assertThat(packer.pack(List.of(), 10)).isEmpty();
        assertThatThrownBy(() -> packer.pack(null, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> packer.pack(List.of(oversized), 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> packer.packContinuing(List.of(oversized), 10, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> packer.packContinuing(List.of(), 10, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
