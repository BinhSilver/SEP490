package com.jlas.jlptpath.util;

import java.util.List;

/** [JLAS-W0108] Owner 28/11: assessment evidence and study destination are separate facts. */
public record JpathEntryDecision(String assessedLevel, AbilityBand abilityBand, String targetLevel,
        String studyStartLevel, ReinforcementMode reinforcementMode, String reinforcementLevel,
        List<String> weakSkills, boolean requiresCompletion) {
    public enum AbilityBand { PROFICIENT, BASIC, INTRODUCTORY }
    public enum ReinforcementMode { NONE, OPTIONAL, MANDATORY, FOUNDATION }
    private static final List<String> LEVELS = List.of("N5", "N4", "N3", "N2", "N1");

    public static AbilityBand band(String text) {
        if (text == null) return null;
        if (text.endsWith("Thành thạo")) return AbilityBand.PROFICIENT;
        if (text.endsWith("Căn bản")) return AbilityBand.BASIC;
        if (text.endsWith("Nhập môn")) return AbilityBand.INTRODUCTORY;
        return null;
    }

    public static JpathEntryDecision decide(String assessed, AbilityBand band, String target,
            List<String> weak, boolean complete) {
        int a = LEVELS.indexOf(assessed), t = LEVELS.indexOf(target);
        List<String> skills = weak == null ? List.of() : List.copyOf(weak);
        // target below the assessed level: keep the existing entry (study the assessed level), never an error
        if (complete && a >= 0 && band != null && t >= 0 && t < a) {
            return new JpathEntryDecision(assessed, band, target, assessed, ReinforcementMode.NONE, assessed, skills, false);
        }
        if (!complete || a < 0 || t < a || band == null) {
            return new JpathEntryDecision(assessed, band, target, a < 0 ? "N5" : assessed,
                    ReinforcementMode.NONE, assessed, skills, true);
        }
        boolean foundation = skills.size() == 3 || band == AbilityBand.INTRODUCTORY
                || band == AbilityBand.BASIC && t - a > 1;
        ReinforcementMode mode = foundation ? ReinforcementMode.FOUNDATION
                : band == AbilityBand.BASIC ? ReinforcementMode.MANDATORY
                : skills.isEmpty() ? ReinforcementMode.NONE : ReinforcementMode.OPTIONAL;
        return new JpathEntryDecision(assessed, band, target, foundation ? assessed : target, mode,
                assessed, skills, false);
    }
}
