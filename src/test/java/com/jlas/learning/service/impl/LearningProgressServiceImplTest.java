package com.jlas.learning.service.impl;

import com.jlas.auth.entity.User;
import com.jlas.common.event.LearningEvent;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.Lesson;
import com.jlas.learning.entity.LessonProgress;
import com.jlas.learning.repository.LearningCatalogRepository;
import com.jlas.learning.repository.LearningLessonContentRepository;
import com.jlas.learning.repository.LessonProgressRepository;
import com.jlas.learning.service.LessonAccessPolicy;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LearningProgressServiceImplTest {
    @Mock LessonProgressRepository progressRepository;
    @Mock LearningCatalogRepository catalog;
    @Mock LearningLessonContentRepository contentRepository;
    @Mock LessonAccessPolicy accessPolicy;
    @Mock EntityManager em;
    @Mock ApplicationEventPublisher events;
    private LearningProgressServiceImpl service;

    @BeforeEach void setUp() {
        service = new LearningProgressServiceImpl(progressRepository, catalog, contentRepository,
                List.of(accessPolicy), em, events);
    }

    private Lesson lesson() {
        return Lesson.builder().id(8L).estimatedMinutes(10).build();
    }

    @Test void startsNewLessonOnceAndPublishesOneEvent() {
        var lesson = lesson();
        when(catalog.findPublishedLessonDetail(8L)).thenReturn(Optional.of(lesson));
        when(progressRepository.findByUserIdAndLessonId(3L, 8L)).thenReturn(Optional.empty());
        when(em.getReference(User.class, 3L)).thenReturn(User.builder().id(3L).build());
        var response = service.start(3L, 8L);
        assertThat(response.status()).isEqualTo("IN_PROGRESS");
        assertThat(response.startedAt()).isNotNull();
        verify(progressRepository).save(argThat(p -> p.getLesson() == lesson && "IN_PROGRESS".equals(p.getStatus())));
        verify(events).publishEvent(any(LearningEvent.class));
    }

    @Test void repeatedStartAndCompletionDoNotRepeatSideEffects() {
        var lesson = lesson();
        var progress = LessonProgress.builder().lesson(lesson).status("COMPLETED")
                .startedAt(LocalDateTime.of(2026, 1, 1, 12, 0))
                .completedAt(LocalDateTime.of(2026, 1, 1, 12, 5)).build();
        when(catalog.findPublishedLessonDetail(8L)).thenReturn(Optional.of(lesson));
        when(progressRepository.findByUserIdAndLessonId(3L, 8L)).thenReturn(Optional.of(progress));
        assertThat(service.start(3L, 8L).status()).isEqualTo("COMPLETED");
        assertThat(service.complete(3L, 8L).completedAt()).isEqualTo(progress.getCompletedAt());
        verify(progressRepository, never()).save(any());
        verifyNoInteractions(events, contentRepository);
    }

    @Test void completionCreditsTimeAndVocabularyAndManualPolicyRunsFirst() {
        var lesson = lesson();
        var progress = LessonProgress.builder().lesson(lesson).status("IN_PROGRESS")
                .startedAt(LocalDateTime.now().minusMinutes(30)).build();
        when(catalog.findPublishedLessonDetail(8L)).thenReturn(Optional.of(lesson));
        when(progressRepository.findByUserIdAndLessonId(3L, 8L)).thenReturn(Optional.of(progress));
        when(contentRepository.countVocabularyByLessonId(8L)).thenReturn(4L);
        assertThat(service.completeByLearner(3L, 8L).status()).isEqualTo("COMPLETED");
        verify(accessPolicy).checkManualCompletion(3L, 8L);
        verify(progressRepository).save(progress);
        var event = ArgumentCaptor.forClass(LearningEvent.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().minutes()).isEqualTo(10);
        assertThat(event.getValue().vocabularyCount()).isEqualTo(4);
        assertThat(event.getValue().referenceId()).isEqualTo(8L);
        assertThat(progress.getCompletedAt()).isNotNull();
    }

    @Test void statusIsSyntheticForMissingProgressAndMissingLessonIsNotFound() {
        when(catalog.findPublishedLessonDetail(8L)).thenReturn(Optional.of(lesson()));
        when(progressRepository.findByUserIdAndLessonId(3L, 8L)).thenReturn(Optional.empty());
        assertThat(service.status(3L, 8L).status()).isEqualTo("NOT_STARTED");
        assertThatThrownBy(() -> service.status(3L, 0L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> service.complete(3L, 99L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
