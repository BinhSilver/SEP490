package com.jlas.dictionary.util;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentOrderingTest {
    private static final class Item {
        final long id;
        Integer order;
        Item(long id, Integer order) { this.id = id; this.order = order; }
    }

    @Test void renumberGoesThroughTemporaryRangeAboveCurrentMaxThenOneToN() {
        var items = List.of(new Item(1, 5), new Item(2, null), new Item(3, 2));
        List<List<Integer>> flushed = new ArrayList<>();
        ContentOrdering.renumber(items, i -> i.order, (i, v) -> i.order = v,
                list -> { flushed.add(list.stream().map(i -> i.order).toList()); return list; });
        assertThat(flushed).containsExactly(List.of(6, 7, 8), List.of(1, 2, 3));
    }

    @Test void sortsByRequestedIdsWhenSetsMatchExactly() {
        var existing = List.of(new Item(1, 1), new Item(2, 2), new Item(3, 3));
        assertThat(ContentOrdering.sortByRequestedIds(existing, i -> i.id, List.of(3L, 1L, 2L), "bài học"))
                .extracting(i -> i.id).containsExactly(3L, 1L, 2L);
    }

    @Test void rejectsDuplicateMissingExtraOrUnknownIds() {
        var existing = List.of(new Item(1, 1), new Item(2, 2));
        for (List<Long> bad : List.of(List.of(1L, 1L), List.of(1L), List.of(1L, 2L, 3L), List.of(1L, 9L))) {
            assertThatThrownBy(() -> ContentOrdering.sortByRequestedIds(existing, i -> i.id, bad, "phần"))
                    .as(bad.toString())
                    .isInstanceOfSatisfying(ApiException.class, e -> {
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST);
                        assertThat(e.getMessage()).contains("phần");
                    });
        }
    }
}
