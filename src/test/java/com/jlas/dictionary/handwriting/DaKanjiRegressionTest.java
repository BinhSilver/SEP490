package com.jlas.dictionary.handwriting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Empirical comparison on the same N5-N3 targets and canvas distortions as HandwritingRegressionTest. */
@Tag("slow")
class DaKanjiRegressionTest {
    private static final Path SVG_DIR = Path.of("src/main/resources/static/assets/kanjivg/kanji");
    private static final Path SEED = Path.of("data/seed_jlas/kanji_data.json");
    private static final String[] VARIANTS = {"original", "tall", "wide", "merged", "split", "jitter", "sparse"};

    @Test
    void compareRasterSettingsAndStrokeMatcher() throws Exception {
        Assumptions.assumeTrue(Files.isDirectory(SVG_DIR) && Files.isRegularFile(SEED));
        JsonNode seed = new ObjectMapper().readTree(SEED.toFile()).path("kanji");
        Map<String, String> levels = new HashMap<>();
        for (JsonNode row : seed) levels.put(row.path("character").asText(), row.path("jlpt_level").asText());
        List<StrokeMatcher.Ref> refs = new ArrayList<>();
        Map<String, List<List<double[]>>> paths = new HashMap<>();
        try (var files = Files.list(SVG_DIR)) {
            for (Path file : files.filter(p -> p.getFileName().toString().matches("[0-9a-f]{5}\\.svg")).toList()) {
                int cp = Integer.parseInt(file.getFileName().toString().substring(0, 5), 16);
                if (cp < 0x4e00 || cp > 0x9fff) continue;
                String ch = new String(Character.toChars(cp));
                if (!levels.containsKey(ch)) continue;
                List<List<double[]>> strokes = KanjiVgPath.strokesOf(Files.readString(file));
                if (strokes.isEmpty()) continue;
                String jlpt = levels.get(ch);
                int priority = jlpt.matches("N[1-5]") ? jlpt.charAt(1) - '0' : 0;
                refs.add(StrokeMatcher.Ref.of(ch, strokes, priority));
                paths.put(ch, strokes);
            }
        }
        List<String> targets = paths.keySet().stream().filter(ch -> levels.get(ch).matches("N[345]"))
                .sorted().limit(Integer.getInteger("handwriting.maxTargets", Integer.MAX_VALUE)).toList();
        assertFalse(targets.isEmpty());
        Set<String> available = new HashSet<>(paths.keySet());
        Map<String, DaKanjiRecognizer.RasterSettings> settings = new LinkedHashMap<>();
        for (double line : new double[]{0.03, 0.05, 0.07}) {
            for (boolean square : new boolean[]{false, true}) {
                settings.put("%.0f%%-%s".formatted(line * 100, square ? "square" : "border"),
                        new DaKanjiRecognizer.RasterSettings(320, line, square));
            }
        }
        String only = System.getProperty("handwriting.raster", "");
        if (!only.isEmpty()) settings.keySet().removeIf(key -> !key.equals(only));
        Map<String, int[][]> scores = new LinkedHashMap<>();
        scores.put("stroke", new int[VARIANTS.length][2]);
        for (String name : settings.keySet()) {
            scores.put(name, new int[VARIANTS.length][2]);
            scores.put(name + "+fill", new int[VARIANTS.length][2]);
        }
        DaKanjiRecognizer recognizer = new DaKanjiRecognizer();
        try {
            assertEquals(6507, recognizer.labelCount(), "DaKanji must load for this evaluation");
            for (String ch : targets) {
                for (int v = 0; v < VARIANTS.length; v++) {
                    List<List<double[]>> input = HandwritingRegressionTest.variant(paths.get(ch), v, ch.codePointAt(0));
                    List<String> stroke = StrokeMatcher.rank(refs, input, 8);
                    count(scores.get("stroke")[v], stroke, ch);
                    for (var setting : settings.entrySet()) {
                        List<String> cnn = recognizer.recognize(input, 30, setting.getValue()).stream()
                                .map(DaKanjiRecognizer.Prediction::character).toList();
                        count(scores.get(setting.getKey())[v], cnn, ch);
                        List<String> merged = new ArrayList<>();
                        for (String hit : cnn) if (available.contains(hit) && !merged.contains(hit) && merged.size() < 8) merged.add(hit);
                        for (String hit : stroke) if (available.contains(hit) && !merged.contains(hit) && merged.size() < 8) merged.add(hit);
                        count(scores.get(setting.getKey() + "+fill")[v], merged, ch);
                    }
                }
            }
        } finally {
            recognizer.close();
        }
        System.out.printf("DaKanji evaluation: targets=%d variants=%d samples=%d index=%d%n",
                targets.size(), VARIANTS.length, targets.size() * VARIANTS.length, refs.size());
        System.out.println("method                top1     top5");
        for (var entry : scores.entrySet()) {
            int one = 0, five = 0;
            for (int[] variant : entry.getValue()) { one += variant[0]; five += variant[1]; }
            int total = targets.size() * VARIANTS.length;
            System.out.printf("%-20s %5.1f%%   %5.1f%%%n", entry.getKey(), 100.0 * one / total, 100.0 * five / total);
        }
        for (int v = 0; v < VARIANTS.length; v++) {
            System.out.printf("%s", VARIANTS[v]);
            for (var entry : scores.entrySet()) {
                int[] s = entry.getValue()[v];
                System.out.printf(" | %s %.1f/%.1f", entry.getKey(), 100.0 * s[0] / targets.size(),
                        100.0 * s[1] / targets.size());
            }
            System.out.println();
        }
    }

    private static void count(int[] score, List<String> ranked, String target) {
        if (!ranked.isEmpty() && ranked.get(0).equals(target)) score[0]++;
        if (ranked.stream().limit(5).anyMatch(target::equals)) score[1]++;
    }
}
