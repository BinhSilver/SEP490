package com.jlas.kaiwa.memory;

import com.jlas.kaiwa.memory.MemoryTypes.Memory;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MemorySearchRankTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 9, 0);

    private static Memory memory(long id, long user, String topic, String content, int importance,
            LocalDateTime expires, double[] vector, String model) {
        return new Memory(id, user, "k" + id, "FACT", topic, content, importance, 1L, NOW.minusDays(id), expires, vector, model);
    }

    @Test void cosineHandlesMismatchedAndInvalidVectors() {
        assertThat(MemorySearch.cosine(new double[] {1, 0}, new double[] {1, 0})).isEqualTo(1);
        assertThat(MemorySearch.cosine(new double[] {1, 0}, new double[] {-1, 0})).isEqualTo(-1);
        assertThat(MemorySearch.cosine(new double[] {1, 0}, new double[] {0, 1})).isZero();
        assertThat(MemorySearch.cosine(new double[] {1}, new double[] {1, 2})).isZero();
        assertThat(MemorySearch.cosine(null, new double[] {1})).isZero();
        assertThat(MemorySearch.cosine(new double[] {Double.NaN}, new double[] {1})).isZero();
        assertThat(MemorySearch.cosine(new double[] {0, 0}, new double[] {1, 1})).isZero();
    }

    @Test void wordsFoldVietnameseAndAddJapaneseBigramsWithoutStopWords() {
        assertThat(MemorySearch.words("Tôi thích Đà Lạt")).contains("thich", "da", "lat").doesNotContain("toi");
        assertThat(MemorySearch.words("猫の名前")).contains("猫の名前", "猫の", "名前");
        assertThat(MemorySearch.words("勉強しています")).doesNotContain("して", "てい");
    }

    @Test void rankCombinesKeywordAndSemanticScoresAndSkipsOthersExpiredAndWeakMatches() {
        double[] q = {1, 0};
        var keywordOnly = memory(1, 7, "sở thích", "thích bóng đá", 0, null, null, null);
        var semantic = memory(2, 7, "khác", "nội dung", 0, null, new double[] {1, 0}, "m1");
        var weak = memory(3, 7, "khác", "nội dung", 0, null, new double[] {0, 1}, "m1");
        var otherModel = memory(4, 7, "khác", "nội dung", 0, null, new double[] {1, 0}, "m0");
        var expired = memory(5, 7, "bóng đá", "bóng đá", 0, NOW, null, null);
        var otherUser = memory(6, 8, "bóng đá", "bóng đá", 0, null, null, null);
        var hits = MemorySearch.rank(7, List.of(keywordOnly, semantic, weak, otherModel, expired, otherUser),
                "bóng đá", q, "m1", NOW, 0.5, 10);
        assertThat(hits).extracting(h -> h.memory().id()).containsExactly(2L, 1L);
        assertThat(hits.get(0).score()).isCloseTo(0.6, within(1e-9));
        assertThat(hits.get(1).score()).isCloseTo(0.4, within(1e-9));
        assertThat(MemorySearch.rank(7, List.of(keywordOnly, semantic), "bóng đá", q, "m1", NOW, 0.5, 1)).hasSize(1);
    }

    @Test void importanceAndRecencyBreakTies() {
        var older = memory(5, 7, "bóng đá", "x", 0, null, null, null);
        var newer = memory(2, 7, "bóng đá", "x", 0, null, null, null);
        var important = memory(9, 7, "bóng đá", "x", 10, null, null, null);
        var hits = MemorySearch.rank(7, List.of(older, newer, important), "bóng đá", null, "m1", NOW, 0.5, 10);
        assertThat(hits).extracting(h -> h.memory().id()).containsExactly(9L, 2L, 5L);
    }
}
