package com.jlas.mission.util;

import com.jlas.mission.util.KanaPuzzle.Cell;
import com.jlas.mission.util.MultiWordPuzzleGenerator.Entry;
import com.jlas.mission.util.MultiWordPuzzleGenerator.Puzzle;
import com.jlas.mission.util.MultiWordPuzzleGenerator.Solution;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PuzzleSolverTest {
    private Puzzle board() {
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < 16; i++) cells.add(new Cell(i, i / 4, i % 4, i < 8 ? "あ" : "い"));
        var first = new Entry(1L, "first", "", "", "N5", List.of("あ", "あ", "あ", "あ", "あ", "あ", "あ", "あ"));
        var second = new Entry(2L, "second", "", "", "N5", List.of("い", "い", "い", "い", "い", "い", "い", "い"));
        return new Puzzle(2, 4, List.copyOf(cells), List.of(first, second),
                List.of(new Solution(1L, List.of(0,1,2,3,7,6,5,4)), new Solution(2L, List.of(8,9,10,11,15,14,13,12))), false);
    }

    @Test void verifiesFullCoverAndCountsBoundedSolutions() {
        var puzzle = board();
        assertThat(PuzzleSolver.verify(puzzle)).isTrue();
        assertThat(PuzzleSolver.countSolutions(puzzle, 1, 10000).solutions()).isEqualTo(1);
        assertThat(PuzzleSolver.countSolutions(puzzle, 0, 100).budgetExhausted()).isTrue();
    }

    @Test void rejectsMissingCoverageAndWrongPaths() {
        var puzzle = board();
        var missing = new Puzzle(2, 4, puzzle.cells(), puzzle.words(), puzzle.solutions().subList(0, 1), false);
        assertThat(PuzzleSolver.verify(missing)).isFalse();
        var overlap = new Puzzle(2, 4, puzzle.cells(), puzzle.words(),
                List.of(puzzle.solutions().get(0), new Solution(2L, List.of(0,9,10,11,15,14,13,12))), false);
        assertThat(PuzzleSolver.verify(overlap)).isFalse();
        var nonAdjacent = new Puzzle(2, 4, puzzle.cells(), puzzle.words(),
                List.of(new Solution(1L, List.of(0,2,1,3,7,6,5,4)), puzzle.solutions().get(1)), false);
        assertThat(PuzzleSolver.verify(nonAdjacent)).isFalse();
    }
}
