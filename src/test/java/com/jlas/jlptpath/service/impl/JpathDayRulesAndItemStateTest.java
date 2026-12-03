package com.jlas.jlptpath.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.entity.JpathDailyPlan;
import com.jlas.jlptpath.entity.JpathDailyTab;
import com.jlas.jlptpath.entity.JpathSkillSession;
import com.jlas.jlptpath.entity.JpathUserItem;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.entity.JpathVocabulary;
import com.jlas.jlptpath.enums.JpathDayKind;
import com.jlas.jlptpath.enums.JpathItemState;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathNotebookSource;
import com.jlas.jlptpath.enums.JpathRating;
import com.jlas.jlptpath.enums.JpathRetypeVerdict;
import com.jlas.jlptpath.enums.JpathSkill;
import com.jlas.jlptpath.enums.JpathSkillSessionKind;
import com.jlas.jlptpath.enums.JpathStage;
import com.jlas.jlptpath.enums.JpathStudyMode;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathDailyPlanRepository;
import com.jlas.jlptpath.repository.JpathDailyTabRepository;
import com.jlas.jlptpath.repository.JpathSkillSessionRepository;
import com.jlas.jlptpath.repository.JpathStudyEventRepository;
import com.jlas.jlptpath.repository.JpathUserItemRepository;
import com.jlas.jlptpath.repository.JpathVocabularyRepository;
import com.jlas.jlptpath.service.JpathCalendarService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathNotebookChangedEvent;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** JpathDayRules, JpathSkillCarry and JpathItemStateMachine. */
class JpathDayRulesAndItemStateTest {
    private static final LocalDate THURSDAY = LocalDate.of(2026, 12, 3);
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private static final LocalDateTime NOW = THURSDAY.atTime(9, 0);

    private final JpathCalendarService calendar = mock(JpathCalendarService.class);
    private final JpathDailyPlanRepository plans = mock(JpathDailyPlanRepository.class);

    private static JpathUserPath path(boolean kanaTab, LocalDateTime kanaDone) {
        JpathUserPath p = new JpathUserPath();
        p.setUserId(1L);
        p.setCreatedAt(LocalDateTime.of(2026, 11, 1, 8, 0));
        p.setKanaTab(kanaTab);
        p.setKanaCompletedAt(kanaDone);
        return p;
    }

    /** Skill days on Tuesdays. */
    private void tuesdaySkillDays(JpathDayKind today) {
        when(calendar.dayKind(any(), any(), any())).thenAnswer(i ->
                ((LocalDate) i.getArgument(2)).getDayOfWeek() == java.time.DayOfWeek.TUESDAY ? JpathDayKind.SKILL : JpathDayKind.STUDY);
        when(calendar.dayKind(any(), any(), any(), eq(false))).thenReturn(today);
    }

    @Test void studyDayBecomesMakeUpSkillDayWhileThisWeeksSkillDayIsOwed() {
        tuesdaySkillDays(JpathDayKind.STUDY);
        JpathUserLevel level = JpathUserLevel.builder().level("N5").build();
        when(plans.findByUserIdAndStudyDayBetween(1L, MONDAY, THURSDAY.minusDays(1))).thenReturn(List.of());
        var plan = JpathDayRules.dayPlan(null, calendar, plans, path(false, null), level, THURSDAY);
        assertThat(plan).isEqualTo(new JpathDayRules.DayPlan(JpathDayKind.SKILL, true, false, false));

        JpathDailyPlan done = JpathDailyPlan.builder().dayKind(JpathDayKind.SKILL).allDoneAt(NOW).build();
        when(plans.findByUserIdAndStudyDayBetween(1L, MONDAY, THURSDAY.minusDays(1))).thenReturn(List.of(done));
        assertThat(JpathDayRules.dayPlan(null, calendar, plans, path(false, null), level, THURSDAY).kind())
                .isEqualTo(JpathDayKind.STUDY);
        assertThat(JpathDayRules.owedSkillDays(calendar, plans, path(false, null), JpathStage.STUDY, MONDAY)).isZero();
    }

    @Test void kanaPhaseTurnsCalendarSkillDayIntoStudyAndOwesNothing() {
        tuesdaySkillDays(JpathDayKind.SKILL);
        JpathUserLevel level = JpathUserLevel.builder().level("N5").build();
        var plan = JpathDayRules.dayPlan(null, calendar, plans, path(true, null), level, THURSDAY);
        assertThat(plan).isEqualTo(new JpathDayRules.DayPlan(JpathDayKind.STUDY, false, true, false));
        assertThat(JpathDayRules.owedSkillDays(calendar, plans, path(true, null), JpathStage.STUDY, THURSDAY)).isZero();
        // kana finished on Wednesday: Tuesday's skill day is not owed
        assertThat(JpathDayRules.owedSkillDays(calendar, plans, path(true, LocalDateTime.of(2026, 12, 2, 10, 0)),
                JpathStage.STUDY, THURSDAY)).isZero();
    }

    private static List<String> rows(List<JpathDailyTab> tabs) {
        return tabs.stream().map(t -> t.getTab() + ":" + t.getNewTarget() + "/" + t.getReviewCap()).toList();
    }

    @Test void tabRowsFollowTheDayKindTable() {
        var s = new JpathSliderValues(10, 5, 2);
        assertThat(rows(JpathDayRules.tabRows(JpathDayKind.STUDY, false, true, JpathStudyMode.COMBINED, s, 30, 2)))
                .containsExactly("VOCAB:10/20", "KANJI:5/10", "GRAMMAR:2/4");
        assertThat(rows(JpathDayRules.tabRows(JpathDayKind.STUDY, true, true, JpathStudyMode.COMBINED, s, 30, 3)))
                .containsExactly("VOCAB:0/20", "KANJI:0/10", "GRAMMAR:0/4", "KANA:3/20");
        assertThat(rows(JpathDayRules.tabRows(JpathDayKind.SKILL, false, true, JpathStudyMode.COMBINED, s, 30, 2)))
                .containsExactly("VOCAB:0/20", "KANJI:0/10", "GRAMMAR:0/4", "KANA:0/20", "SKILL:2/0");
        assertThat(rows(JpathDayRules.tabRows(JpathDayKind.REVIEW_ONLY, false, false, JpathStudyMode.COMBINED, s, 30, 2)))
                .containsExactly("VOCAB:0/40", "KANJI:0/20", "GRAMMAR:0/8");
        assertThat(rows(JpathDayRules.tabRows(JpathDayKind.REST, false, false, JpathStudyMode.COMBINED, s, 30, 2)))
                .containsExactly("VOCAB:0/20", "KANJI:0/10", "GRAMMAR:0/4");
    }

    @Test void applyRowsUpdatesExistingTabsAddsMissingAndSkipsKeptAndSkill() {
        JpathDailyPlan plan = JpathDailyPlan.builder().id(5L).build();
        JpathDailyTab vocab = JpathDailyTab.builder().tab(JpathTab.VOCAB).newTarget(3).reviewCap(6).build();
        JpathDailyTab grammar = JpathDailyTab.builder().tab(JpathTab.GRAMMAR).newTarget(2).reviewCap(4).build();
        JpathDailyTab skill = JpathDailyTab.builder().tab(JpathTab.SKILL).newTarget(1).reviewCap(0).build();
        var fresh = JpathDayRules.tabRows(JpathDayKind.SKILL, false, false, JpathStudyMode.COMBINED,
                new JpathSliderValues(10, 5, 2), 30, 2);
        JpathDailyTabRepository repo = mock(JpathDailyTabRepository.class);
        JpathDayRules.applyRows(plan, List.of(vocab, grammar, skill), fresh, Set.of(JpathTab.GRAMMAR), NOW, repo);
        assertThat(vocab.getNewTarget()).isZero();
        assertThat(vocab.getReviewCap()).isEqualTo(20);
        assertThat(vocab.getDoneAt()).isEqualTo(NOW);
        assertThat(grammar.getNewTarget()).isEqualTo(2);
        assertThat(skill.getNewTarget()).isEqualTo(1);
        verify(repo).save(org.mockito.ArgumentMatchers.argThat(t -> t.getTab() == JpathTab.KANJI && t.getPlanId() == 5L
                && t.getDoneAt() != null));

        JpathDailyTab study = JpathDailyTab.builder().tab(JpathTab.VOCAB).newTarget(4).doneAt(NOW).build();
        JpathDayRules.markZeroTargetDone(study, NOW);
        assertThat(study.getDoneAt()).isNull();
    }

    private static JpathSkillSession session(JpathSkill skill, LocalDate day, Long planId) {
        return JpathSkillSession.builder().skill(skill).kind(JpathSkillSessionKind.DAY).studyDay(day).planId(planId)
                .completedAt(day.atTime(20, 0)).build();
    }

    @Test void skillCarryCountsOwedSessionsOfTheLastTwoWeeks() {
        tuesdaySkillDays(JpathDayKind.STUDY);
        JpathSkillSessionRepository sessions = mock(JpathSkillSessionRepository.class);
        LocalDate windowStart = MONDAY.minusWeeks(2);
        when(sessions.findByUserIdAndKindAndStudyDayBetweenAndCompletedAtIsNotNull(1L, JpathSkillSessionKind.DAY,
                windowStart, MONDAY.minusDays(1))).thenReturn(List.of(session(JpathSkill.READING, LocalDate.of(2026, 11, 17), 1L)));
        JpathDailyPlan skillPlan = JpathDailyPlan.builder().id(9L).dayKind(JpathDayKind.SKILL).build();
        when(plans.findByUserIdAndStudyDayBetween(1L, MONDAY, THURSDAY)).thenReturn(List.of(skillPlan));
        when(sessions.findByUserIdAndKindAndStudyDayBetweenAndCompletedAtIsNotNull(1L, JpathSkillSessionKind.DAY,
                MONDAY, THURSDAY)).thenReturn(List.of(
                        session(JpathSkill.LISTENING, THURSDAY, null),
                        session(JpathSkill.READING, LocalDate.of(2026, 12, 1), 9L)));

        var carry = JpathSkillCarry.compute(calendar, plans, sessions, path(false, null), JpathStage.STUDY, THURSDAY);
        // 2 Tuesdays × 2 skills − 1 reading done − 1 listening paid today (the skill-day session does not count)
        assertThat(carry.owed()).isEqualTo(2);
        assertThat(carry.skill()).isEqualTo(JpathSkill.READING);
        assertThat(carry.doneToday()).isTrue();
        assertThat(carry.offerToday()).isFalse();
        assertThat(JpathSkillCarry.compute(calendar, plans, sessions, null, JpathStage.STUDY, THURSDAY))
                .isEqualTo(JpathSkillCarry.Carry.NONE);
    }

    // ---- item state machine ----

    private final JpathClock clock = mock(JpathClock.class);
    private final JpathUserItemRepository items = mock(JpathUserItemRepository.class);
    private final JpathStudyEventRepository events = mock(JpathStudyEventRepository.class);
    private final JpathVocabularyRepository vocabulary = mock(JpathVocabularyRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final JpathItemStateMachine machine = new JpathItemStateMachine(clock, items, events, vocabulary, publisher);

    @BeforeEach void clock() {
        when(clock.localNow(1L)).thenReturn(NOW);
        when(clock.today(1L)).thenReturn(THURSDAY);
        when(items.save(any())).thenAnswer(i -> i.getArgument(0));
        when(vocabulary.findById("v1")).thenReturn(Optional.of(JpathVocabulary.builder().dictionaryEntryId(77L).build()));
    }

    private static JpathUserItem item(JpathItemType type, JpathItemState state) {
        return JpathUserItem.builder().userId(1L).itemType(type).itemCode("v1").level("N5").state(state).build();
    }

    @Test void startLearningAndEnsureRowCreateLearningRows() {
        when(items.findByUserIdAndItemTypeAndItemCode(anyLong(), any(), anyString())).thenReturn(Optional.empty());
        JpathUserItem grammar = machine.startLearning(1L, JpathItemType.GRAMMAR, "g1", "N5", null);
        assertThat(grammar.getState()).isEqualTo(JpathItemState.LEARNING);
        assertThat(grammar.getFirstLearnedAt()).isEqualTo(NOW);
        assertThat(grammar.getNextReviewAt()).isNull();
        JpathUserItem vocab = machine.startLearning(1L, JpathItemType.VOCAB, "v1", "N5", JpathRating.GOOD);
        assertThat(vocab.getNextReviewAt()).isAfter(NOW);
        assertThat(vocab.getCorrectStreak()).isEqualTo(1);
        assertThat(machine.ensureRow(1L, JpathItemType.KANJI, "k1", "N5").getNextReviewAt()).isEqualTo(THURSDAY.atStartOfDay());
    }

    @Test void thirdForgetOnDifferentDaysMovesVocabIntoTheNotebookAndPublishes() {
        JpathUserItem i = item(JpathItemType.VOCAB, JpathItemState.LEARNING);
        i.setForgetCount(2);
        i.setCorrectStreak(4);
        machine.rate(i, JpathRating.FORGOT);
        assertThat(i.getState()).isEqualTo(JpathItemState.NOTEBOOK);
        assertThat(i.getNotebookSource()).isEqualTo(JpathNotebookSource.FORGOT_3);
        assertThat(i.getCorrectStreak()).isZero();
        assertThat(i.getNextReviewAt()).isBeforeOrEqualTo(THURSDAY.atStartOfDay());
        verify(publisher).publishEvent(new JpathNotebookChangedEvent(1L, 77L, true));

        JpathUserItem sameDay = item(JpathItemType.VOCAB, JpathItemState.LEARNING);
        sameDay.setForgetCount(2);
        when(events.existsForgotToday(1L, JpathItemType.VOCAB, "v1", THURSDAY)).thenReturn(true);
        machine.rate(sameDay, JpathRating.FORGOT);
        assertThat(sameDay.getForgetCount()).isEqualTo(2);
        assertThat(sameDay.getState()).isEqualTo(JpathItemState.LEARNING);
    }

    @Test void thirdNotebookHitOnANewDayLeavesTheNotebookAndTopicPendingIsCounted() {
        JpathUserItem i = item(JpathItemType.VOCAB, JpathItemState.NOTEBOOK);
        i.setNotebookHits(2);
        i.setNotebookLastHitDay(THURSDAY.minusDays(1));
        i.setKnownSource(JpathItemStateMachine.TOPIC_PENDING);
        machine.rate(i, JpathRating.GOOD);
        assertThat(i.getState()).isEqualTo(JpathItemState.LEARNING);
        assertThat(i.getNotebookHits()).isZero();
        assertThat(i.getKnownSource()).isNull();
        assertThat(i.getCountedAt()).isEqualTo(NOW);
        verify(publisher).publishEvent(new JpathNotebookChangedEvent(1L, 77L, false));

        JpathUserItem missed = item(JpathItemType.KANJI, JpathItemState.NOTEBOOK);
        missed.setNotebookHits(2);
        machine.rate(missed, JpathRating.FORGOT);
        assertThat(missed.getNotebookHits()).isZero();
        assertThat(missed.getState()).isEqualTo(JpathItemState.NOTEBOOK);
    }

    @Test void wrongInCheckSendsGrammarBackToLearningAndVocabToTheNotebook() {
        JpathUserItem grammar = item(JpathItemType.GRAMMAR, JpathItemState.KNOWN);
        grammar.setKnownSource("USER");
        machine.wrongInCheck(grammar, JpathNotebookSource.QUIZ);
        assertThat(grammar.getState()).isEqualTo(JpathItemState.LEARNING);
        assertThat(grammar.getKnownSource()).isNull();
        assertThat(grammar.getNextReviewAt()).isEqualTo(THURSDAY.atStartOfDay());

        JpathUserItem known = item(JpathItemType.KANJI, JpathItemState.KNOWN);
        machine.wrongInCheck(known, JpathNotebookSource.QUIZ);
        assertThat(known.getNotebookSource()).isEqualTo(JpathNotebookSource.KNOWN_WRONG);
        JpathUserItem learning = item(JpathItemType.KANJI, JpathItemState.LEARNING);
        machine.wrongInCheck(learning, JpathNotebookSource.MICRO_CHECK);
        assertThat(learning.getNotebookSource()).isEqualTo(JpathNotebookSource.MICRO_CHECK);
        verify(publisher, never()).publishEvent(any());

        assertThatThrownBy(() -> machine.toNotebook(item(JpathItemType.GRAMMAR, JpathItemState.LEARNING), JpathNotebookSource.QUIZ))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.JPATH_GRAMMAR_NO_NOTEBOOK));
        JpathUserItem fromTest = item(JpathItemType.GRAMMAR, JpathItemState.LEARNING);
        machine.toNotebook(fromTest, JpathNotebookSource.SMART_TEST);
        assertThat(fromTest.getState()).isEqualTo(JpathItemState.NOTEBOOK);
    }

    @Test void knownDueNextWeekRetypeAndHardRules() {
        JpathUserItem i = item(JpathItemType.VOCAB, JpathItemState.NOTEBOOK);
        i.setFirstLearnedAt(NOW.minusDays(3));
        machine.markKnown(i, JpathItemStateMachine.KNOWN_BY_USER);
        assertThat(i.getState()).isEqualTo(JpathItemState.KNOWN);
        assertThat(i.getCountedAt()).isEqualTo(NOW);
        assertThat(i.getNotebookSource()).isNull();
        verify(publisher).publishEvent(new JpathNotebookChangedEvent(1L, 77L, false));

        machine.dueNextWeek(i);
        assertThat(i.getState()).isEqualTo(JpathItemState.LEARNING);
        assertThat(i.getNextReviewAt()).isEqualTo(THURSDAY.plusDays(7).atStartOfDay());

        i.setCorrectStreak(1);
        assertThat(machine.retypeDue(i)).isFalse();
        i.setCorrectStreak(2);
        assertThat(machine.retypeDue(i)).isTrue();
        machine.retyped(i, JpathRetypeVerdict.EXACT);
        assertThat(i.getCorrectStreak()).isZero();
        i.setForgetCount(5);
        assertThat(machine.hard(i)).isTrue();
        assertThat(machine.retypeDue(i)).isTrue();
        assertThat(machine.retypeDue(item(JpathItemType.KANJI, JpathItemState.LEARNING))).isFalse();
    }
}
