package com.jlas.learning.service.impl;

import com.jlas.assessment.entity.AssessmentQuestion;
import com.jlas.assessment.repository.AssessmentQuestionRepository;
import com.jlas.auth.entity.User;
import com.jlas.learning.entity.LearningActivityMember;
import com.jlas.learning.entity.LearningPathPackage;
import com.jlas.learning.entity.UserLearningPath;
import com.jlas.learning.entity.UserLearningPathItem;
import com.jlas.learning.enums.LearningActivityState;
import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.enums.LearningExperienceVersion;
import com.jlas.learning.enums.LearningMemberType;
import com.jlas.learning.repository.*;
import com.jlas.learning.service.ComprehensionExerciseCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HeldComprehensionQuestionPrunerTest {
    @Mock UserLearningPathItemRepository items;
    @Mock LearningActivityMemberRepository members;
    @Mock LearningMicroCheckStateRepository checkStates;
    @Mock LearningQuizSessionRepository quizSessions;
    @Mock LearningStudySessionRepository studySessions;
    @Mock AssessmentQuestionRepository questions;
    @Mock ComprehensionExerciseCatalog catalog;
    @InjectMocks HeldComprehensionQuestionPruner pruner;

    @Test void ignoresForeignAndLegacyPathsWithoutRepositoryAccess() {
        var path = path();
        assertThat(pruner.prune(8L, path)).isEqualTo(new HeldComprehensionQuestionPruner.Report(0, 0));
        path.setExperienceVersion(LearningExperienceVersion.LEGACY_V1);
        assertThat(pruner.prune(7L, path)).isEqualTo(new HeldComprehensionQuestionPruner.Report(0, 0));
        assertThat(pruner.prune(7L, null)).isEqualTo(new HeldComprehensionQuestionPruner.Report(0, 0));
        verifyNoInteractions(items, members, checkStates, quizSessions, studySessions, questions, catalog);
    }

    @Test void removesSwitchedOffActivityWhenAnotherActivityRemainsInChapter() {
        var path = path();
        var pack = LearningPathPackage.builder().id(9L).build();
        var held = activity(2L, pack, LearningActivityType.READING, LearningActivityState.LOCKED);
        var sibling = activity(3L, pack, LearningActivityType.VOCABULARY, LearningActivityState.LOCKED);
        var member = LearningActivityMember.builder().activity(held)
                .memberType(LearningMemberType.COMPREHENSION_QUESTION).canonicalId(10L).build();
        when(items.findByPathForUpdate(1L)).thenReturn(List.of(held, sibling));
        when(members.findByActivityIdsInOrder(List.of(2L))).thenReturn(List.of(member));
        when(questions.findAllById(any())).thenReturn(List.of(AssessmentQuestion.builder().id(10L).isActive(false).build()));
        when(studySessions.findByActivityId(2L)).thenReturn(Optional.empty());
        when(checkStates.findByActivityIdOrderByBatchIndex(2L)).thenReturn(List.of());
        when(quizSessions.findByActivityIdOrderByIdAsc(2L)).thenReturn(List.of());

        assertThat(pruner.prune(7L, path)).isEqualTo(new HeldComprehensionQuestionPruner.Report(1, 0));
        var order = inOrder(members, items);
        order.verify(members).deleteAll(List.of(member));
        order.verify(members).flush();
        order.verify(items).delete(held);
    }

    @Test void keepsSwitchedOffQuestionsWhenLearnerAlreadyStarted() {
        var path = path();
        var held = activity(2L, null, LearningActivityType.LISTENING, LearningActivityState.STUDYING);
        var member = LearningActivityMember.builder().activity(held)
                .memberType(LearningMemberType.COMPREHENSION_QUESTION).canonicalId(10L).build();
        when(items.findByPathForUpdate(1L)).thenReturn(List.of(held));
        when(members.findByActivityIdsInOrder(List.of(2L))).thenReturn(List.of(member));
        when(questions.findAllById(any())).thenReturn(List.of(AssessmentQuestion.builder().id(10L).isActive(false).build()));
        when(studySessions.findByActivityId(2L)).thenReturn(Optional.of(mock(com.jlas.learning.entity.LearningStudySession.class)));

        assertThat(pruner.prune(7L, path)).isEqualTo(new HeldComprehensionQuestionPruner.Report(0, 0));
        verify(members, never()).deleteAll(any());
        verify(items, never()).delete(any());
    }

    private static UserLearningPath path() {
        return UserLearningPath.builder().id(1L).user(User.builder().id(7L).build())
                .experienceVersion(LearningExperienceVersion.INTERACTIVE_V2).build();
    }

    private static UserLearningPathItem activity(Long id, LearningPathPackage pack,
            LearningActivityType type, LearningActivityState state) {
        return UserLearningPathItem.builder().id(id).learningPackage(pack)
                .activityType(type).activityState(state).build();
    }
}
