package com.jlas.mission.service;

import com.jlas.common.event.LearningEvent;
import com.jlas.common.event.LearningEventType;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.enums.MissionCode;
import com.jlas.mission.repository.MissionJdbcRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class LearningEventProcessorTest {
    private final MissionJdbcRepository jdbc = mock(MissionJdbcRepository.class);
    private final DailyGoalService goals = mock(DailyGoalService.class);
    private final DailyMissionService missions = mock(DailyMissionService.class);
    private final UserZoneService zones = mock(UserZoneService.class);
    private final MissionClock clock = new MissionClock(Clock.fixed(Instant.parse("2026-12-03T00:00:00Z"), ZoneId.of("UTC")));
    private final LearningEventProcessor processor = new LearningEventProcessor(jdbc, goals, missions, zones, clock);

    private LearningEvent event(LearningEventType type) {
        return new LearningEvent(type.name(), type, 7L, 9L, 11, 4,
                Instant.parse("2026-12-02T16:30:00Z"));
    }

    @Test
    void replayDoesNotApplyAnyEffects() {
        when(jdbc.recordReceipt(any())).thenReturn(false);
        assertThat(processor.process(event(LearningEventType.LESSON_COMPLETED))).isFalse();
        verifyNoInteractions(goals, missions, zones);
    }

    @Test
    void lessonCompletionCountsVocabularyAndMinutesInLearnerDay() {
        when(jdbc.recordReceipt(any())).thenReturn(true);
        when(zones.zoneOf(7L)).thenReturn(ZoneId.of("Asia/Tokyo"));
        clock.shift(Duration.ofHours(1));
        assertThat(processor.process(event(LearningEventType.LESSON_COMPLETED))).isTrue();
        verify(goals).addActivity(7L, LocalDate.of(2026, 12, 3), 4, 0, 11);
        verify(missions).advance(7L, MissionCode.COMPLETE_LESSON, LocalDate.of(2026, 12, 3), 1);
    }

    @Test
    void progressQuizAndShadowingHaveDistinctEffects() {
        when(jdbc.recordReceipt(any())).thenReturn(true);
        when(zones.zoneOf(7L)).thenReturn(ZoneId.of("UTC"));
        LocalDate day = LocalDate.of(2026, 12, 2);
        processor.process(event(LearningEventType.LESSON_PROGRESS_UPDATED));
        processor.process(event(LearningEventType.LESSON_QUIZ_COMPLETED));
        processor.process(event(LearningEventType.SHADOWING_PUBLISHED));
        processor.process(event(LearningEventType.LESSON_STARTED));
        verify(goals).addActivity(7L, day, 0, 0, 11);
        verify(goals).addActivity(7L, day, 0, 1, 0);
        verifyNoMoreInteractions(goals);
        verify(missions).advance(7L, MissionCode.COMPLETE_QUIZ, day, 1);
        verify(missions).advance(7L, MissionCode.PUBLISH_SHADOWING, day, 1);
        verifyNoMoreInteractions(missions);
    }
}
