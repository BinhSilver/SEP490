package com.jlas.learning.service.impl.grammar;

import com.jlas.learning.service.impl.grammar.GrammarTextAnalyzer.Role;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrammarTextAnalyzerTest {
    @Test void patternWordsAreTaggedAsSlotParticleOrAuxiliary() {
        assertThat(GrammarTextAnalyzer.classifyPattern("N1 は N2 です")).extracting(GrammarTextAnalyzer.Token::role)
                .containsExactly(Role.SLOT, Role.PARTICLE, Role.SLOT, Role.AUXILIARY);
        assertThat(GrammarTextAnalyzer.classify("がくせいじゃありません。")).isEqualTo(Role.AUXILIARY);
        assertThat(GrammarTextAnalyzer.classify("、")).isEqualTo(Role.OTHER);
        assertThat(GrammarTextAnalyzer.splitWords("  a   b ")).containsExactly("a", "b");
        assertThat(GrammarTextAnalyzer.splitWords(null)).isEmpty();
    }

    @Test void blankPrefersFirstMarkerAfterTheTopic() {
        assertThat(GrammarTextAnalyzer.chooseBlankIndex(List.of("わたし", "は", "がくせい", "です"))).isEqualTo(1);
        assertThat(GrammarTextAnalyzer.chooseBlankIndex(List.of("です", "犬"))).isZero();
        assertThat(GrammarTextAnalyzer.chooseBlankIndex(List.of("犬", "猫"))).isEqualTo(1);
        assertThat(GrammarTextAnalyzer.chooseBlankIndex(List.of())).isEqualTo(-1);
    }

    @Test void shuffledOrderIsStableAndNeverTheIdentity() {
        var order = GrammarTextAnalyzer.shuffledOrder(42, 4);
        assertThat(order).containsExactlyInAnyOrder(0, 1, 2, 3).isNotEqualTo(List.of(0, 1, 2, 3))
                .isEqualTo(GrammarTextAnalyzer.shuffledOrder(42, 4));
        for (long seed = 0; seed < 30; seed++) assertThat(GrammarTextAnalyzer.shuffledOrder(seed, 2)).containsExactly(1, 0);
        assertThat(GrammarTextAnalyzer.shuffledOrder(1, 1)).containsExactly(0);
    }

    @Test void answersAreComparedIgnoringSpacingTrailingPunctuationAndCase() {
        assertThat(GrammarTextAnalyzer.normalizeAnswer("  です  ね。！ ")).isEqualTo("です ね");
        assertThat(GrammarTextAnalyzer.normalizeAnswer("ABC")).isEqualTo("abc");
        assertThat(GrammarTextAnalyzer.normalizeAnswer(null)).isEmpty();
    }
}
