package com.jlas.dictionary.service.impl;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DictionaryHandwritingMergeTest {
    @Test
    void cnnFirstDeduplicatesAndFillsFromStrokeMatcher() {
        assertEquals(List.of("日", "木", "人", "一"), DictionaryServiceImpl.mergeHandwritingCandidates(
                List.of("日", "木", "日", "未収録"), List.of("木", "人", "一"), Set.of("日", "木", "人", "一")));
    }

    @Test
    void emptyCnnKeepsStrokeRanking() {
        assertEquals(List.of("一", "二"), DictionaryServiceImpl.mergeHandwritingCandidates(
                List.of(), List.of("一", "二"), Set.of("一", "二")));
    }
}
