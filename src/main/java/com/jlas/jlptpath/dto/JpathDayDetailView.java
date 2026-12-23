package com.jlas.jlptpath.dto;

import com.jlas.jlptpath.enums.JpathDayKind;
import java.time.LocalDate;
import java.util.List;

/**
 * [JLAS-W0108] Detail of one history day: the items touched (first touched first), the submitted checks and the
 * items answered wrong or rated "Chưa nhớ" (each once, in the order they first went wrong). {@code today} is the
 * learner's study day by the app clock (E2E-002): the page caps "Hôm sau" there, not at the browser's date.
 * {@code newLearned} / {@code reviewed} use the same counters as the history list (QA 16/12: the calendar showed 0/0).
 */
public record JpathDayDetailView(LocalDate day, JpathDayKind kind, boolean done, int cpAwarded,
                                 List<JpathDayItemView> items, List<JpathCheckSummaryView> checks,
                                 List<JpathDayItemView> wrongItems, LocalDate today, int newLearned, int reviewed) {
}
