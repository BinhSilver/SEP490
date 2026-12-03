package com.jlas.jlptpath.util;

import com.jlas.flashcard.util.SrsUtil;
import com.jlas.jlptpath.dto.JpathReminderFacts;
import com.jlas.jlptpath.enums.JpathRating;
import com.jlas.jlptpath.enums.JpathSkill;
import com.jlas.jlptpath.enums.JpathStage;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** JpathSrsPolicy, JpathSkillPolicy, JpathGrammarMatcher, JpathReminderComposer, JpathPathLocks, JpathAutoPaceRule. */
class JpathPolicyUtilsTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 9, 0);

    @AfterEach void clear() {
        JpathPathLocks.release();
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test void srsReviewIntervalsAreOrderedHardGoodEasy() {
        var state = new SrsUtil.State(3, 10, new BigDecimal("2.50"), NOW.minusDays(1));
        int hard = JpathSrsPolicy.apply(state, JpathRating.HARD, NOW).intervalDays();
        int good = JpathSrsPolicy.apply(state, JpathRating.GOOD, NOW).intervalDays();
        int easy = JpathSrsPolicy.apply(state, JpathRating.EASY, NOW).intervalDays();
        assertThat(hard).isEqualTo(12);
        assertThat(good).isGreaterThan(hard);
        assertThat(easy).isGreaterThan(good);
        assertThat(JpathSrsPolicy.apply(state, JpathRating.EASY, NOW).nextReviewAt()).isEqualTo(NOW.toLocalDate().plusDays(easy).atStartOfDay());
        var preview = JpathSrsPolicy.previewDays(state, false, NOW);
        assertThat(preview).containsOnlyKeys(JpathRating.FORGOT, JpathRating.HARD, JpathRating.GOOD, JpathRating.EASY)
                .containsEntry(JpathRating.FORGOT, 0).containsEntry(JpathRating.HARD, 12);
        assertThat(JpathSrsPolicy.previewDays(state, true, NOW)).containsOnlyKeys(JpathRating.REMEMBERED, JpathRating.FORGOT);
        assertThat(JpathSrsPolicy.quality(JpathRating.REMEMBERED)).isEqualTo(4);
    }

    @Test void grammarAnswersAreRatedByCorrectnessAndSpeed() {
        assertThat(JpathSrsPolicy.grammarAutoRating(false, 1000, null)).isEqualTo(JpathRating.FORGOT);
        assertThat(JpathSrsPolicy.grammarAutoRating(true, 12_000, null)).isEqualTo(JpathRating.GOOD);
        assertThat(JpathSrsPolicy.grammarAutoRating(true, 12_001, null)).isEqualTo(JpathRating.HARD);
        assertThat(JpathSrsPolicy.grammarAutoRating(true, 10_000, 20)).isEqualTo(JpathRating.GOOD);
        assertThat(JpathSrsPolicy.grammarAutoRating(true, 10_001, 20)).isEqualTo(JpathRating.HARD);
    }

    @Test void skillFloorsTimersAndThresholdsFollowPolicy() {
        assertThat(JpathSkillPolicy.floor("N5", JpathSkill.READING)).isEqualTo(new JpathSkillPolicy.Floor(2, 6, false, 0));
        assertThat(JpathSkillPolicy.floor("N3", JpathSkill.LISTENING)).isEqualTo(new JpathSkillPolicy.Floor(0, 12, false, 5));
        assertThat(JpathSkillPolicy.floor("N1", JpathSkill.READING).needsLong()).isTrue();
        assertThatThrownBy(() -> JpathSkillPolicy.floor("N6", JpathSkill.READING)).isInstanceOf(IllegalArgumentException.class);
        assertThat(JpathSkillPolicy.minutes(JpathSkill.READING, 500, 0, 6, 0)).isCloseTo(8.0, within(1e-9));
        assertThat(JpathSkillPolicy.minutes(JpathSkill.LISTENING, 0, 120, 10, 5)).isCloseTo(3 + 5 + 3.5, within(1e-9));
        assertThat(JpathSkillPolicy.sectionSeconds("N4", 10)).isEqualTo(1000);
        assertThat(JpathSkillPolicy.sectionSeconds("N2", -1)).isZero();
        assertThat(JpathSkillPolicy.sectionPassed(new BigDecimal("32"))).isTrue();
        assertThat(JpathSkillPolicy.sectionPassed(new BigDecimal("31.9"))).isFalse();
        assertThat(JpathSkillPolicy.sectionPassed(null)).isFalse();
        assertThat(JpathSkillPolicy.stageThresholdPct(true)).isEqualTo(60);
        assertThat(JpathSkillPolicy.skillDaysPerWeek(JpathStage.SKILL_PRACTICE))
                .isGreaterThan(JpathSkillPolicy.skillDaysPerWeek(JpathStage.STUDY));
    }

    @Test void grammarMatcherScoresSegmentsInOrderUsingKanjiOrKana() {
        assertThat(JpathGrammarMatcher.alternatives("V(jisho)+つもり")).containsExactly(List.of("つもり"));
        assertThat(JpathGrammarMatcher.alternatives("～場合(ばあい)は")).containsExactly(List.of("場合は"), List.of("ばあいは"));
        assertThat(JpathGrammarMatcher.score("雨の場合は中止です", "～場合(ばあい)は")).isEqualTo(3);
        assertThat(JpathGrammarMatcher.score("あめのばあいは", "～場合(ばあい)は")).isEqualTo(4);
        assertThat(JpathGrammarMatcher.score("行くつもりです", "Vる + つもり")).isEqualTo(3);
        assertThat(JpathGrammarMatcher.score("ばかり", "～ば～ほど")).isZero();
        assertThat(JpathGrammarMatcher.score("行くつもり", "x", List.of("つもり"))).isEqualTo(3);
        assertThat(JpathGrammarMatcher.alternatives(" ")).isEmpty();
    }

    @Test void reminderMessageCombinesDueCardsSkillDayExamAndLowerLevel() {
        var msg = JpathReminderComposer.compose(new JpathReminderFacts(5, true, 12, 3, "N5", "Hiểu đoạn ngắn", null));
        assertThat(msg.title()).isEqualTo(JpathReminderComposer.TITLE);
        assertThat(msg.message()).isEqualTo("5 thẻ đang chờ ôn · Hôm nay là ngày kỹ năng: Đọc Hiểu đoạn ngắn"
                + " · Còn 12 ngày tới kỳ thi · Còn 3 mục N5 chưa học.");
        assertThat(JpathReminderComposer.compose(new JpathReminderFacts(0, false, 0, 0, null, null, null)).message())
                .isEqualTo("Hôm nay là ngày thi.");
        assertThat(JpathReminderComposer.compose(new JpathReminderFacts(0, false, 45, 0, null, null, null)).message())
                .isEqualTo("Phần học hôm nay đang chờ bạn.");
        assertThat(JpathReminderComposer.skillDayText(" ", null)).isEqualTo("Hôm nay là ngày luyện kỹ năng");
    }

    @Test void pathLockIsHeldOnlyInsideATransaction() {
        JpathPathLocks.markHeld();
        assertThat(JpathPathLocks.held()).isFalse();
        TransactionSynchronizationManager.initSynchronization();
        JpathPathLocks.markHeld();
        JpathPathLocks.markHeld();
        assertThat(JpathPathLocks.held()).isTrue();
        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        assertThat(JpathPathLocks.held()).isFalse();
    }

    @Test void autoPaceCapIsThirtyPercentWithinTheLevelLimit() {
        assertThat(JpathAutoPaceRule.cap("N5", 10)).isEqualTo(13);
        assertThat(JpathAutoPaceRule.cap("N5", 45)).isEqualTo(50);
        assertThat(JpathAutoPaceRule.decide(new com.jlas.jlptpath.dto.JpathPaceInput(LocalDate.of(2026, 12, 3), List.of(),
                new com.jlas.jlptpath.dto.JpathSliderValues(10, 5, 2), java.util.Set.of(), java.util.Set.of(), null, null, 0,
                null, 30, false), LocalDate.of(2027, 1, 1), 0)).isNull();
    }
}
