package com.jlas.jlptpath.util;

import com.jlas.jlptpath.enums.JpathCheckKind;
import com.jlas.jlptpath.enums.JpathDayKind;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathSessionMode;
import com.jlas.jlptpath.enums.JpathSessionTab;
import com.jlas.jlptpath.enums.JpathStepKind;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.util.JpathQueueInput.DueCard;
import com.jlas.jlptpath.util.JpathQueueInput.KanaRowPlan;
import com.jlas.jlptpath.util.JpathSkillPolicy.Floor;
import com.jlas.jlptpath.util.JpathSkillRotation.SetInfo;
import com.jlas.jlptpath.util.JpathSkillRotation.TypeStat;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** JpathQueueBuilder and JpathSkillRotation. */
class JpathQueueAndRotationTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private static JpathQueueInput input(JpathSessionTab tab, JpathSessionMode mode, JpathDayKind day,
            Map<JpathTab, List<DueCard>> due, Map<JpathTab, Integer> room, Map<JpathTab, List<String>> news) {
        return new JpathQueueInput(tab, mode, day, false, due, room, List.of(), news, Set.of(), List.of(), false);
    }

    private static DueCard due(String code, boolean notebook, boolean hard, LocalDateTime at) {
        return new DueCard(JpathItemType.VOCAB, code, notebook, hard, false, at);
    }

    @Test void todayQueueTakesReviewsWithinRoomThenNewCardsWithGroupExercisesAndCheck() {
        var news = IntStream.rangeClosed(1, 11).mapToObj(i -> "V" + i).toList();
        var q = JpathQueueBuilder.build(input(JpathSessionTab.VOCAB, JpathSessionMode.TODAY, JpathDayKind.STUDY,
                Map.of(JpathTab.VOCAB, List.of(due("R2", false, false, LocalDateTime.of(2026, 12, 2, 0, 0)),
                        due("R1", true, false, LocalDateTime.of(2026, 12, 3, 0, 0)),
                        due("R3", false, true, null),
                        due("R4", false, false, LocalDateTime.of(2026, 12, 1, 0, 0)))),
                Map.of(JpathTab.VOCAB, 2), Map.of(JpathTab.VOCAB, news)));
        // notebook cards first, then by due date; hard cards ignore the daily room
        assertThat(q.subList(0, 3)).extracting(JpathQueueStep::itemCode).containsExactly("R1", "R4", "R3");
        assertThat(q).extracting(JpathQueueStep::kind).filteredOn(k -> k == JpathStepKind.GROUP_EXERCISE).hasSize(1);
        assertThat(q.getLast().checkKind()).isEqualTo(JpathCheckKind.MICRO_CHECK);
        assertThat(q).extracting(JpathQueueStep::step).containsExactlyElementsOf(IntStream.range(0, q.size()).boxed().toList());
    }

    @Test void skillDayQueuesOnlyReviewsAndTheSkillQuiz() {
        var in = new JpathQueueInput(JpathSessionTab.COMBINED, JpathSessionMode.TODAY, JpathDayKind.SKILL, false,
                Map.of(), Map.of(), List.of(), Map.of(JpathTab.VOCAB, List.of("V1")), Set.of(), List.of(), true);
        var q = JpathQueueBuilder.build(in);
        assertThat(q).singleElement().satisfies(s -> {
            assertThat(s.tab()).isEqualTo(JpathTab.SKILL);
            assertThat(s.checkKind()).isEqualTo(JpathCheckKind.FREE_QUIZ);
        });
    }

    @Test void kanaPhaseQueuesRowsWithRowChecksBeforeVocabulary() {
        var in = new JpathQueueInput(JpathSessionTab.COMBINED, JpathSessionMode.EXTRA, JpathDayKind.STUDY, true,
                Map.of(), Map.of(), List.of(), Map.of(JpathTab.VOCAB, List.of("V1")), Set.of(),
                List.of(new KanaRowPlan("ROW_A", List.of("あ", "い"))), false);
        var q = JpathQueueBuilder.build(in);
        assertThat(q).extracting(JpathQueueStep::itemCode).containsExactly("あ", "い", "ROW_A", "V1", null);
        assertThat(q.get(2).checkKind()).isEqualTo(JpathCheckKind.KANA_ROW);
    }

    @Test void notebookModeTakesOnlyNotebookCardsUpToFifty() {
        var cards = IntStream.range(0, 60).mapToObj(i -> due("N" + i, i % 2 == 0, false, null)).toList();
        var q = JpathQueueBuilder.build(input(JpathSessionTab.VOCAB, JpathSessionMode.NOTEBOOK, JpathDayKind.STUDY,
                Map.of(JpathTab.VOCAB, cards), Map.of(), Map.of()));
        assertThat(q).hasSize(30).allMatch(s -> s.kind() == JpathStepKind.REVIEW);
    }

    @Test void queueEditingHelpersRenumberAndCapRepeats() {
        var q = JpathQueueBuilder.build(input(JpathSessionTab.KANJI, JpathSessionMode.EXTRA, JpathDayKind.STUDY,
                Map.of(), Map.of(), Map.of(JpathTab.KANJI, List.of("K1", "K2"))));
        var card = q.get(0);
        var once = JpathQueueBuilder.insertRepeatBeforeCheck(q, 0, card, 1);
        assertThat(once).extracting(JpathQueueStep::itemCode).containsExactly("K1", "K2", "K1", null);
        assertThat(once.get(2).repeat()).isTrue();
        assertThat(JpathQueueBuilder.insertRepeatBeforeCheck(once, 0, card, 1)).hasSize(4);
        assertThat(JpathQueueBuilder.appendRepeat(q, card, 1)).hasSize(4);
        assertThat(JpathQueueBuilder.moveToPosition(q, "K2", 0)).extracting(JpathQueueStep::itemCode).startsWith("K2", "K1");
        assertThat(JpathQueueBuilder.insertAfter(q, -1, List.of(card))).first().extracting(JpathQueueStep::step).isEqualTo(0);
    }

    @Test void nextTypePrefersUnstartedThenLowestScoreThenOldest() {
        var stats = List.of(
                new TypeStat("B", 2, 0, null, null, true),
                new TypeStat("A", 1, 3, new BigDecimal("40"), TODAY.minusDays(1), true),
                new TypeStat("C", 0, 0, null, null, false));
        assertThat(JpathSkillRotation.nextType(stats)).contains("B");
        var done = List.of(
                new TypeStat("A", 1, 3, new BigDecimal("70"), TODAY.minusDays(1), true),
                new TypeStat("B", 2, 2, new BigDecimal("50"), TODAY.minusDays(3), true),
                new TypeStat("D", 3, 2, new BigDecimal("50"), TODAY.minusDays(9), true));
        assertThat(JpathSkillRotation.nextType(done)).contains("D");
        assertThat(JpathSkillRotation.nextType(null)).isEmpty();
    }

    @Test void pickSetsFillsTheFloorPreferringUnusedAndOldSetsThenAddsWithinBudget() {
        var sets = List.of(
                new SetInfo("recent", 0, 3, 300, 0, TODAY.minusDays(3)),
                new SetInfo("old", 1, 3, 300, 0, TODAY.minusDays(100)),
                new SetInfo("new", 2, 3, 300, 0, null),
                new SetInfo("extra", 3, 3, 300, 0, null));
        var pick = JpathSkillRotation.pickSets(sets, new Floor(2, 6, false, 0), 30, TODAY);
        assertThat(pick.codes()).startsWith("new", "extra");
        assertThat(pick.floorMet()).isTrue();
        assertThat(pick.codes()).hasSize(4);
        assertThat(pick.reused()).isTrue();

        var tight = JpathSkillRotation.pickSets(sets, new Floor(2, 6, false, 0), 0, TODAY);
        assertThat(tight.codes()).containsExactly("new", "extra");
        assertThat(tight.reused()).isFalse();
        var missingLong = JpathSkillRotation.pickSets(sets, new Floor(1, 3, true, 0), 30, TODAY);
        assertThat(missingLong.floorMet()).isFalse();
    }

    @Test void sectionPicksFirstCandidateOfEachType() {
        Map<String, List<SetInfo>> byType = new LinkedHashMap<>();
        byType.put("T1", List.of(new SetInfo("s1", 0, 2, 0, 0, TODAY.minusDays(1))));
        byType.put("T2", List.of());
        var pick = JpathSkillRotation.pickSection(byType, TODAY);
        assertThat(pick.codes()).containsExactly("s1");
        assertThat(pick.reused()).isTrue();
        assertThat(pick.floorMet()).isFalse();
    }
}
