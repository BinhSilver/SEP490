package com.jlas.jlptpath.util;

import java.util.List;

/**
 * [JLAS-W0108] Owner 28/11: assessment evidence and study destination are separate facts. Warm-up library rules
 * (spec 2026-11-28-smart-test-warmup-library-design): a target 2+ levels above the result studies the result level; one
 * level above with 1–2 weak base skills studies the target with a warm-up of those skills; very weak (all three, or the
 * Nhập môn band) suggests the result level, and the learner may keep the target ({@code keepTarget}) with all three.
 */
public record JpathEntryDecision(String assessedLevel, AbilityBand abilityBand, String targetLevel,
        String studyStartLevel, ReinforcementMode reinforcementMode, String reinforcementLevel,
        List<String> weakSkills, boolean requiresCompletion, boolean keepTargetOffered, List<String> warmupSkills) {
    public enum AbilityBand { PROFICIENT, BASIC, INTRODUCTORY }
    public enum ReinforcementMode { NONE, OPTIONAL, MANDATORY, FOUNDATION }
    private static final List<String> LEVELS = List.of("N5", "N4", "N3", "N2", "N1");
    public static final List<String> BASE_SKILLS = List.of("VOCAB", "KANJI", "GRAMMAR");

    public static AbilityBand band(String text) {
        if (text == null) return null;
        if (text.endsWith("Thành thạo")) return AbilityBand.PROFICIENT;
        if (text.endsWith("Căn bản")) return AbilityBand.BASIC;
        if (text.endsWith("Nhập môn")) return AbilityBand.INTRODUCTORY;
        return null;
    }

    public static JpathEntryDecision decide(String assessed, AbilityBand band, String target,
            List<String> weak, boolean complete) {
        return decide(assessed, band, target, weak, complete, null);
    }

    public static JpathEntryDecision decide(String assessed, AbilityBand band, String target,
            List<String> weak, boolean complete, Boolean keepTarget) {
        int a = assessed == null ? -1 : LEVELS.indexOf(assessed), t = target == null ? -1 : LEVELS.indexOf(target);
        List<String> skills = weak == null ? List.of() : List.copyOf(weak);
        if (!complete || a < 0 || t < 0 || band == null) {
            return new JpathEntryDecision(assessed, band, target, a < 0 ? "N5" : assessed,
                    ReinforcementMode.NONE, assessed, skills, true, false, List.of());
        }
        // target at or below the assessed level: study the assessed level, never an error
        if (t <= a) {
            return new JpathEntryDecision(assessed, band, target, assessed, ReinforcementMode.NONE, assessed, skills,
                    false, false, List.of());
        }
        if (t - a > 1) {
            return new JpathEntryDecision(assessed, band, target, assessed, ReinforcementMode.FOUNDATION, assessed,
                    skills, false, false, List.of());
        }
        boolean veryWeak = skills.containsAll(BASE_SKILLS) || band == AbilityBand.INTRODUCTORY;
        if (veryWeak) {
            boolean keep = Boolean.TRUE.equals(keepTarget);
            return new JpathEntryDecision(assessed, band, target, keep ? target : assessed,
                    ReinforcementMode.FOUNDATION, assessed, skills, false, true, keep ? BASE_SKILLS : List.of());
        }
        List<String> warm = skills.stream().filter(BASE_SKILLS::contains).toList();
        return new JpathEntryDecision(assessed, band, target, target,
                warm.isEmpty() ? ReinforcementMode.NONE : ReinforcementMode.MANDATORY, assessed, skills, false, false,
                warm);
    }
}
