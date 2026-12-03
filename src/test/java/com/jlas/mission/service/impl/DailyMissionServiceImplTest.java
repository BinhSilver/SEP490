package com.jlas.mission.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.entity.MissionDefinition;
import com.jlas.mission.entity.UserMission;
import com.jlas.mission.enums.MissionCode;
import com.jlas.mission.repository.MissionDefinitionRepository;
import com.jlas.mission.repository.MissionJdbcRepository;
import com.jlas.mission.repository.UserMissionRepository;
import com.jlas.mission.service.UserZoneService;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.moderation.credit.service.UserCreditService.CreditResult;
import com.jlas.notification.service.UserNotificationPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DailyMissionServiceImplTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 3);
    @Mock MissionDefinitionRepository definitions;
    @Mock UserMissionRepository missions;
    @Mock MissionJdbcRepository jdbc;
    @Mock UserNotificationPort notifications;
    @Mock UserCreditService credits;
    @Mock UserZoneService zones;
    DailyMissionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DailyMissionServiceImpl(definitions, missions, jdbc, notifications, credits, zones,
                new MissionClock(Clock.fixed(Instant.parse("2026-12-02T18:00:00Z"), ZoneId.of("UTC"))));
    }

    @Test
    void advanceIgnoresInactiveNonDailyAndNonPositiveEvents() {
        MissionDefinition inactive = definition(MissionCode.COMPLETE_LESSON, 1, 10);
        inactive.setIsActive(false);
        when(definitions.findByCode("COMPLETE_LESSON")).thenReturn(Optional.of(inactive));
        service.advance(7L, MissionCode.COMPLETE_LESSON, DAY, 1);
        inactive.setIsActive(true);
        inactive.setMissionType("STREAK");
        service.advance(7L, MissionCode.COMPLETE_LESSON, DAY, 1);
        inactive.setMissionType("DAILY");
        service.advance(7L, MissionCode.COMPLETE_LESSON, DAY, 0);
        verifyNoInteractions(jdbc, missions, notifications);
    }

    @Test
    void advanceCapsProgressAndAnnouncesCompletionOnce() {
        MissionDefinition definition = definition(MissionCode.COMPLETE_LESSON, 2, 10);
        when(definitions.findByCode("COMPLETE_LESSON")).thenReturn(Optional.of(definition));
        UserMission mission = UserMission.builder().id(42L).missionDefinition(definition).progressCount(1).build();
        when(missions.findForUpdate(7L, 11L, DAY.toString())).thenReturn(Optional.of(mission));
        service.advance(7L, MissionCode.COMPLETE_LESSON, DAY, 5);
        assertThat(mission.getProgressCount()).isEqualTo(2);
        assertThat(mission.getCompletedAt()).isNotNull();
        verify(notifications).notifyUser(eq(7L), eq("MISSION"), anyString(), contains("+10 CP"),
                eq("/goals"), eq("mission-ready:COMPLETE_LESSON:" + DAY));
        service.advance(7L, MissionCode.COMPLETE_LESSON, DAY, 1);
        verify(notifications, times(1)).notifyUser(anyLong(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void claimRejectsUnknownOrIncompleteMission() {
        assertCode(ErrorCode.NOT_FOUND, () -> service.claim(7L, "UNKNOWN"));
        MissionDefinition definition = definition(MissionCode.COMPLETE_LESSON, 1, 10);
        when(definitions.findByCode("COMPLETE_LESSON")).thenReturn(Optional.of(definition));
        when(zones.zoneOf(7L)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(missions.findForUpdate(7L, 11L, DAY.toString()))
                .thenReturn(Optional.of(UserMission.builder().id(42L).build()));
        assertCode(ErrorCode.CONFLICT, () -> service.claim(7L, "COMPLETE_LESSON"));
        verifyNoInteractions(credits);
    }

    @Test
    void checkInClaimCompletesAndPaysWithoutStreakActivity() {
        MissionDefinition definition = definition(MissionCode.DAILY_CHECK_IN, 1, 5);
        when(definitions.findByCode("DAILY_CHECK_IN")).thenReturn(Optional.of(definition));
        when(zones.zoneOf(7L)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        UserMission mission = UserMission.builder().id(42L).build();
        when(missions.findForUpdate(7L, 11L, DAY.toString())).thenReturn(Optional.of(mission));
        when(credits.earn(eq(7L), eq(5), any(), eq("USER_MISSION"), eq(42L), anyString()))
                .thenReturn(new CreditResult(true, 105, 5));
        var result = service.claim(7L, "DAILY_CHECK_IN");
        assertThat(mission.getProgressCount()).isEqualTo(1);
        assertThat(mission.getCompletedAt()).isNotNull();
        assertThat(mission.getClaimedAt()).isNotNull();
        assertThat(result.rewardPoints()).isEqualTo(5);
        assertThat(result.creditBalance()).isEqualTo(105);
        verify(missions).save(mission);
        verifyNoInteractions(notifications);
    }

    @Test
    void repeatedClaimDoesNotPayAgain() {
        MissionDefinition definition = definition(MissionCode.COMPLETE_LESSON, 1, 10);
        when(definitions.findByCode("COMPLETE_LESSON")).thenReturn(Optional.of(definition));
        when(zones.zoneOf(7L)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(missions.findForUpdate(7L, 11L, DAY.toString())).thenReturn(Optional.of(UserMission.builder()
                .id(42L).claimedAt(LocalDateTime.now()).build()));
        when(credits.balance(7L)).thenReturn(50L);
        var result = service.claim(7L, "COMPLETE_LESSON");
        assertThat(result.alreadyClaimed()).isTrue();
        assertThat(result.creditBalance()).isEqualTo(50);
        verify(credits, never()).earn(anyLong(), anyInt(), any(), anyString(), anyLong(), anyString());
    }

    @Test
    void lifetimeMissionOnlyCompletesOnceAndMilestonesAreSortedByTarget() {
        MissionDefinition seven = definition(MissionCode.STREAK_7, 7, 50);
        MissionDefinition three = definition(MissionCode.STREAK_3, 3, 20);
        when(definitions.findByMissionTypeAndIsActiveTrueOrderByDisplayOrderAscIdAsc("STREAK"))
                .thenReturn(List.of(seven, three));
        assertThat(service.activeStreakMilestones()).containsExactly(three, seven);
        UserMission mission = UserMission.builder().id(42L).build();
        when(missions.findForUpdate(7L, 11L, "LIFETIME")).thenReturn(Optional.of(mission));
        assertThat(service.completeLifetime(7L, three)).isTrue();
        assertThat(mission.getProgressCount()).isEqualTo(3);
        assertThat(mission.getClaimedAt()).isNotNull();
        assertThat(service.completeLifetime(7L, three)).isFalse();
        verify(missions, times(1)).save(mission);
    }

    @Test
    void listShowsCheckInAsClaimableAndProgressOfOtherDailyMission() {
        MissionDefinition checkIn = definition(MissionCode.DAILY_CHECK_IN, 1, 5);
        MissionDefinition lesson = definition(MissionCode.COMPLETE_LESSON, 2, 10);
        lesson.setId(12L);
        when(definitions.findByMissionTypeAndIsActiveTrueOrderByDisplayOrderAscIdAsc("DAILY"))
                .thenReturn(List.of(checkIn, lesson));
        when(missions.findWithDefinition(7L, DAY.toString())).thenReturn(List.of(UserMission.builder()
                .missionDefinition(lesson).progressCount(1).build()));
        var items = service.list(7L, DAY);
        assertThat(items).hasSize(2);
        assertThat(items.get(0).completed()).isTrue();
        assertThat(items.get(0).progress()).isEqualTo(1);
        assertThat(items.get(1).completed()).isFalse();
        assertThat(items.get(1).progress()).isEqualTo(1);
    }

    @Test
    void claimReportsReducedCreditAwardWhenDailyCapApplies() {
        MissionDefinition definition = definition(MissionCode.COMPLETE_LESSON, 1, 10);
        when(definitions.findByCode("COMPLETE_LESSON")).thenReturn(Optional.of(definition));
        when(zones.zoneOf(7L)).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(missions.findForUpdate(7L, 11L, DAY.toString())).thenReturn(Optional.of(UserMission.builder()
                .id(42L).completedAt(LocalDateTime.now()).build()));
        when(credits.earn(eq(7L), eq(10), any(), eq("USER_MISSION"), eq(42L), anyString()))
                .thenReturn(new CreditResult(true, 105, 5));
        var result = service.claim(7L, "COMPLETE_LESSON");
        assertThat(result.rewardPoints()).isEqualTo(5);
        assertThat(result.capReached()).isTrue();
    }

    private static MissionDefinition definition(MissionCode code, int target, int reward) {
        return MissionDefinition.builder().id(11L).code(code.name()).missionType(code.type()).title("Lesson")
                .targetCount(target).rewardCredits(reward).isActive(true).build();
    }

    private static void assertCode(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
