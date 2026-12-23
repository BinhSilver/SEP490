package com.jlas.jlptpath.util;

import java.util.List;

/** Selects a study start from the assessment while retaining the long-term target. */
public record JpathEntryDecision(String assessedLevel, AbilityBand abilityBand, String targetLevel,
        String studyStartLevel, ReinforcementMode reinforcementMode, String reinforcementLevel,
        List<String> weakSkills, boolean requiresCompletion, boolean keepTargetOffered, List<String> warmupSkills,
        String nextLevel) {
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

    public static boolean needsFoundation(AbilityBand band, List<String> weakSkills) {
        return band == AbilityBand.INTRODUCTORY || weakSkills.containsAll(BASE_SKILLS);
    }

    public static JpathEntryDecision decide(String assessed, AbilityBand band, String target,
            List<String> weak, boolean complete) {
        return decide(assessed, band, target, weak, complete, null);
    }

    public static JpathEntryDecision decide(String assessed, AbilityBand band, String target,
            List<String> weak, boolean complete, Boolean studyAhead) {
        int a = assessed == null ? -1 : LEVELS.indexOf(assessed), t = target == null ? -1 : LEVELS.indexOf(target);
        List<String> skills = weak == null ? List.of() : List.copyOf(weak);
        if (!complete || a < 0 || t < 0 || band == null) {
            return new JpathEntryDecision(assessed, band, target, a < 0 ? "N5" : assessed,
                    ReinforcementMode.NONE, assessed, skills, true, false, List.of(), null);
        }
        // target at or below the assessed level: study the assessed level, never an error
        if (t <= a) {
            return new JpathEntryDecision(assessed, band, target, assessed, ReinforcementMode.NONE, assessed, skills,
                    false, false, List.of(), null);
        }
        String next = LEVELS.get(a + 1);
        if (needsFoundation(band, skills)) {
            boolean keep = Boolean.TRUE.equals(studyAhead);
            return new JpathEntryDecision(assessed, band, target, keep ? next : assessed,
                    ReinforcementMode.FOUNDATION, assessed, skills, false, true, keep ? BASE_SKILLS : List.of(), next);
        }
        List<String> warm = skills.stream().filter(BASE_SKILLS::contains).toList();
        return new JpathEntryDecision(assessed, band, target, next,
                warm.isEmpty() ? ReinforcementMode.NONE : ReinforcementMode.MANDATORY, assessed, skills, false, false,
                warm, next);
    }
}
