package com.jlas.mission.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MultiWordPuzzleGeneratorTest {
    private static final MultiWordPuzzleGenerator.Limits LIMITS =
            new MultiWordPuzzleGenerator.Limits(4, 2, 4, 0);
    private static final List<MultiWordPuzzleGenerator.Entry> WORDS = List.of(
            entry(1, "N5", "あ", "い", "う", "え"),
            entry(2, "N5", "か", "き", "く", "け"),
            entry(3, "N4", "さ", "し", "す", "せ"),
            entry(4, "N4", "た", "ち", "つ", "て"));

    private static MultiWordPuzzleGenerator.Entry entry(long id, String level, String... tokens) {
        return new MultiWordPuzzleGenerator.Entry(id, "word" + id, String.join("", tokens), "meaning", level,
                List.of(tokens));
    }

    @Test
    void fallbackUsesOnlySelectedWordTokensAndCoversBoard() {
        var puzzle = MultiWordPuzzleGenerator.generate(WORDS, LIMITS, 17L, true).orElseThrow();
        assertThat(puzzle.fallback()).isTrue();
        assertThat(puzzle.version()).isEqualTo(2);
        assertThat(puzzle.cells()).hasSize(16).allSatisfy(cell -> assertThat(cell.kana()).isNotNull());
        assertThat(puzzle.words()).hasSize(4).extracting(MultiWordPuzzleGenerator.Entry::level)
                .contains("N5", "N4");
        assertThat(puzzle.solutions()).hasSize(4);
        assertThat(puzzle.solutions().stream().flatMap(solution -> solution.path().stream()).distinct()).hasSize(16);
        assertThat(PuzzleSolver.verify(puzzle)).isTrue();
    }

    @Test
    void rejectsInsufficientCoverageAndInvalidLimits() {
        assertThat(MultiWordPuzzleGenerator.generate(WORDS.subList(0, 2), LIMITS, 1L, false)).isEmpty();
        assertThatThrownBy(() -> new MultiWordPuzzleGenerator.Limits(3, 2, 4, 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MultiWordPuzzleGenerator.Limits(4, 1, 4, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neighborsRespectEdgesWithoutWrappingRows() {
        assertThat(MultiWordPuzzleGenerator.neighbors(0, 4)).containsExactly(4, 1);
        assertThat(MultiWordPuzzleGenerator.neighbors(3, 4)).containsExactly(7, 2);
        assertThat(MultiWordPuzzleGenerator.neighbors(5, 4)).containsExactly(1, 9, 4, 6);
    }
}
