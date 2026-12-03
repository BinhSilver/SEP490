package com.jlas.jlptpath.util;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.enums.JpathDayKind;
import com.jlas.jlptpath.enums.JpathMockSection;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathStudyMode;
import com.jlas.jlptpath.enums.JpathTab;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Small JLPT-path rule classes: calendar, keys, levels, layout, audio, redirects, rewards, sizing, days, sliders. */
class JpathRulesTest {
    @Test void examCalendarFindsFirstSundayOfJulyOrDecember() {
        assertThat(JpathExamCalendar.nextSessionOnOrAfter(LocalDate.of(2026, 12, 3))).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(JpathExamCalendar.nextSessionOnOrAfter(LocalDate.of(2026, 12, 7))).isEqualTo(LocalDate.of(2027, 7, 4));
        assertThat(JpathExamCalendar.nextSessionOnOrAfter(LocalDate.of(2026, 7, 5))).isEqualTo(LocalDate.of(2026, 7, 5));
    }

    @Test void grammarKeyKeepsJapaneseOnlyAndNeedsTwoCharacters() {
        assertThat(JpathGrammarKey.of("〜について(ni tsuite)")).isEqualTo("について");
        assertThat(JpathGrammarKey.of("ナガラ")).isEqualTo("ながら");
        assertThat(JpathGrammarKey.of("V＋て")).isEmpty();
        assertThat(JpathGrammarKey.of(null)).isEmpty();
    }

    @Test void openLevelPrefersEstimatedLevelThenBandThenN5() {
        assertThat(JpathOpenLevelRule.openLevel(" n4 ", "N5 Căn bản")).isEqualTo("N4");
        assertThat(JpathOpenLevelRule.openLevel("BELOW_N5", "N3 Nhập môn")).isEqualTo("N3");
        assertThat(JpathOpenLevelRule.openLevel(null, null)).isEqualTo("N5");
    }

    @Test void printLayoutFitsCopiesIntoTenSquaresWithFortyPercentFaded() {
        assertThat(JpathPrintLayout.cells(1)).satisfies(c -> {
            assertThat(c.faded()).isEqualTo(4);
            assertThat(c.blank()).isEqualTo(6);
            assertThat(c.units()).isEqualTo(1);
        });
        assertThat(JpathPrintLayout.cells(3).faded() + JpathPrintLayout.cells(3).blank()).isEqualTo(3);
        assertThat(JpathPrintLayout.cells(25).units()).isEqualTo(10);
        assertThatThrownBy(() -> JpathPrintLayout.cells(0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(JpathPrintLayout.pages(List.of(1, 2, 3, 4, 5, 6, 7))).hasSize(2).last().isEqualTo(List.of(7));
        assertThat(JpathStrokeSvg.url(0x65E5)).isEqualTo("/assets/kanjivg/kanji/065e5.svg");
    }

    @Test void audioUrlUsesSafeFileOrFallsBackToTts() {
        assertThat(JpathAudio.url("/learning-path/N5/a.mp3", "x")).isEqualTo("/uploads/content-audio/learning-path/N5/a.mp3");
        assertThat(JpathAudio.url("../secret.mp3", "ねこ")).isEqualTo("/api/dictionary/tts?text=%E3%81%AD%E3%81%93");
        assertThat(JpathAudio.url("C:/a.mp3", "a b")).isEqualTo("/api/dictionary/tts?text=a%20b");
        assertThat(JpathAudio.url(null, "あ".repeat(201))).isNull();
        assertThat(JpathAudio.url(" ", null)).isNull();
    }

    @Test void startRedirectFollowsSurveyGoalPathAndAttempt() {
        var base = new JpathStartRedirect.StartState(true, true, "JLPT", true, true, null, null, null);
        assertThat(JpathStartRedirect.resolve(new JpathStartRedirect.StartState(false, true, "JLPT", true, true, null, null, null)))
                .isEqualTo("/survey");
        assertThat(JpathStartRedirect.resolve(new JpathStartRedirect.StartState(true, true, "TRAVEL", true, true, null, null, null)))
                .isEqualTo("/learning");
        assertThat(JpathStartRedirect.resolve(new JpathStartRedirect.StartState(true, true, "JLPT", true, true,
                JpathPathStatus.PAUSED, null, null))).isEqualTo("/learning/jlpt/resume");
        assertThat(JpathStartRedirect.resolve(new JpathStartRedirect.StartState(true, true, "JLPT", false, true, null, null, null)))
                .isEqualTo("/survey?edit=days");
        assertThat(JpathStartRedirect.resolve(new JpathStartRedirect.StartState(true, true, "JLPT", true, false, null, null, null)))
                .isEqualTo("/learning/jlpt/confirm?source=FROM_ZERO");
        assertThat(JpathStartRedirect.resolve(new JpathStartRedirect.StartState(true, true, "JLPT", true, true, null, 12L, "SUBMITTED")))
                .isEqualTo("/learning/jlpt/confirm?source=SMART_TEST&assessmentAttemptId=12");
        assertThat(JpathStartRedirect.resolve(base)).isEqualTo("/survey");
    }

    @Test void dayRewardIsPaidAsOneLumpPerDayKind() {
        assertThat(JpathRewardPolicy.dayTotal(JpathDayKind.STUDY)).isEqualTo(9);
        assertThat(JpathRewardPolicy.dayTotal(JpathDayKind.SKILL)).isEqualTo(6);
        assertThat(JpathRewardPolicy.dayTotal(JpathDayKind.REVIEW_ONLY)).isEqualTo(3);
        assertThat(JpathRewardPolicy.dayTotal(JpathDayKind.REST)).isZero();
        assertThat(JpathRewardPolicy.dayTotal(null)).isZero();
        var wednesday = LocalDate.of(2026, 12, 2);
        assertThat(JpathRewardPolicy.weekCheckRef(wednesday, JpathTab.KANJI))
                .isEqualTo(LocalDate.of(2026, 11, 30).toEpochDay() * 10 + 1);
    }

    @Test void modeRuleSuggestsSplitOnlyForAClearlyWeakSkill() {
        assertThat(JpathModeRule.suggest(60, 50, 50, null, false).reason()).isEqualTo("NO_SMART_TEST");
        assertThat(JpathModeRule.suggest(30, 90, 40, 80, true).reason()).isEqualTo("LOW_MINUTES");
        assertThat(JpathModeRule.suggest(60, 70, 60, 74, true).reason()).isEqualTo("EVEN_SKILLS");
        var split = JpathModeRule.suggest(60, 90, 40, 80, true);
        assertThat(split.mode()).isEqualTo(JpathStudyMode.SPLIT);
        assertThat(split.reasonVi()).contains("Kanji");
    }

    @Test void mockSectionsAreMappedFromPartCodesWithAdvice() {
        assertThat(JpathMockSections.of("moji_goi")).isEqualTo(JpathMockSection.VOCAB);
        assertThat(JpathMockSections.of("BUNPOU_DOKKAI")).isEqualTo(JpathMockSection.GRAMMAR_READING);
        assertThat(JpathMockSections.of("CHOUKAI")).isEqualTo(JpathMockSection.LISTENING);
        assertThat(JpathMockSections.of(" ")).isEqualTo(JpathMockSection.OTHER);
        assertThat(JpathMockSections.advice(JpathMockSection.LISTENING)).extracting(JpathMockSections.Hint::action)
                .containsExactly("SKILL_LISTENING");
        assertThat(JpathMockSections.advice(JpathMockSection.OTHER)).isEmpty();
    }

    @Test void checkSizingFormulas() {
        assertThat(JpathCheckSizing.vocabBoardPairs(9)).isEqualTo(5);
        assertThat(JpathCheckSizing.vocabQuizCount(0)).isZero();
        assertThat(JpathCheckSizing.vocabQuizCount(5)).isEqualTo(4);
        assertThat(JpathCheckSizing.vocabQuizCount(20)).isEqualTo(6);
        assertThat(JpathCheckSizing.vocabQuizCount(50)).isEqualTo(8);
        assertThat(JpathCheckSizing.kanjiQuizCount(6)).isEqualTo(5);
        assertThat(JpathCheckSizing.grammarQuestionCount(1)).isEqualTo(4);
        assertThat(JpathCheckSizing.grammarQuestionCount(7)).isEqualTo(10);
        assertThat(JpathCheckSizing.kanaBoardSizes(12)).containsExactly(4, 4, 4);
        assertThat(JpathCheckSizing.kanaBoardSizes(7)).containsExactly(4, 3);
        assertThat(JpathCheckSizing.kanaBoardSizes(0)).isEmpty();
        assertThat(JpathCheckSizing.grammarTimerSec("N5", 50)).isEqualTo(27);
        assertThat(JpathCheckSizing.grammarTimerSec("N2", 10)).isEqualTo(20);
    }

    @Test void daysParseFormatAndValidateSkillAndRestDays() {
        assertThat(JpathDays.parse("WED, SAT")).containsExactly(DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY);
        assertThat(JpathDays.parse(null)).isEmpty();
        assertThat(JpathDays.format(List.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.MONDAY))).isEqualTo("MON,SUN");
        assertThatThrownBy(() -> JpathDays.parseCodes(List.of("FUN"))).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.JPATH_SKILL_DAYS_INVALID));
        var skill = EnumSet.of(DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY);
        JpathDays.validate(skill, Set.of(DayOfWeek.SUNDAY));
        assertThatThrownBy(() -> JpathDays.validate(EnumSet.of(DayOfWeek.MONDAY), Set.of())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> JpathDays.validate(skill, EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.FRIDAY)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> JpathDays.validate(skill, Set.of(DayOfWeek.WEDNESDAY))).hasMessageContaining("trùng");
    }

    @Test void sliderBoundsDependOnLevelGroup() {
        assertThat(JpathSliderBounds.max("N5", JpathTab.KANJI)).isEqualTo(20);
        assertThat(JpathSliderBounds.max("N2", JpathTab.KANJI)).isEqualTo(15);
        assertThat(JpathSliderBounds.clamp("N3", JpathTab.GRAMMAR, 9)).isEqualTo(4);
        assertThat(JpathSliderBounds.clamp("N4", JpathTab.VOCAB, 1)).isEqualTo(5);
        assertThatThrownBy(() -> JpathSliderBounds.min("N6", JpathTab.VOCAB)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JpathSliderBounds.max("N5", JpathTab.KANA)).isInstanceOf(IllegalArgumentException.class);
        JpathSliderBounds.requireInRange("N5", new JpathSliderValues(20, 10, 3));
        assertThatThrownBy(() -> JpathSliderBounds.requireInRange("N1", new JpathSliderValues(20, 16, 3)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.JPATH_SLIDER_OUT_OF_RANGE));
    }
}
