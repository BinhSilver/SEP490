package com.jlas.dictionary.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.dto.PageResponse;
import com.jlas.dictionary.dto.SearchResultResponse;
import com.jlas.dictionary.dto.VocabularyResponse;
import com.jlas.dictionary.entity.DictionaryFavorite;
import com.jlas.dictionary.entity.DictionarySearchHistory;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.DictionaryFavoriteRepository;
import com.jlas.dictionary.repository.DictionarySearchHistoryRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DictionaryEngagementServiceTest {
    private final DictionaryService dictionary = mock(DictionaryService.class);
    private final DictionaryFavoriteRepository favorites = mock(DictionaryFavoriteRepository.class);
    private final DictionarySearchHistoryRepository history = mock(DictionarySearchHistoryRepository.class);
    private final VocabularyEntryRepository vocabulary = mock(VocabularyEntryRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final DictionaryEngagementService service =
            new DictionaryEngagementService(dictionary, favorites, history, vocabulary, users, jdbc);

    @BeforeEach void setUp() {
        when(users.getReferenceById(7L)).thenReturn(User.builder().id(7L).build());
        when(vocabulary.getReferenceById(5L)).thenReturn(VocabularyEntry.builder().id(5L).build());
    }

    private void found(List<VocabularyResponse> words) {
        when(dictionary.search("食べる", 0, 1, null)).thenReturn(SearchResultResponse.builder().searchMode("KANJI").total(words.size())
                .vocabularyResults(PageResponse.<VocabularyResponse>builder().content(words).build()).build());
    }

    private void notebookExists(long id, boolean exists) {
        when(jdbc.queryForObject(eq("SELECT COUNT(*) FROM user_notebook WHERE id=? AND user_id=?"), eq(Integer.class), eq(id), eq(7L)))
                .thenReturn(exists ? 1 : 0);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void inlineLookupValidatesQueryAndHandlesNoResult() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.inlineLookup(" ", 7L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.inlineLookup("x".repeat(101), 7L));
        found(List.of());
        assertCode(ErrorCode.NOT_FOUND, () -> service.inlineLookup("食べる", 7L));
    }

    @Test void inlineLookupRecordsHistoryAndSavedFlagForUsers() {
        found(List.of(VocabularyResponse.builder().id(5L).expression("食べる").reading("たべる").meaning("ăn").build()));
        when(favorites.existsById(new DictionaryFavorite.DictionaryFavoriteId(7L, 5L))).thenReturn(true);
        var response = service.inlineLookup(" 食べる ", 7L);
        assertThat(response.saved()).isTrue();
        assertThat(response.detailUrl()).isEqualTo("/dictionary/index.html?q=%E9%A3%9F%E3%81%B9%E3%82%8B");
        var saved = ArgumentCaptor.forClass(DictionarySearchHistory.class);
        verify(history).save(saved.capture());
        assertThat(saved.getValue().getSearchMode()).isEqualTo("KANJI");

        assertThat(service.inlineLookup("食べる", null).saved()).isFalse();
        verify(history, org.mockito.Mockito.times(1)).save(any());
    }

    @Test void saveFavoriteReportsWhetherItWasNew() {
        when(vocabulary.findById(5L)).thenReturn(Optional.of(VocabularyEntry.builder().id(5L).expression("猫").build()));
        when(favorites.insertIgnore(7L, 5L)).thenReturn(1);
        when(favorites.findById(new DictionaryFavorite.DictionaryFavoriteId(7L, 5L))).thenReturn(Optional.of(
                DictionaryFavorite.builder().vocabularyEntry(VocabularyEntry.builder().id(5L).expression("猫").build()).build()));
        assertThat(service.saveFavorite(7L, 5L).created()).isTrue();
        when(vocabulary.findById(6L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.saveFavorite(7L, 6L));
    }

    @Test void notebookNamesAreValidatedAndDuplicatesConflict() {
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.createNotebook(7L, " "));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.createNotebook(7L, "x".repeat(121)));
        doThrow(new DuplicateKeyException("uk")).when(jdbc).update(contains("INSERT INTO user_notebook(user_id,name"), eq(7L), eq("JLPT"));
        assertCode(ErrorCode.CONFLICT, () -> service.createNotebook(7L, " JLPT "));
    }

    @Test void notebookOwnershipAndDefaultNotebookRules() {
        notebookExists(3L, false);
        assertCode(ErrorCode.NOT_FOUND, () -> service.addToNotebook(7L, 3L, 5L));
        assertCode(ErrorCode.NOT_FOUND, () -> service.removeFromNotebook(7L, 3L, 5L));
        when(jdbc.queryForObject(contains("notebook_type='CUSTOM'"), eq(Integer.class), eq(4L), eq(7L))).thenReturn(0);
        assertCode(ErrorCode.NOT_FOUND, () -> service.deleteNotebook(7L, 4L));
        when(jdbc.queryForObject(contains("notebook_type IN ('PERSONAL','WEAKNESS')"), eq(Integer.class), eq(4L), eq(7L))).thenReturn(1);
        service.clearNotebook(7L, 4L);
        verify(jdbc).update("DELETE FROM user_notebook_entry WHERE notebook_id=?", 4L);
        verify(jdbc).update("DELETE FROM user_notebook_kanji WHERE notebook_id=?", 4L);
        verify(jdbc, never()).update(contains("INSERT IGNORE INTO user_notebook_entry"), any(), any());
        verify(dictionary, never()).search(anyString(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(), any());
    }
}
