package com.jlas.dictionary.handwriting;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class StrokeMatcherTest {
    private static List<double[]> line(double x1, double y1, double x2, double y2) {
        return List.of(new double[] {x1, y1}, new double[] {(x1 + x2) / 2, (y1 + y2) / 2}, new double[] {x2, y2});
    }

    private static final List<double[]> HORIZONTAL = line(15, 55, 95, 55);
    private static final List<double[]> VERTICAL = line(55, 15, 55, 95);
    private static final List<StrokeMatcher.Ref> INDEX = List.of(
            StrokeMatcher.Ref.of("一", List.of(HORIZONTAL)),
            StrokeMatcher.Ref.of("丨", List.of(VERTICAL)),
            StrokeMatcher.Ref.of("十", List.of(HORIZONTAL, VERTICAL)),
            StrokeMatcher.Ref.of("二", List.of(line(25, 35, 85, 35), line(15, 80, 95, 80))));

    @Test void resampleGivesSixteenEvenlySpacedPoints() {
        double[] points = StrokeMatcher.resample(List.of(new double[] {0, 0}, new double[] {150, 0}));
        assertThat(points).hasSize(32);
        assertThat(points[2]).isCloseTo(10, within(1e-9));
        assertThat(points[30]).isCloseTo(150, within(1e-9));
        double[] dot = StrokeMatcher.resample(List.<double[]>of(new double[] {5, 6}));
        assertThat(dot[30]).isEqualTo(5);
        assertThat(dot[31]).isEqualTo(6);
    }

    @Test void singleStrokesAreRecognisedByShape() {
        assertThat(StrokeMatcher.rank(INDEX, List.of(line(18, 57, 92, 54)), 1)).containsExactly("一");
        assertThat(StrokeMatcher.rank(INDEX, List.of(line(56, 18, 54, 92)), 1)).containsExactly("丨");
    }

    @Test void strokeOrderAndDirectionDoNotMatter() {
        assertThat(StrokeMatcher.rank(INDEX, List.of(HORIZONTAL, VERTICAL), 1)).containsExactly("十");
        assertThat(StrokeMatcher.rank(INDEX, List.of(line(55, 95, 55, 15), line(95, 55, 15, 55)), 1)).containsExactly("十");
    }

    @Test void twoParallelLinesMatchNi() {
        assertThat(StrokeMatcher.rank(INDEX, List.of(line(25, 34, 85, 36), line(15, 81, 95, 79)), 1)).containsExactly("二");
    }

    @Test void emptyInputOrLimitGivesNoCandidates() {
        assertThat(StrokeMatcher.rank(INDEX, List.of(), 5)).isEmpty();
        assertThat(StrokeMatcher.rank(INDEX, List.of(HORIZONTAL), 0)).isEmpty();
        assertThat(StrokeMatcher.rank(INDEX, List.of(HORIZONTAL), 5)).doesNotHaveDuplicates().hasSizeLessThanOrEqualTo(4);
    }
}
