package com.jlas.dictionary.handwriting;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class KanjiVgPathTest {
    @Test void absoluteAndRelativeLinesWithImplicitLineto() {
        var points = KanjiVgPath.flatten("M10,20 30,40 l5-5");
        assertThat(points).hasSize(3);
        assertThat(points.get(1)).containsExactly(30, 40);
        assertThat(points.get(2)).containsExactly(35, 35);
    }

    @Test void cubicCurveIsSampledInEightStepsEndingAtTarget() {
        var points = KanjiVgPath.flatten("M0,0 C0,10 10,10 10,0");
        assertThat(points).hasSize(1 + 8);
        assertThat(points.get(8)[0]).isCloseTo(10, within(1e-9));
        assertThat(points.get(8)[1]).isCloseTo(0, within(1e-9));
        assertThat(points.get(4)[1]).isCloseTo(7.5, within(1e-9));
    }

    @Test void smoothCurveReflectsPreviousControlPoint() {
        var points = KanjiVgPath.flatten("M0,0 c0,10 10,10 10,0 s10,-10 10,0");
        assertThat(points).hasSize(1 + 8 + 8);
        assertThat(points.get(16)).containsExactly(20, 0);
        // reflected control point (10,-10) pulls the second arc below the axis
        assertThat(points.get(12)[1]).isLessThan(0);
    }

    @Test void rejectsUnsupportedCommandsAndTruncatedData() {
        assertThatThrownBy(() -> KanjiVgPath.flatten("M0,0 Q1,1 2,2")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KanjiVgPath.flatten("M0,0 L5")).hasMessageContaining("Truncated");
    }

    @Test void strokesAreReadInDocumentOrderFromKanjiVgPaths() {
        String svg = "<svg><g><path id=\"kvg:04e00-s1\" kvg:type=\"㇐\" d=\"M10,50 L90,50\"/>"
                + "<path id=\"kvg:04e00-s2\" d=\"M50,10 L50,90\"/><path id=\"other\" d=\"M0,0 L1,1\"/></g></svg>";
        var strokes = KanjiVgPath.strokesOf(svg);
        assertThat(strokes).hasSize(2);
        assertThat(strokes.get(1).get(0)).containsExactly(50, 10);
        assertThat(KanjiVgPath.strokesOf("<svg/>")).isEmpty();
    }
}
