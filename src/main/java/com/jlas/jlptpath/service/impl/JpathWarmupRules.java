package com.jlas.jlptpath.service.impl;

import com.jlas.jlptpath.entity.JpathWarmup;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** [JLAS-W0108] Owner 28/11 warm-up library — the pure rules (spec 2026-11-28-smart-test-warmup-library-design). */
public final class JpathWarmupRules {
    /** Questions per attempt, the pass mark and the most items a library keeps. */
    public static final int QUESTIONS = 20, PASS_PCT = 80, LIBRARY_MAX = 300;
    /** Attempts before the lower level is suggested; the first week (days); attempts after "ôn củng cố thêm". */
    public static final int ATTEMPTS = 5, WEEK_DAYS = 7, EXTRA_ATTEMPTS = 2;

    public enum State { READY, DONE_TODAY, OFFER_LOWER, ASK_MORE, FORCE_LOWER, PASSED, WAIVED }

    private JpathWarmupRules() { }

    /** At most {@code max} items spread evenly over the whole list (the first kept), the list itself when shorter. */
    public static <T> List<T> spread(List<T> items, int max) {
        if (items.size() <= max) return List.copyOf(items);
        List<T> out = new ArrayList<>(max);
        for (int i = 0; i < max; i++) out.add(items.get((int) ((long) i * items.size() / max)));
        return List.copyOf(out);
    }

    /** New items per day while warm-ups are pending: 1 → 85%, 2 → 75%, 3 → 70%. */
    public static int pacePct(int pending) {
        return switch (pending) {
            case 0 -> 100;
            case 1 -> 85;
            case 2 -> 75;
            default -> 70;
        };
    }

    /** {@code value} at {@code pct}%, rounded, never below 1 when it was above 0. */
    public static int scale(int value, int pct) {
        if (value <= 0 || pct >= 100) return value;
        return Math.max(1, Math.round(value * pct / 100f));
    }

    public static boolean passed(int correct, int total) {
        return total > 0 && correct * 100 >= PASS_PCT * total;
    }

    public static State state(JpathWarmup w, LocalDate today) {
        if (JpathWarmup.PASSED.equals(w.getStatus())) return State.PASSED;
        if (JpathWarmup.WAIVED.equals(w.getStatus())) return State.WAIVED;
        boolean doneToday = today.equals(w.getLastDay());
        if (w.getExtraLeft() != null) {
            if (w.getExtraLeft() <= 0) return State.FORCE_LOWER;
            return doneToday ? State.DONE_TODAY : State.READY;
        }
        boolean stuck = w.getAttempts() >= ATTEMPTS || today.isAfter(w.getStartedOn().plusDays(WEEK_DAYS - 1));
        if (stuck) return w.isDeclinedLower() ? State.ASK_MORE : State.OFFER_LOWER;
        return doneToday ? State.DONE_TODAY : State.READY;
    }

    /** Last day of the first week. */
    public static LocalDate weekEnd(LocalDate startedOn) {
        return startedOn.plusDays(WEEK_DAYS - 1);
    }
}
