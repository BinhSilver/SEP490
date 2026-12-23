package com.jlas.jlptpath.util;

import com.jlas.jlptpath.enums.JpathCheckKind;
import com.jlas.jlptpath.enums.JpathDayKind;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathSessionMode;
import com.jlas.jlptpath.enums.JpathSessionTab;
import com.jlas.jlptpath.enums.JpathStepKind;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.util.JpathQueueInput.DueCard;
import com.jlas.jlptpath.util.JpathQueueInput.KanaRowPlan;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * [JLAS-W0108] Pure ordering of a study session queue: reviews first, then new items per tab with their checks.
 * The list helpers return new lists and renumber {@code step} (0-based).
 */
public final class JpathQueueBuilder {

    static final int GROUP_SIZE = 10;
    static final int NOTEBOOK_LIMIT = 50;

    private static final List<JpathTab> CARD_TABS = List.of(JpathTab.VOCAB, JpathTab.KANJI, JpathTab.GRAMMAR, JpathTab.KANA);

    private JpathQueueBuilder() {
    }

    private record Card(JpathTab tab, DueCard card) {
    }

    private static final Comparator<Card> REVIEW_ORDER = Comparator
            .comparing((Card c) -> !c.card().hard())
            .thenComparing(c -> !c.card().notebook())
            .thenComparing(c -> c.card().nextReviewAt(), Comparator.nullsLast(Comparator.<LocalDateTime>naturalOrder()))
            .thenComparing(c -> c.tab().ordinal())
            .thenComparing(c -> c.card().code());

    public static List<JpathQueueStep> build(JpathQueueInput in) {
        List<JpathQueueStep> q = new ArrayList<>();
        JpathSessionMode mode = in.mode();
        if (mode == JpathSessionMode.NOTEBOOK) {
            reviews(in, q, true);
        } else if (mode == JpathSessionMode.TODAY) {
            reviews(in, q, false);
            boolean skillDay = in.dayKind() == JpathDayKind.SKILL
                    && (in.tab() == JpathSessionTab.COMBINED || in.tab() == JpathSessionTab.SKILL);
            // Plan 3 Task 16: a skill day queues its reviews only; Reading and Listening are skill sessions
            if (!skillDay) {
                news(in, q);
            } else if (in.skillQuizNeeded()) {
                // QA 20/11: the day completion waits for the skill-day quiz (#25, bug 95), so the review round ends
                // with it; the check service turns the FREE_QUIZ step into the #25 source (V/K/G quiz or kana rows)
                q.add(new JpathQueueStep(0, JpathStepKind.MICRO_CHECK, JpathTab.SKILL, null, null,
                        JpathCheckKind.FREE_QUIZ, null, false));
            }
        } else {
            news(in, q);
        }
        return renumber(q);
    }

    /** Tabs whose review cards belong to this session (several tabs are merged and sorted together). */
    private static List<JpathTab> reviewTabs(JpathSessionTab tab) {
        return switch (tab) {
            case COMBINED, SKILL -> CARD_TABS;
            default -> List.of(JpathTab.valueOf(tab.name()));
        };
    }

    private static void reviews(JpathQueueInput in, List<JpathQueueStep> q, boolean notebookOnly) {
        List<Card> cards = new ArrayList<>();
        for (JpathTab t : reviewTabs(in.tab())) {
            for (DueCard c : in.due().getOrDefault(t, List.of())) {
                if (!notebookOnly || c.notebook()) cards.add(new Card(t, c));
            }
        }
        cards.sort(REVIEW_ORDER);
        Map<JpathTab, Integer> room = new HashMap<>(in.reviewRoom());
        int taken = 0;
        for (Card c : cards) {
            if (notebookOnly) {
                if (taken == NOTEBOOK_LIMIT) break;
            } else if (!c.card().hard()) {
                int left = room.getOrDefault(c.tab(), 0);
                if (left <= 0) continue;
                room.put(c.tab(), left - 1);
            }
            taken++;
            // Owner 03/12: reviews are done with the shared flashcard, no typed-reading cards any more
            q.add(new JpathQueueStep(0, JpathStepKind.REVIEW, c.tab(), c.card().type(), c.card().code(), null, null, false));
        }
        if (!notebookOnly && !in.grammarDue().isEmpty() && reviewTabs(in.tab()).contains(JpathTab.GRAMMAR)) {
            q.add(check(JpathTab.GRAMMAR, JpathCheckKind.GRAMMAR_REVIEW, null));
        }
    }

    /** Keeps the first {@code max} review cards (often forgotten first, then oldest due); checks and new items stay. */
    public static List<JpathQueueStep> limitReviews(List<JpathQueueStep> q, int max) {
        List<JpathQueueStep> out = new ArrayList<>(q.size());
        int cards = 0;
        for (JpathQueueStep s : q) {
            if (s.kind() == JpathStepKind.REVIEW && ++cards > max) continue;
            out.add(s);
        }
        return renumber(out);
    }

    private static List<JpathTab> newTabs(JpathQueueInput in) {
        return switch (in.tab()) {
            case COMBINED -> in.kanaPhase() ? List.of(JpathTab.KANA, JpathTab.VOCAB)
                    : List.of(JpathTab.VOCAB, JpathTab.KANJI, JpathTab.GRAMMAR);
            case SKILL -> List.of();
            default -> List.of(JpathTab.valueOf(in.tab().name()));
        };
    }

    private static void news(JpathQueueInput in, List<JpathQueueStep> q) {
        for (JpathTab t : newTabs(in)) {
            switch (t) {
                case KANA -> kana(in.kanaRows(), q);
                case VOCAB -> vocab(in.newCodes().getOrDefault(t, List.of()), q);
                case KANJI -> simple(t, JpathItemType.KANJI, in.newCodes().getOrDefault(t, List.of()), q);
                case GRAMMAR -> grammar(in.newCodes().getOrDefault(t, List.of()), in.grammarPracticeCodes(), q);
                default -> { }
            }
        }
    }

    private static void kana(List<KanaRowPlan> rows, List<JpathQueueStep> q) {
        for (KanaRowPlan row : rows) {
            for (String code : row.kanaCodes()) q.add(card(JpathTab.KANA, JpathItemType.KANA, code));
            q.add(check(JpathTab.KANA, JpathCheckKind.KANA_ROW, row.rowCode()));
        }
    }

    private static void vocab(List<String> codes, List<JpathQueueStep> q) {
        for (int i = 0; i < codes.size(); i++) {
            q.add(card(JpathTab.VOCAB, JpathItemType.VOCAB, codes.get(i)));
            if ((i + 1) % GROUP_SIZE == 0) {
                q.add(new JpathQueueStep(0, JpathStepKind.GROUP_EXERCISE, JpathTab.VOCAB, null, null,
                        JpathCheckKind.GROUP_EXERCISE, null, false));
            }
        }
        if (!codes.isEmpty()) q.add(check(JpathTab.VOCAB, JpathCheckKind.MICRO_CHECK, null));
    }

    private static void simple(JpathTab tab, JpathItemType type, List<String> codes, List<JpathQueueStep> q) {
        for (String code : codes) q.add(card(tab, type, code));
        if (!codes.isEmpty()) q.add(check(tab, JpathCheckKind.MICRO_CHECK, null));
    }

    /**
     * Owner 01/12: the day's patterns are read one after the other (a book), then one grammar check covers them all;
     * the per-pattern "Luyện ngay" step is no longer queued (it stays on the lesson page). {@code practice} is kept
     * for the callers.
     */
    private static void grammar(List<String> codes, Set<String> practice, List<JpathQueueStep> q) {
        for (String code : codes) {
            q.add(card(JpathTab.GRAMMAR, JpathItemType.GRAMMAR, code));
        }
        if (!codes.isEmpty()) q.add(check(JpathTab.GRAMMAR, JpathCheckKind.MICRO_CHECK, null));
    }

    private static JpathQueueStep card(JpathTab tab, JpathItemType type, String code) {
        return new JpathQueueStep(0, JpathStepKind.NEW, tab, type, code, null, null, false);
    }

    private static JpathQueueStep check(JpathTab tab, JpathCheckKind kind, String itemCode) {
        return new JpathQueueStep(0, JpathStepKind.MICRO_CHECK, tab, null, itemCode, kind, null, false);
    }

    /** Appends a repeat of {@code of} unless that item already has {@code maxRepeatsPerItem} repeats queued. */
    public static List<JpathQueueStep> appendRepeat(List<JpathQueueStep> q, JpathQueueStep of, int maxRepeatsPerItem) {
        long repeats = q.stream()
                .filter(s -> s.repeat() && s.kind() == of.kind() && s.tab() == of.tab()
                        && Objects.equals(s.itemCode(), of.itemCode()))
                .count();
        List<JpathQueueStep> out = new ArrayList<>(q);
        if (repeats < maxRepeatsPerItem) out.add(of.asRepeat(out.size()));
        return renumber(out);
    }

    /**
     * [JLAS-W0108] F149: Inserts a repeat of {@code of} immediately before the first {@code MICRO_CHECK} of
     * {@code of.tab()} after {@code fromPos} (or at the end when none follows), capped at {@code maxRepeats} repeats.
     */
    public static List<JpathQueueStep> insertRepeatBeforeCheck(List<JpathQueueStep> queue, int fromPos,
            JpathQueueStep of, int maxRepeats) {
        long repeats = queue.stream()
                .filter(s -> s.repeat() && s.itemType() == of.itemType() && Objects.equals(s.itemCode(), of.itemCode()))
                .count();
        if (repeats >= maxRepeats) {
            return renumber(new ArrayList<>(queue));
        }
        int insertAt = queue.size();
        for (int i = Math.max(0, fromPos + 1); i < queue.size(); i++) {
            JpathQueueStep s = queue.get(i);
            if (s.kind() == JpathStepKind.MICRO_CHECK && s.tab() == of.tab()) {
                insertAt = i;
                break;
            }
        }
        List<JpathQueueStep> out = new ArrayList<>(queue);
        out.add(insertAt, of.asRepeat(0));
        return renumber(out);
    }

    /** Inserts {@code steps} right after index {@code position} (−1 = at the front). */
    public static List<JpathQueueStep> insertAfter(List<JpathQueueStep> q, int position, List<JpathQueueStep> steps) {
        List<JpathQueueStep> out = new ArrayList<>(q);
        int at = Math.max(0, Math.min(position + 1, out.size()));
        out.addAll(at, steps);
        return renumber(out);
    }

    /** Moves the first step carrying {@code itemCode} to index {@code position}; unknown code → unchanged copy. */
    public static List<JpathQueueStep> moveToPosition(List<JpathQueueStep> q, String itemCode, int position) {
        List<JpathQueueStep> out = new ArrayList<>(q);
        for (int i = 0; i < out.size(); i++) {
            if (Objects.equals(out.get(i).itemCode(), itemCode)) {
                JpathQueueStep s = out.remove(i);
                out.add(Math.max(0, Math.min(position, out.size())), s);
                break;
            }
        }
        return renumber(out);
    }

    private static List<JpathQueueStep> renumber(List<JpathQueueStep> q) {
        List<JpathQueueStep> out = new ArrayList<>(q.size());
        for (int i = 0; i < q.size(); i++) out.add(q.get(i).atStep(i));
        return out;
    }
}
