package com.jlas.learning.service.impl;

import com.jlas.auth.entity.User;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.Lesson;
import com.jlas.learning.dto.LearningPathResponse;
import com.jlas.learning.dto.ReplanRequest;
import com.jlas.learning.dto.ScheduledLearningResource;
import com.jlas.learning.entity.UserLearningPath;
import com.jlas.learning.entity.UserLearningPathItem;
import com.jlas.learning.enums.LearningPhase;
import com.jlas.learning.mapper.LearningMapper;
import com.jlas.learning.repository.LessonProgressRepository;
import com.jlas.learning.repository.UserKnowledgeWeaknessRepository;
import com.jlas.learning.repository.UserLearningPathItemRepository;
import com.jlas.learning.repository.UserLearningPathRepository;
import com.jlas.learning.service.LearningCatalogSource;
import com.jlas.learning.service.LearningScheduleService;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LearningReplanServiceTest {
    @Mock UserLearningPathRepository paths;
    @Mock UserLearningPathItemRepository items;
    @Mock LessonProgressRepository progress;
    @Mock UserKnowledgeWeaknessRepository weaknesses;
    @Mock LearningCatalogSource catalog;
    @Mock LearningScheduleService scheduler;
    @Mock LearningMapper mapper;
    @Mock EntityManager em;
    private LearningReplanService service;

    @BeforeEach void setUp() {
        service = new LearningReplanService(paths, items, progress, weaknesses, catalog, scheduler, mapper, em);
    }

    @Test void requiresExplicitConfirmationAndKnownMode() {
        assertThatThrownBy(() -> service.apply(1L, null)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> service.apply(1L, new ReplanRequest("REMEDIATE", false)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> service.preview(1L, "other")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verifyNoInteractions(paths, items, progress);
    }

    @Test void reportsMissingActivePathAsNotFound() {
        when(paths.findByUserIdAndStatus(1L, "ACTIVE")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.preview(1L, "remediate")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test void previewIsReadOnlyAndNoChangeApplyKeepsVersion() {
        var path = UserLearningPath.builder().id(7L).user(User.builder().id(1L).build())
                .minutesPerDay(30).status("ACTIVE").version(1).build();
        var lesson = Lesson.builder().id(8L).title("Lesson").build();
        var item = UserLearningPathItem.builder().lesson(lesson).phase(LearningPhase.GOAL_LEARNING.name())
                .reasonCode("CURRICULUM").dayNumber(1).estimatedMinutes(5).matchedTagCodes("[]").build();
        when(paths.findByUserIdAndStatus(1L, "ACTIVE")).thenReturn(Optional.of(path));
        when(items.findWithLessonByLearningPathId(7L)).thenReturn(List.of(item));
        when(progress.findCompletedLessonIds(1L)).thenReturn(Set.of());
        when(mapper.readMatchedTags("[]")).thenReturn(List.of());
        when(weaknesses.findByUserIdAndStatusNot(1L, "MASTERED")).thenReturn(List.of());
        when(scheduler.schedule(anyList(), eq(30))).thenAnswer(invocation -> {
            var selections = invocation.<List<com.jlas.learning.dto.SelectedLearningResource>>getArgument(0);
            return List.of(new ScheduledLearningResource(selections.getFirst().resource(), LearningPhase.GOAL_LEARNING,
                    "CURRICULUM", null, Set.of(), 1, 1, 5));
        });
        var preview = service.preview(1L, "remediate");
        assertThat(preview.changesApply()).isFalse();
        assertThat(preview.newTotalLessons()).isEqualTo(1);
        verify(paths, never()).save(any());
        verify(items, never()).saveAll(any());
        var mapped = mock(LearningPathResponse.class);
        when(mapper.toResponse(eq(path), anyList(), anySet(), eq(false))).thenReturn(mapped);
        assertThat(service.apply(1L, new ReplanRequest("REMEDIATE", true))).isSameAs(mapped);
        verify(paths, never()).save(any());
        verify(items, never()).saveAll(any());
    }
}
