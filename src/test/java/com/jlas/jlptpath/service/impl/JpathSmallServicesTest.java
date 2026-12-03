package com.jlas.jlptpath.service.impl;

import com.jlas.assessment.entity.UserLearningSurvey;
import com.jlas.assessment.repository.UserLearningSurveyRepository;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathExtraLink;
import com.jlas.jlptpath.dto.JpathSmartTestSnapshot;
import com.jlas.jlptpath.entity.JpathEntryConsent;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.entity.JpathWarmup;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.repository.JpathEntryConsentRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.service.JpathEntryRoute;
import com.jlas.jlptpath.service.JpathPremiumGate;
import com.jlas.learning.dto.MockTestDestination;
import com.jlas.learning.service.MockTestDestinationProvider;
import com.jlas.mission.config.MissionClock;
import com.jlas.mission.service.UserZoneService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Small JLPT-path services: counters, toggles, routing, consent, clock, warm-up rules, sense groups, gates, links. */
class JpathSmallServicesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private final JpathUserPathRepository paths = mock(JpathUserPathRepository.class);

    @BeforeEach void noAuth() {
        SecurityContextHolder.clearContext();
    }

    private static JpathUserPath path(String level) {
        JpathUserPath p = new JpathUserPath();
        p.setOpenLevel(level);
        return p;
    }

    private void active(Long user, JpathUserPath p) {
        when(paths.findFirstByUserIdAndStatusOrderByIdDesc(user, JpathPathStatus.ACTIVE)).thenReturn(Optional.ofNullable(p));
    }

    @Test void legacyCounterReadsActivePathCount() {
        EntityManager em = mock(EntityManager.class);
        Query q = mock(Query.class);
        when(em.createNativeQuery(contains("user_learning_path"))).thenReturn(q);
        when(q.getSingleResult()).thenReturn(7L);
        assertThat(new JpathLegacyPathCounter(em).activePaths()).isEqualTo(7);
    }

    @Test void extraSkillDayGetAndSetNeedAnActivePath() {
        var svc = new JpathExtraSkillDayService(paths);
        JpathUserPath p = path("N5");
        active(1L, p);
        assertThat(svc.get(1L)).containsEntry("on", false);
        when(paths.findActiveForUpdate(1L)).thenReturn(Optional.of(p));
        assertThat(svc.set(1L, true)).containsEntry("on", true);
        verify(paths).save(p);
        active(2L, null);
        when(paths.findActiveForUpdate(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> svc.get(2L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.JPATH_NO_ACTIVE_PATH));
        assertThatThrownBy(() -> svc.set(2L, false)).isInstanceOf(ApiException.class);
    }

    @Test void commPathPauserFallsBackWithoutGoalTestTableAndEnforcesTheLimit() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        var pauser = new JpathCommPathPauser(db);
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThat(pauser.pauseCommPaths(1L)).isEqualTo(1);

        doThrow(new BadSqlGrammarException("q", "goal", new java.sql.SQLException()))
                .when(db).queryForObject(contains("NOT EXISTS"), eq(Integer.class), any(Object[].class));
        assertThat(pauser.pauseCommPaths(1L)).isEqualTo(1);

        when(db.queryForObject(eq("SELECT COUNT(*) FROM cpath_user_path WHERE user_id = ? AND status = 'ACTIVE'"),
                eq(Integer.class), any(Object[].class))).thenReturn(com.jlas.cpath.CpathService.MAX_ACTIVE);
        assertThatThrownBy(() -> pauser.pauseCommPaths(1L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.MY_PATHS_FULL));

        doThrow(new BadSqlGrammarException("q", "all", new java.sql.SQLException()))
                .when(db).queryForObject(eq("SELECT COUNT(*) FROM cpath_user_path WHERE user_id = ? AND status = 'ACTIVE'"),
                        eq(Integer.class), any(Object[].class));
        assertThat(pauser.pauseCommPaths(1L)).isZero();
    }

    @Test void entryRouterSendsGoalsToTheRightPath() {
        boolean[] on = {true};
        UserLearningSurveyRepository surveys = mock(UserLearningSurveyRepository.class);
        var router = new JpathEntryRouterImpl(() -> on[0], paths, surveys);
        UserLearningSurvey jlpt = new UserLearningSurvey();
        jlpt.setGoal(" jlpt ");
        UserLearningSurvey travel = new UserLearningSurvey();
        travel.setGoal("TRAVEL");
        when(surveys.findById(1L)).thenReturn(Optional.of(jlpt));
        when(surveys.findById(2L)).thenReturn(Optional.of(travel));

        assertThat(router.route(null)).isEqualTo(JpathEntryRoute.LEGACY);
        when(paths.existsByUserIdAndStatus(1L, JpathPathStatus.ACTIVE)).thenReturn(true, false);
        assertThat(router.route(1L)).isEqualTo(JpathEntryRoute.JPATH_PAGE);
        assertThat(router.route(1L)).isEqualTo(JpathEntryRoute.JPATH_START);
        assertThat(router.route(2L)).isEqualTo(JpathEntryRoute.LEGACY);

        ReflectionTestUtils.setField(router, "commPathEnabled", true);
        assertThat(router.route(2L)).isEqualTo(JpathEntryRoute.COMM);
        on[0] = false;
        assertThat(router.route(1L)).isEqualTo(JpathEntryRoute.LEGACY);
    }

    private static JpathSmartTestSnapshot snap(String band, List<String> weak, Integer reading, boolean complete) {
        return new JpathSmartTestSnapshot(9L, "SUBMITTED", "JLPT", band, "N5", 40, 40, 40, false, 40, 40, 40,
                reading, 80, weak, complete);
    }

    @Test void entryConsentOnlyAcceptsAnswersThatWereOffered() {
        var repo = mock(JpathEntryConsentRepository.class);
        var reader = mock(JpathSmartTestReader.class);
        var svc = new JpathEntryConsentService(repo, reader);
        when(repo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(repo.findById(9L)).thenReturn(Optional.empty());

        when(reader.read(1L, 9L)).thenReturn(snap("N5 Căn bản", List.of(), 80, false));
        assertThatThrownBy(() -> svc.save(1L, 9L, null, null)).hasMessageContaining("năm kỹ năng");

        when(reader.read(1L, 9L)).thenReturn(snap("N5 Căn bản", List.of(), 80, true));
        assertThatThrownBy(() -> svc.save(1L, 9L, true, null)).hasMessageContaining("giữ cấp");
        assertThatThrownBy(() -> svc.save(1L, 9L, null, true)).hasMessageContaining("ngày kỹ năng");

        when(reader.read(1L, 9L)).thenReturn(snap("N5 Nhập môn", List.of(), 30, true));
        JpathEntryConsent saved = svc.save(1L, 9L, false, true);
        assertThat(saved.getUserId()).isEqualTo(1L);
        assertThat(saved.getReinforcement()).isFalse();
        assertThat(saved.getExtraSkillDay()).isTrue();

        JpathEntryConsent other = new JpathEntryConsent();
        other.setAttemptId(9L);
        other.setUserId(2L);
        other.setReinforcement(true);
        when(repo.findById(9L)).thenReturn(Optional.of(other));
        assertThat(svc.read(1L, 9L).getReinforcement()).isNull();

        assertThat(JpathEntryConsentService.veryWeak(snap("N5 Căn bản", List.of("VOCAB", "KANJI", "GRAMMAR"), 80, true))).isTrue();
        assertThatThrownBy(() -> svc.requireAnswered(snap("N5 Căn bản", List.of(), 30, true), new JpathEntryConsent(), null))
                .isInstanceOf(ApiException.class);
        svc.requireAnswered(snap("N5 Căn bản", List.of(), 80, true), new JpathEntryConsent(), null);
    }

    @Test void clockCachesZonePerUserAndUsesMissionTime() {
        UserZoneService zones = mock(UserZoneService.class);
        ZoneId tokyo = ZoneId.of("Asia/Tokyo");
        when(zones.zoneOf(1L)).thenReturn(tokyo);
        MissionClock mission = new MissionClock(Clock.fixed(Instant.parse("2026-12-03T16:00:00Z"), ZoneOffset.UTC));
        var clock = new JpathClockImpl(zones, mission);
        assertThat(clock.today(1L)).isEqualTo(LocalDate.of(2026, 12, 4));
        assertThat(clock.zone(1L)).isEqualTo(tokyo);
        verify(zones, times(1)).zoneOf(1L);
        assertThat(clock.now()).isEqualTo(java.time.LocalDateTime.of(2026, 12, 3, 23, 0));
        assertThat(clock.localNow(1L)).isEqualTo(java.time.LocalDateTime.of(2026, 12, 4, 1, 0));
        clock.zone(null);
        verify(zones).zoneOf(null);
    }

    private static JpathWarmup warmup(int attempts, LocalDate started, LocalDate last) {
        JpathWarmup w = new JpathWarmup();
        w.setAttempts(attempts);
        w.setStartedOn(started);
        w.setLastDay(last);
        return w;
    }

    @Test void warmupRulesSpreadPaceAndState() {
        assertThat(JpathWarmupRules.spread(List.of(1, 2, 3, 4, 5, 6), 3)).containsExactly(1, 3, 5);
        assertThat(JpathWarmupRules.spread(List.of(1, 2), 3)).containsExactly(1, 2);
        assertThat(JpathWarmupRules.pacePct(0)).isEqualTo(100);
        assertThat(JpathWarmupRules.pacePct(2)).isEqualTo(75);
        assertThat(JpathWarmupRules.pacePct(9)).isEqualTo(70);
        assertThat(JpathWarmupRules.scale(1, 70)).isEqualTo(1);
        assertThat(JpathWarmupRules.scale(10, 85)).isEqualTo(9);
        assertThat(JpathWarmupRules.scale(0, 70)).isZero();
        assertThat(JpathWarmupRules.passed(16, 20)).isTrue();
        assertThat(JpathWarmupRules.passed(15, 20)).isFalse();
        assertThat(JpathWarmupRules.passed(0, 0)).isFalse();
        assertThat(JpathWarmupRules.weekEnd(TODAY)).isEqualTo(TODAY.plusDays(6));

        assertThat(JpathWarmupRules.state(warmup(1, TODAY, null), TODAY)).isEqualTo(JpathWarmupRules.State.READY);
        assertThat(JpathWarmupRules.state(warmup(1, TODAY, TODAY), TODAY)).isEqualTo(JpathWarmupRules.State.DONE_TODAY);
        assertThat(JpathWarmupRules.state(warmup(5, TODAY, null), TODAY)).isEqualTo(JpathWarmupRules.State.OFFER_LOWER);
        assertThat(JpathWarmupRules.state(warmup(0, TODAY.minusDays(7), null), TODAY)).isEqualTo(JpathWarmupRules.State.OFFER_LOWER);
        JpathWarmup declined = warmup(5, TODAY, null);
        declined.setDeclinedLower(true);
        assertThat(JpathWarmupRules.state(declined, TODAY)).isEqualTo(JpathWarmupRules.State.ASK_MORE);
        JpathWarmup extra = warmup(7, TODAY.minusDays(10), null);
        extra.setExtraLeft(1);
        assertThat(JpathWarmupRules.state(extra, TODAY)).isEqualTo(JpathWarmupRules.State.READY);
        extra.setExtraLeft(0);
        assertThat(JpathWarmupRules.state(extra, TODAY)).isEqualTo(JpathWarmupRules.State.FORCE_LOWER);
        extra.setStatus(JpathWarmup.PASSED);
        assertThat(JpathWarmupRules.state(extra, TODAY)).isEqualTo(JpathWarmupRules.State.PASSED);
        extra.setStatus(JpathWarmup.WAIVED);
        assertThat(JpathWarmupRules.state(extra, TODAY)).isEqualTo(JpathWarmupRules.State.WAIVED);
    }

    @Test void senseGroupsMatchReadingPrefixOrVietnameseMeaning() {
        assertThat(JpathSenseGroups.of("じゃあ、また", null, null)).isEqualTo("FAREWELL");
        assertThat(JpathSenseGroups.of(null, "ありがとうございます", null)).isEqualTo("THANKS");
        assertThat(JpathSenseGroups.of("", "", "xin lỗi, tôi đến muộn")).isEqualTo("SORRY");
        assertThat(JpathSenseGroups.of("", "", "không có gì")).isEqualTo("NOT_AT_ALL");
        assertThat(JpathSenseGroups.of("ねこ", "猫", "con mèo")).isNull();
        assertThat(JpathSenseGroups.of("ねこ", null, "cảm ơnx")).isNull();
    }

    @Test void premiumGateLocksN4AndAboveWithoutPremium() {
        PremiumAccess premium = mock(PremiumAccess.class);
        var gate = new JpathPremiumGate(paths, premium);
        active(1L, path("N3"));
        active(2L, path("N5"));
        assertThat(gate.lockedLevel(1L)).isEqualTo("N3");
        assertThat(gate.status(1L)).isEqualTo(Map.of("locked", true, "level", "N3"));
        assertThat(gate.status(2L)).isEqualTo(Map.of("locked", false));
        assertThat(gate.lockedLevel(null)).isNull();
        assertThatThrownBy(() -> gate.require(1L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.JPATH_PREMIUM_REQUIRED));
        gate.require(2L);
        assertThatThrownBy(() -> gate.requireLevel(2L, "N1")).isInstanceOf(ApiException.class);
        gate.requireLevel(2L, "N5");
        gate.requireLevel(2L, null);
        assertThat(gate.allows(2L, "N2")).isFalse();
        assertThat(gate.allows(2L, "N5")).isTrue();

        when(premium.isActive(1L)).thenReturn(true);
        assertThat(gate.lockedLevel(1L)).isNull();
        assertThat(gate.allows(1L, "N1")).isTrue();
    }

    @Test void extraLinksOpenMockTestOnlyWhenAvailable() {
        MockTestDestinationProvider mocks = mock(MockTestDestinationProvider.class);
        var svc = new JpathExtraLinksServiceImpl(paths, mocks);
        active(1L, path("N4"));
        when(mocks.resolveDestination("N4")).thenReturn(
                new MockTestDestination(true, MockTestDestination.STATUS_AVAILABLE, "/mock/n4", "N4", null, null));
        var view = svc.links(1L);
        assertThat(view.level()).isEqualTo("N4");
        assertThat(view.links()).filteredOn(l -> l.key().equals("MOCK")).singleElement()
                .satisfies(l -> assertThat(l).isEqualTo(new JpathExtraLink("MOCK", "Thi thử N4", "/mock/n4", true, null)));
        assertThat(view.pages()).extracting(JpathExtraLink::key).containsExactly("HISTORY", "KNOWN", "NOTEBOOK");

        active(2L, null);
        var none = svc.links(2L);
        assertThat(none.links()).filteredOn(l -> l.key().equals("MOCK")).singleElement()
                .satisfies(l -> {
                    assertThat(l.available()).isFalse();
                    assertThat(l.label()).isEqualTo("Thi thử");
                    assertThat(l.note()).isEqualTo(JpathExtraLinksServiceImpl.NOT_OPEN);
                });
    }
}
