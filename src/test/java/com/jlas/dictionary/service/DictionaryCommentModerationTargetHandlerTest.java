package com.jlas.dictionary.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.DictionaryCommentReport;
import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.DictionaryCommentReportRepository;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import com.jlas.moderation.entity.ContentComment;
import com.jlas.moderation.repository.ContentCommentRepository;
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

class DictionaryCommentModerationTargetHandlerTest {
    private final ContentCommentRepository comments = mock(ContentCommentRepository.class);
    private final DictionaryCommentReportRepository reports = mock(DictionaryCommentReportRepository.class);
    private final VocabularyEntryRepository vocabulary = mock(VocabularyEntryRepository.class);
    private final KanjiRepository kanji = mock(KanjiRepository.class);
    private final DictionaryCommentModerationTargetHandler handler =
            new DictionaryCommentModerationTargetHandler(comments, reports, vocabulary, kanji);

    private static ContentComment comment(String type, long targetId) {
        return ContentComment.builder().id(1L).targetType(type).targetId(targetId).content("Nghĩa sai rồi").build();
    }

    @Test void snapshotLinksToWordOrKanjiPageWithEncodedSegment() {
        when(comments.findById(1L)).thenReturn(Optional.of(comment("VOCABULARY", 5L)));
        when(vocabulary.findById(5L)).thenReturn(Optional.of(VocabularyEntry.builder().expression("食べる").build()));
        var word = handler.snapshot("DICTIONARY_COMMENT", 1L);
        assertThat(word.contentPreview()).isEqualTo("Nghĩa sai rồi");
        assertThat(word.targetUrl()).isEqualTo("/search/word/%E9%A3%9F%E3%81%B9%E3%82%8B");

        when(comments.findById(2L)).thenReturn(Optional.of(comment("KANJI", 6L)));
        when(kanji.findById(6L)).thenReturn(Optional.of(Kanji.builder().character("日").build()));
        assertThat(handler.snapshot("DICTIONARY_COMMENT", 2L).targetUrl()).startsWith("/search/kanji/");

        when(comments.findById(3L)).thenReturn(Optional.of(comment("LESSON", 6L)));
        assertThat(handler.snapshot("DICTIONARY_COMMENT", 3L).contentPreview()).isNull();
        assertThat(handler.supports("DICTIONARY_COMMENT")).isTrue();
        assertThat(handler.supports("COMMENT")).isFalse();
    }

    @Test void rejectingHidesCommentAndResolvesOpenReports() {
        var c = comment("KANJI", 6L);
        var report = DictionaryCommentReport.builder().status("OPEN").build();
        when(comments.findForUpdateById(1L)).thenReturn(Optional.of(c));
        when(reports.findByCommentIdAndStatus(1L, "OPEN")).thenReturn(List.of(report));
        handler.resolve("DICTIONARY_COMMENT", 1L, false, "spam");
        assertThat(c.getIsHidden()).isTrue();
        assertThat(report.getStatus()).isEqualTo("RESOLVED");
        assertThat(report.getResolvedAt()).isNotNull();
        verify(comments).save(c);
    }

    @Test void approvingKeepsCommentVisibleAndRejectsReports() {
        var c = comment("VOCABULARY", 5L);
        var report = DictionaryCommentReport.builder().status("OPEN").build();
        when(comments.findForUpdateById(1L)).thenReturn(Optional.of(c));
        when(reports.findByCommentIdAndStatus(1L, "OPEN")).thenReturn(List.of(report));
        handler.resolve("DICTIONARY_COMMENT", 1L, true, "ok");
        assertThat(c.getIsHidden()).isFalse();
        assertThat(report.getStatus()).isEqualTo("REJECTED");
    }

    @Test void nonDictionaryOrMissingCommentIsNotFound() {
        when(comments.findForUpdateById(1L)).thenReturn(Optional.of(comment("LESSON", 5L)));
        when(comments.findForUpdateById(2L)).thenReturn(Optional.empty());
        for (long id : new long[] {1L, 2L}) {
            assertThatThrownBy(() -> handler.resolve("DICTIONARY_COMMENT", id, true, "ok"))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        verify(comments, never()).save(any());
    }
}
