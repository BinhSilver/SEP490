package com.jlas.learning.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.learning.entity.LearningPathPackage;
import com.jlas.learning.entity.UserLearningPath;
import com.jlas.learning.entity.UserLearningStage;
import com.jlas.learning.enums.LearningExperienceVersion;
import com.jlas.learning.enums.LearningPackageStatus;
import com.jlas.learning.repository.LearningPathPackageRepository;
import com.jlas.learning.repository.UserLearningPathRepository;
import com.jlas.learning.repository.UserLearningStageRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LearningFinalEligibilityServiceImplTest {
    @Mock UserLearningPathRepository paths;
    @Mock LearningPathPackageRepository packages;
    @Mock UserLearningStageRepository stages;
    @InjectMocks LearningFinalEligibilityServiceImpl service;

    private LearningFinalEligibilityServiceImpl.StageCount count(int index, String level, int completed, int total) {
        return new LearningFinalEligibilityServiceImpl.StageCount((long) index, index, level, "ACTIVE", completed, total);
    }

    @Test void requiresAllPriorWorkAndAtLeastHalfOfTarget() {
        var below = LearningFinalEligibilityServiceImpl.evaluate(List.of(count(1, "N5", 2, 2), count(2, "N4", 49, 100)));
        assertThat(below.eligible()).isFalse();
        assertThat(below.reasonCode()).isEqualTo("TARGET_STAGE_BELOW_THRESHOLD");
        assertThat(below.stages().get(1).percent()).isEqualTo(49);
        var at = LearningFinalEligibilityServiceImpl.evaluate(List.of(count(2, "N4", 1, 2), count(1, "N5", 2, 2)));
        assertThat(at.eligible()).isTrue();
        assertThat(at.targetLevel()).isEqualTo("N4");
        assertThat(at.stages()).extracting(s -> s.stageIndex()).containsExactly(1, 2);
        assertThat(LearningFinalEligibilityServiceImpl.evaluate(List.of(count(1, "N5", 1, 2), count(2, "N4", 2, 2))).reasonCode())
                .isEqualTo("PRIOR_STAGE_INCOMPLETE");
    }

    @Test void blocksMissingContentAndNonJlptTargets() {
        assertThat(LearningFinalEligibilityServiceImpl.evaluate(List.of()).reasonCode()).isEqualTo("BLOCKED_CONTENT");
        assertThat(LearningFinalEligibilityServiceImpl.evaluate(List.of(count(1, "N5", 0, 0))).reasonCode())
                .isEqualTo("BLOCKED_CONTENT");
        assertThat(LearningFinalEligibilityServiceImpl.evaluate(List.of(count(1, "BA", 1, 1))).reasonCode())
                .isEqualTo("NOT_APPLICABLE");
    }

    @Test void countsOnlyPackagesWithStagesAndCompletedStatus() {
        when(packages.findByLearningPathIdOrderByOrderIndex(7L)).thenReturn(List.of(
                LearningPathPackage.builder().stageId(9L).status(LearningPackageStatus.COMPLETED).build(),
                LearningPathPackage.builder().stageId(9L).status(LearningPackageStatus.AVAILABLE).build(),
                LearningPathPackage.builder().stageId(null).status(LearningPackageStatus.COMPLETED).build()));
        when(stages.findByLearningPathIdOrderByStageIndexAsc(7L)).thenReturn(List.of(
                UserLearningStage.builder().id(9L).stageIndex(0).level("N5").status("ACTIVE").build()));
        var result = service.forPath(7L);
        assertThat(result.eligible()).isTrue();
        assertThat(result.stages().getFirst().completedPackages()).isEqualTo(1);
        assertThat(result.stages().getFirst().totalPackages()).isEqualTo(2);
    }

    @Test void rejectsUserWithoutActiveInteractivePath() {
        when(paths.findByUserIdAndStatusAndExperienceVersion(3L, "ACTIVE", LearningExperienceVersion.INTERACTIVE_V2))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.forUser(3L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
