package com.jlas.dictionary.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DictionaryContributionModerationHandlerTest {
    private final VocabularyEntryRepository entries = mock(VocabularyEntryRepository.class);
    private final DictionaryContributionModerationHandler handler = new DictionaryContributionModerationHandler(entries);

    private VocabularyEntry entry(String status) {
        var entry = VocabularyEntry.builder().id(5L).expression("推し").reading("おし").meaning(null)
                .normalizedExpression("推し").dictionaryStatus(status).build();
        when(entries.findById(5L)).thenReturn(Optional.of(entry));
        return entry;
    }

    @Test void snapshotShowsHeadwordReadingAndMeaning() {
        entry("PENDING");
        assertThat(handler.snapshot("WORD_CONTRIBUTION", 5L).contentPreview()).isEqualTo("推し 【おし】 ");
        when(entries.findById(6L)).thenReturn(Optional.empty());
        assertThat(handler.snapshot("WORD_CONTRIBUTION", 6L).contentPreview()).isNull();
    }

    @Test void resolvePublishesOrHidesButNeverRepublishes() {
        var pending = entry("PENDING");
        handler.resolve("WORD_CONTRIBUTION", 5L, true, "ok");
        assertThat(pending.getDictionaryStatus()).isEqualTo("PUBLISHED");

        entry("PUBLISHED");
        assertThatThrownBy(() -> handler.resolve("WORD_CONTRIBUTION", 5L, false, "x"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));

        when(entries.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> handler.resolve("WORD_CONTRIBUTION", 9L, true, "x"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test void reviseCanTakePublishedWordBackOut() {
        var published = entry("PUBLISHED");
        handler.revise("WORD_CONTRIBUTION", 5L, false, "sai");
        assertThat(published.getDictionaryStatus()).isEqualTo("HIDDEN");
        verify(entries).save(published);
    }

    @Test void detailListsPublishedDuplicates() {
        entry("PENDING");
        when(entries.findTop5ByNormalizedExpressionAndDictionaryStatusAndIdNot("推し", "PUBLISHED", 5L))
                .thenReturn(List.of(VocabularyEntry.builder().id(1L).expression("推し").reading("おし").meaning("idol").build()));
        var detail = handler.detail(5L).orElseThrow();
        assertThat(detail.status()).isEqualTo("PENDING");
        assertThat(detail.duplicates()).singleElement().satisfies(d -> assertThat(d.meaning()).isEqualTo("idol"));
        when(entries.findById(6L)).thenReturn(Optional.empty());
        assertThat(handler.detail(6L)).isEmpty();
        verify(entries, never()).save(any());
        assertThat(handler.supports("WORD_CONTRIBUTION")).isTrue();
    }
}
