package com.jlas.dictionary.handwriting;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DaKanjiRecognizerTest {
    private final DaKanjiRecognizer recognizer = new DaKanjiRecognizer();

    @Test
    void loadsLabelsAndRecognizesSimpleKanji() {
        try {
            assertEquals(6507, recognizer.labelCount());
            Map<String, List<List<double[]>>> drawings = Map.of(
                    "一", List.of(stroke(20, 55, 89, 55)),
                    "十", List.of(stroke(22, 40, 88, 40), stroke(55, 18, 55, 89)),
                    "口", List.of(stroke(28, 28, 28, 85),
                            stroke(29, 30, 80, 30, 80, 84), stroke(28, 84, 80, 84)),
                    "二", List.of(stroke(30, 35, 78, 35), stroke(20, 78, 88, 78)));
            for (var drawing : drawings.entrySet()) {
                String character = drawing.getKey();
                assertTrue(recognizer.recognize(drawing.getValue(), 5).stream()
                        .anyMatch(hit -> hit.character().equals(character)), character + " absent from top five");
            }
        } finally {
            recognizer.close();
        }
    }

    @Test
    void emptyDrawingReturnsNoCandidates() {
        assertTrue(recognizer.recognize(List.of(), 5).isEmpty());
    }

    @Test
    void singlePointIsRasterizedAsInk() {
        try {
            assertEquals(5, recognizer.recognize(List.of(List.of(new double[]{54.5, 54.5})), 5).size());
        } finally {
            recognizer.close();
        }
    }

    private static List<double[]> stroke(double... coordinates) {
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i < coordinates.length; i += 2) {
            points.add(new double[]{coordinates[i], coordinates[i + 1]});
        }
        return points;
    }
}
