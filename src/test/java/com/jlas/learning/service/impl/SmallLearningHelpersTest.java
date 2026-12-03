package com.jlas.learning.service.impl;

import com.jlas.dictionary.entity.ContentVocabulary;
import com.jlas.dictionary.entity.ContentVocabulary.ContentVocabularyId;
import com.jlas.dictionary.repository.ContentVocabularyRepository;
import com.jlas.learning.dto.InteractiveContentSnapshot;
import com.jlas.learning.dto.VocabularyLessonContext;
import com.jlas.learning.entity.LearningPathPackage;
import com.jlas.learning.entity.UserLearningPath;
import com.jlas.learning.entity.UserLearningPathItem;
import com.jlas.learning.enums.LearningActivityType;
import com.jlas.learning.repository.UserLearningPathItemRepository;
import com.jlas.learning.service.GoalPathPolicy;
import com.jlas.learning.service.impl.grammar.GrammarExampleHold;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmallLearningHelpersTest {
    private static InteractiveContentSnapshot snapshot(List<Long> words, Map<Long, VocabularyLessonContext> contexts,
            List<Long> kanji) {
        return new InteractiveContentSnapshot(null, "r1", words, kanji, List.of(), List.of(), List.of(), contexts,
                List.of(), List.of());
    }

    @Test void canonicalFirstOccurrenceKeepsOnlyNewWordMeaningsAndKanji() {
        var first = new CanonicalFirstOccurrence();
        var ctx = Map.of(1L, new VocabularyLessonContext("ngày", null, null), 2L, new VocabularyLessonContext("tháng", null, null),
                3L, new VocabularyLessonContext("năm", null, null));
        var lesson1 = first.keepFirst(snapshot(List.of(1L, 2L), ctx, List.of(10L, 11L)));
        assertThat(lesson1.vocabularyIds()).containsExactly(1L, 2L);

        // word 1 again with a different meaning counts as new; word 2 with the same meaning does not
        var ctx2 = Map.of(1L, new VocabularyLessonContext("  Mặt Trời ", null, null), 2L, new VocabularyLessonContext("THÁNG", null, null),
                3L, new VocabularyLessonContext("năm", null, null));
        var lesson2 = first.keepFirst(snapshot(List.of(1L, 2L, 3L), ctx2, List.of(10L, 12L, 13L)));
        assertThat(lesson2.vocabularyIds()).containsExactly(1L, 3L);
        assertThat(lesson2.kanjiIds()).containsExactly(12L, 13L);
    }

    @Test void singleNewItemIsToppedUpWithOneLearntItemForChoiceQuestions() {
        var first = new CanonicalFirstOccurrence();
        var ctx = Map.of(1L, new VocabularyLessonContext("a", null, null), 2L, new VocabularyLessonContext("b", null, null));
        first.keepFirst(snapshot(List.of(1L), ctx, List.of(10L)));
        var next = first.keepFirst(snapshot(List.of(1L, 2L), ctx, List.of(10L, 11L)));
        assertThat(next.vocabularyIds()).containsExactly(1L, 2L);
        assertThat(next.kanjiIds()).containsExactly(10L, 11L);
    }

    @Test void compiledTiersReturnExtendedWordsOfTheLesson() {
        var links = mock(ContentVocabularyRepository.class);
        var tiers = new CompiledVocabularyTiers(links, Set.of(500L));
        when(links.findLearningContextsByLessonId(3L)).thenReturn(List.of(
                ContentVocabulary.builder().id(new ContentVocabularyId(500L, 1L)).build(),
                ContentVocabulary.builder().id(new ContentVocabularyId(501L, 2L)).build()));
        assertThat(tiers.extendedVocabularyIds(3L)).containsExactly(1L);
        assertThat(tiers.extendedVocabularyIds(null)).isEmpty();
        var empty = new CompiledVocabularyTiers(links, Set.of());
        assertThat(empty.extendedVocabularyIds(4L)).isEmpty();
        verify(links, never()).findLearningContextsByLessonId(4L);
        assertThat(new CompiledVocabularyTiers(links).extendedVocabularyIds(null)).isEmpty();
    }

    @Test void kanjiMeaningCatalogReadsBundledMeanings() {
        var catalog = new KanjiMeaningCatalog();
        assertThat(catalog.meaningVi("人")).isEqualTo("người");
        assertThat(catalog.meaningVi(null)).isNull();
        assertThat(catalog.meaningVi("x")).isNull();
        assertThat(catalog.attribution()).contains("VNJPClub");
    }

    @Test void learningClockFollowsInjectedClock() {
        var clock = new LearningClock();
        clock.setClock(Clock.fixed(Instant.parse("2026-12-02T18:30:00Z"), LearningClock.VN_ZONE));
        assertThat(clock.today()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(clock.now().getHour()).isEqualTo(1);
    }

    @Test void activityPartsCountSameSkillPartsInPackage() {
        var items = mock(UserLearningPathItemRepository.class);
        var pkg = LearningPathPackage.builder().id(9L).build();
        var part = UserLearningPathItem.builder().learningPackage(pkg).activityType(LearningActivityType.VOCABULARY)
                .orderIndex(5).build();
        when(items.countByLearningPackageIdAndActivityTypeAndOrderIndexLessThan(9L, LearningActivityType.VOCABULARY, 5))
                .thenReturn(1L);
        when(items.countByLearningPackageIdAndActivityType(9L, LearningActivityType.VOCABULARY)).thenReturn(3L);
        assertThat(LearningActivityParts.index(part, items)).isEqualTo(2);
        assertThat(LearningActivityParts.count(part, items)).isEqualTo(3);
        var loose = UserLearningPathItem.builder().activityType(LearningActivityType.VOCABULARY).build();
        assertThat(LearningActivityParts.index(loose, items)).isEqualTo(1);
        assertThat(LearningActivityParts.count(loose, items)).isEqualTo(1);
    }

    @Test void grammarExampleHoldMatchesIgnoringSpaces() {
        assertThat(GrammarExampleHold.held("N1 の N2", "おなまえは。")).isTrue();
        assertThat(GrammarExampleHold.held("N1の N2", "お なまえは。")).isTrue();
        assertThat(GrammarExampleHold.held("N1 の N2", "わたしの ほん")).isFalse();
        assertThat(GrammarExampleHold.held(null, "x")).isFalse();
    }

    @Test void communicationGoalsAreBaTravelAndDailyLife() {
        assertThat(GoalPathPolicy.isCommunicationGoal(UserLearningPath.builder().goal("TRAVEL").build())).isTrue();
        assertThat(GoalPathPolicy.isCommunicationGoal(UserLearningPath.builder().goal("JLPT").build())).isFalse();
        assertThat(GoalPathPolicy.isCommunicationGoal(UserLearningPath.builder().build())).isFalse();
        assertThat(GoalPathPolicy.isCommunicationGoal(null)).isFalse();
    }
}
