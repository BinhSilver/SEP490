package com.jlas.assessment.service.impl;

import com.jlas.assessment.entity.AssessmentQuestion;
import com.jlas.dictionary.entity.Tag;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class SmartTestQuestionSelectorTest {
    private static AssessmentQuestion question(long id, String skill, String tag, String context) {
        return AssessmentQuestion.builder().id(id).skill(skill)
                .knowledgeTag(Tag.builder().code(tag).build()).contextJson(context).build();
    }

    @Test void prioritizesPrimaryAndAdditionalGoalTagsBeforeOtherQuestions() {
        var primary = question(1, "VOCABULARY", "JLPT", "{}");
        var additional = question(2, "VOCABULARY", "OTHER", "{\"additional_tags\":[\"JLPT\"]}");
        var other = question(3, "VOCABULARY", "OTHER", "{}");
        var selected = SmartTestQuestionSelector.select(List.of(other, primary, additional), List.of(), 2,
                List.of("JLPT"), new Random(1));
        assertThat(selected).containsExactlyInAnyOrder(primary, additional);
        assertThat(SmartTestQuestionSelector.matchesGoal(additional, List.of("JLPT"))).isTrue();
        assertThat(SmartTestQuestionSelector.matchesGoal(other, List.of("JLPT"))).isFalse();
    }

    @Test void excludesIssuedIdsAndDuplicateKanjiLexemes() {
        var issued = question(1, "KANJI", "JLPT", "{\"lexeme\":\"学校\"}");
        var sameWord = question(2, "KANJI", "JLPT", "{\"word\":\"学校\"}");
        var fresh = question(3, "KANJI", "JLPT", "{\"word\":\"先生\"}");
        assertThat(SmartTestQuestionSelector.select(List.of(issued, sameWord, fresh), List.of(issued), 5,
                List.of("JLPT"), new Random(1))).containsExactly(fresh);
        assertThat(SmartTestQuestionSelector.lexeme(sameWord)).isEqualTo("学校");
    }

    @Test void deduplicatesByExplanationWhenKanjiContextIsMissing() {
        var first = question(1, "KANJI", "JLPT", "invalid");
        first.setExplanation("学校（がっこう）");
        var second = question(2, "KANJI", "JLPT", null);
        second.setExplanation("学校（school）");
        assertThat(SmartTestQuestionSelector.select(List.of(first, second), List.of(), 5,
                List.of("JLPT"), new Random(1))).hasSize(1);
    }

    @Test void handlesZeroSizeAndMalformedAdditionalTags() {
        var malformed = question(1, "VOCABULARY", "OTHER", "not-json");
        assertThat(SmartTestQuestionSelector.select(List.of(malformed), List.of(), 0,
                List.of("JLPT"), new Random(1))).isEmpty();
        assertThat(SmartTestQuestionSelector.additionalTags(malformed)).isEmpty();
        assertThat(SmartTestQuestionSelector.matchesGoal(malformed, List.of())).isTrue();
    }
}
