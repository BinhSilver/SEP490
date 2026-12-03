package com.jlas.jlptpath.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathSliderBoundView;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.dto.JpathSmartTestSnapshot;
import com.jlas.jlptpath.entity.JpathEntryPreference;
import com.jlas.jlptpath.enums.JpathEntrySource;
import com.jlas.jlptpath.enums.JpathItemState;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathKanaChoice;
import com.jlas.jlptpath.enums.JpathSliderKind;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathKanaRowRepository;
import com.jlas.jlptpath.repository.JpathUserItemRepository;
import com.jlas.jlptpath.service.JpathCatalogService;
import com.jlas.jlptpath.service.JpathLevelInfo;
import com.jlas.jlptpath.service.JpathTodayTargetsPort;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JpathPathRulesTest {
    private static JpathSmartTestSnapshot snap(String status, String band, String level, boolean complete) {
        return new JpathSmartTestSnapshot(1L, status, "JLPT", band, level, 50, 50, 50, false, 50, 50, 50, 60, 60,
                List.of(), complete);
    }

    private static JpathCatalogService catalog(String... released) {
        JpathCatalogService c = mock(JpathCatalogService.class);
        List<String> rel = List.of(released);
        when(c.levels()).thenReturn(JpathPathRules.LEVELS.stream()
                .map(l -> new JpathLevelInfo(l, 0, rel.contains(l), false, 0, 0, 0)).toList());
        when(c.isReleased(anyString())).thenAnswer(i -> rel.contains(i.<String>getArgument(0)));
        return c;
    }


    @Test void kanaTabFollowsTheEntryAnswerOrTheSource() {
        assertThat(JpathPathRules.kanaTab(Optional.empty(), JpathEntrySource.FROM_ZERO)).isTrue();
        assertThat(JpathPathRules.kanaTab(Optional.empty(), JpathEntrySource.SMART_TEST)).isFalse();
        JpathEntryPreference p = new JpathEntryPreference();
        p.setKanaChoice(JpathKanaChoice.REMEMBER);
        assertThat(JpathPathRules.kanaTab(Optional.of(p), JpathEntrySource.FROM_ZERO)).isFalse();
        p.setKanaChoice(JpathKanaChoice.NONE);
        assertThat(JpathPathRules.kanaTab(Optional.of(p), JpathEntrySource.SMART_TEST)).isTrue();
    }

    @Test void smartTestResultMustBeSubmittedCompleteAndBanded() {
        var ok = snap("SUBMITTED", "N4 Căn bản", "N4", true);
        assertThat(JpathPathRules.usableResult(JpathEntrySource.SMART_TEST, ok)).isTrue();
        assertThat(JpathPathRules.usableResult(JpathEntrySource.FROM_ZERO, ok)).isFalse();
        assertThat(JpathPathRules.usableResult(JpathEntrySource.SMART_TEST, snap("IN_PROGRESS", "N4 Căn bản", "N4", true))).isFalse();
        assertThat(JpathPathRules.usableResult(JpathEntrySource.SMART_TEST, snap("SUBMITTED", "N4 Căn bản", "N4", false))).isFalse();
        assertThat(JpathPathRules.usableResult(JpathEntrySource.SMART_TEST, snap("SUBMITTED", "?", "N4", true))).isFalse();
        assertThat(JpathPathRules.hasResult(new JpathSmartTestSnapshot(1L, "SUBMITTED", null, null, null, null, null, null,
                false, null, null, null))).isFalse();
        assertThat(JpathPathRules.hasResult(ok)).isTrue();
        assertThat(JpathPathRules.openLevelFor(null)).isEqualTo("N5");
        assertThat(JpathPathRules.openLevelFor(ok)).isEqualTo("N4");
        assertThat(JpathPathRules.decision(null, "N5")).isNotNull();
    }

    @Test void attemptGoalMustBeJlpt() {
        JpathPathRules.requireJlptAttempt(null);
        JpathPathRules.requireJlptAttempt(snap("SUBMITTED", null, null, false));
        var travel = new JpathSmartTestSnapshot(1L, "SUBMITTED", "travel", null, null, null, null, null, false, null, null, null);
        assertThatThrownBy(() -> JpathPathRules.requireJlptAttempt(travel)).hasMessageContaining("JLPT");
    }

    @Test void releasedLevelAndTargetOptionsFollowCatalogAndSurveyRule() {
        var catalog = catalog("N5", "N4", "N3");
        assertThat(JpathPathRules.releasedLevel(catalog, " n4 ")).isEqualTo("N4");
        assertThatThrownBy(() -> JpathPathRules.releasedLevel(catalog, "N6")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> JpathPathRules.releasedLevel(catalog, "N2")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.JPATH_LEVEL_NOT_RELEASED));

        assertThat(JpathPathRules.targetOptions(catalog, "N5", null)).containsExactly("N5", "N4");
        assertThat(JpathPathRules.targetOptions(catalog, "N5", " n3")).containsExactly("N5", "N4", "N3");
        assertThat(JpathPathRules.targetOptions(catalog, "N4", null)).containsExactly("N4", "N3");
        assertThat(JpathPathRules.requireTargetOption(catalog, "N5", null, "N4")).isEqualTo("N4");
        assertThatThrownBy(() -> JpathPathRules.requireTargetOption(catalog, "N5", null, "N3"))
                .hasMessageContaining("N5 hoặc cấp ngay trên");
        assertThat(JpathPathRules.lowerLevels(catalog, "N3")).containsExactly("N5", "N4");
    }

    @Test void boundsAndSliderAdjustmentRow() {
        assertThat(JpathPathRules.bounds("N5")).containsOnlyKeys(JpathTab.VOCAB, JpathTab.KANJI, JpathTab.GRAMMAR)
                .containsEntry(JpathTab.KANJI, new JpathSliderBoundView(
                        com.jlas.jlptpath.util.JpathSliderBounds.min("N5", JpathTab.KANJI), 20));
        var initial = JpathPathRules.adjustment(1L, "N5", JpathSliderKind.values()[0], false, null,
                new JpathSliderValues(10, 5, 2), 30);
        assertThat(initial.getVocabBefore()).isNull();
        assertThat(initial.getVocabAfter()).isEqualTo(10);
        assertThat(initial.getDailyMinutes()).isEqualTo(30);
        var change = JpathPathRules.adjustment(1L, "N5", JpathSliderKind.values()[0], true,
                new JpathSliderValues(8, 4, 1), new JpathSliderValues(10, 5, 2), 30);
        assertThat(change.getGrammarBefore()).isEqualTo(1);
        assertThat(change.isCounted()).isTrue();
    }

    @SuppressWarnings("unchecked")
    @Test void refreshTodayUsesThePortWhenPresent() {
        ObjectProvider<JpathTodayTargetsPort> none = mock(ObjectProvider.class);
        assertThat(JpathPathRules.refreshToday(none, 1L)).isEmpty();
        ObjectProvider<JpathTodayTargetsPort> some = mock(ObjectProvider.class);
        JpathTodayTargetsPort port = mock(JpathTodayTargetsPort.class);
        when(some.getIfAvailable()).thenReturn(port);
        assertThat(JpathPathRules.refreshToday(some, 1L)).isEmpty();
        when(port.refreshTodayTargets(1L)).thenReturn(EnumSet.of(JpathTab.VOCAB));
        assertThat(JpathPathRules.refreshToday(some, 1L)).containsExactly(JpathTab.VOCAB);
    }

    @Test void noNewItemsLeftChecksEverySliderTab() {
        JpathContentReader content = mock(JpathContentReader.class);
        when(content.nextNewCodes(anyLong(), anyString(), any(), anyInt(), anyBoolean(), any())).thenReturn(List.of());
        assertThat(JpathPathRules.noNewItemsLeft(content, 1L, "N5", false)).isTrue();
        when(content.nextNewCodes(anyLong(), anyString(), eq(JpathItemType.GRAMMAR), anyInt(), anyBoolean(), any()))
                .thenReturn(List.of("g1"));
        assertThat(JpathPathRules.noNewItemsLeft(content, 1L, "N5", false)).isFalse();
    }

    @Test void skillQuizSourcePicksTheTabWithMostLearnedRowsOrKanaRows() {
        assertThat(JpathPathRules.skillQuizSource(10, 10, 10, false, 0)).contains(JpathPathRules.SkillQuizSource.VOCAB);
        assertThat(JpathPathRules.skillQuizSource(3, 12, 12, false, 0)).contains(JpathPathRules.SkillQuizSource.KANJI);
        assertThat(JpathPathRules.skillQuizSource(3, 2, 11, false, 0)).contains(JpathPathRules.SkillQuizSource.GRAMMAR);
        assertThat(JpathPathRules.skillQuizSource(9, 0, 0, true, 2)).contains(JpathPathRules.SkillQuizSource.KANA_ROW);
        assertThat(JpathPathRules.skillQuizSource(9, 0, 0, true, 1)).isEmpty();
        assertThat(JpathPathRules.skillQuizSource(9, 0, 0, false, 5)).isEmpty();

        JpathUserItemRepository items = mock(JpathUserItemRepository.class);
        JpathKanaRowRepository rows = mock(JpathKanaRowRepository.class);
        when(items.countByUserIdAndLevelAndItemTypeAndState(1L, "N5", JpathItemType.KANJI, JpathItemState.LEARNING)).thenReturn(6L);
        when(items.countByUserIdAndLevelAndItemTypeAndState(1L, "N5", JpathItemType.KANJI, JpathItemState.NOTEBOOK)).thenReturn(4L);
        assertThat(JpathPathRules.skillQuizSource(items, rows, 1L, "N5", false)).contains(JpathPathRules.SkillQuizSource.KANJI);
    }
}
