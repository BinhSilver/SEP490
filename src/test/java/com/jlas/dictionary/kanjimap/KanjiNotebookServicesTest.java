package com.jlas.dictionary.kanjimap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** KanjiMapNotebookService and KanjiNotebookStudyContent. */
class KanjiNotebookServicesTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final KanjiMapCatalog catalog = mock(KanjiMapCatalog.class);
    private final KanjiMapContentService content = mock(KanjiMapContentService.class);
    private final KanjiMapNotebookService notebook = new KanjiMapNotebookService(jdbc, catalog, content);

    private void ownsNotebook(boolean owns) {
        when(jdbc.queryForObject(contains("FROM user_notebook WHERE id=? AND user_id=?"), eq(Integer.class), eq(3L), eq(7L)))
                .thenReturn(owns ? 1 : 0);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void savingRequiresLoginOwnNotebookAndKnownCharacters() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> notebook.save(null, 3L, List.of("日")));
        ownsNotebook(false);
        assertCode(ErrorCode.NOT_FOUND, () -> notebook.save(7L, 3L, List.of("日")));
        ownsNotebook(true);
        assertCode(ErrorCode.VALIDATION_FAILED, () -> notebook.save(7L, 3L, List.of()));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> notebook.save(7L, 3L, Collections.nCopies(101, "日")));
        when(catalog.contains("日")).thenReturn(true);
        assertCode(ErrorCode.NOT_FOUND, () -> notebook.save(7L, 3L, List.of("日", "x")));
        verify(jdbc, never()).update(contains("INSERT INTO user_notebook_kanji"), any(), any());
    }

    @Test void duplicatesAreSavedOnce() {
        ownsNotebook(true);
        when(catalog.contains("日")).thenReturn(true);
        when(catalog.contains("月")).thenReturn(true);
        notebook.save(7L, 3L, List.of("日", "月", "日"));
        verify(jdbc, times(2)).update(contains("INSERT INTO user_notebook_kanji"), eq(3L), anyString());
    }

    @Test @SuppressWarnings("unchecked")
    void emptyNotebookSkipsTheGraph() {
        ownsNotebook(true);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(3L))).thenReturn(List.of());
        assertThat(notebook.entries(7L, 3L)).isEmpty();
        verify(content, never()).graph(org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test @SuppressWarnings("unchecked")
    void studyDetailsReadNodeAndDistinctComponents() throws Exception {
        var node = (ObjectNode) new ObjectMapper().readTree("{\"hanViet\":\"NHẬT\",\"meaningVi\":\"mặt trời\","
                + "\"on\":[\"ニチ\"],\"kun\":[\"ひ\"],\"strokes\":[\"M1\"],"
                + "\"components\":[{\"character\":\"口\"},{\"character\":\"口\"},{\"character\":\"\"}]}");
        when(content.entry("日")).thenReturn(new KanjiMapContentService.Entry(node, node, 1, null, null));
        when(jdbc.query(anyString(), any(RowMapper.class), eq("日"))).thenReturn(List.of("明", "晴"));
        var details = new KanjiNotebookStudyContent(content, jdbc).details("日");
        assertThat(details.hanViet()).isEqualTo("NHẬT");
        assertThat(details.on()).containsExactly("ニチ");
        assertThat(details.components()).containsExactly("口");
        assertThat(details.usedIn()).containsExactly("明", "晴");
        assertThat(details.memoryHint()).isEmpty();
    }
}
