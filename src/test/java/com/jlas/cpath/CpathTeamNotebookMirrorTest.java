package com.jlas.cpath;

import com.jlas.jlptpath.service.impl.PathTeamNotebook;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CpathTeamNotebookMirrorTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<PathTeamNotebook> provider = mock(ObjectProvider.class);
    private final PathTeamNotebook team = mock(PathTeamNotebook.class);
    private final CpathTeamNotebookMirror mirror = new CpathTeamNotebookMirror(db, provider);

    @AfterEach void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.unbindResourceIfPossible(mirror);
    }

    private void word(String code, long entryId) {
        when(provider.getIfAvailable()).thenReturn(team);
        when(db.queryForList(contains("FROM cpath_item"), any(Object[].class)))
                .thenReturn(List.of(Map.of("code", code, "ja", "切符", "reading", "きっぷ")));
        when(db.queryForList(contains("normalized_reading = ?"), eq(Long.class), anyString(), anyString()))
                .thenReturn(List.of(entryId));
    }

    @Test void wrongAnswerAddsAndRightAnswerRemovesWithoutTransaction() {
        word("W1", 42L);
        mirror.answered(7L, "W1", false);
        verify(team).addWords(7L, List.of(42L));
        mirror.answered(7L, "W1", true);
        verify(team).removeWords(7L, List.of(42L));
    }

    @Test void learnerLinesNullsAndMissingNotebookAreIgnored() {
        mirror.answered(7L, "LINE-L3", false);
        mirror.answered(null, "W1", false);
        mirror.answered(7L, null, false);
        when(provider.getIfAvailable()).thenReturn(null);
        mirror.answered(7L, "W1", false);
        mirror.ensure(7L);
        verify(db, never()).queryForList(anyString(), any(Object[].class));
    }

    @Test void insideTransactionOnlyTheLastAnswerIsWrittenAfterCommit() {
        word("W1", 42L);
        TransactionSynchronizationManager.initSynchronization();
        mirror.answered(7L, "W1", false);
        mirror.answered(7L, "W1", true);
        verify(team, never()).addWords(anyLong(), any());
        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        assertThat(syncs).hasSize(1);
        syncs.forEach(TransactionSynchronization::afterCommit);
        syncs.forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        verify(team).removeWords(7L, List.of(42L));
        verify(team, never()).addWords(anyLong(), any());
        assertThat(TransactionSynchronizationManager.hasResource(mirror)).isFalse();
    }

    @Test void entryIdFallsBackToExpressionOnlyWhenReadingMissing() {
        when(db.queryForList(contains("normalized_reading = ?"), eq(Long.class), anyString(), anyString())).thenReturn(List.of());
        when(db.queryForList(contains("dictionary_status = 'PUBLISHED' ORDER BY id LIMIT 1"), eq(Long.class), anyString()))
                .thenReturn(List.of(9L));
        assertThat(mirror.entryId("切符", null)).isEqualTo(9L);
        assertThat(mirror.entryId("切符", "きっぷ")).isNull();
        assertThat(mirror.entryId(" ", "x")).isNull();
    }

    @Test void databaseFailureIsSwallowed() {
        when(provider.getIfAvailable()).thenReturn(team);
        when(db.queryForList(anyString(), any(Object[].class))).thenThrow(new IllegalStateException("db"));
        mirror.answered(7L, "W1", false);
        verify(team, never()).addWords(anyLong(), any());
    }
}
