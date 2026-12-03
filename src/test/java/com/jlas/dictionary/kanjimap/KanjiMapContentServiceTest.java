package com.jlas.dictionary.kanjimap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.kanjimap.KanjiMapContentService.Edit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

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

class KanjiMapContentServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private KanjiMapContentService service;

    @BeforeEach @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        var catalog = mock(KanjiMapCatalog.class);
        when(catalog.graph()).thenReturn((ObjectNode) new ObjectMapper().readTree("{\"counts\":{},\"nodes\":["
                + "{\"character\":\"日\",\"isKanji\":true,\"level\":\"N5\",\"hanViet\":\"NHẬT\",\"meaningVi\":\"ngày\"},"
                + "{\"character\":\"氵\",\"isKanji\":false,\"isRadical\":true,\"radicalNameVi\":\"thuỷ\"},"
                + "{\"character\":\"月\",\"isKanji\":true}]}"));
        service = new KanjiMapContentService(jdbc, catalog);
        when(jdbc.query(anyString(), any(RowMapper.class))).thenReturn(List.of());
        when(jdbc.query(anyString(), any(RowMapper.class), anyString())).thenReturn(List.of());
    }

    private static Edit kanji(long version, String level) {
        return new Edit(version, "NHẬT", "mặt trời", level, List.of("ニチ", "ニチ"), List.of("ひ"), "", "", List.of());
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void graphCountsKanjiByLevelAndUnclassified() {
        var graph = service.graph(true);
        assertThat(graph.path("counts").path("levels").path("N5").asInt()).isEqualTo(1);
        assertThat(graph.path("counts").path("unclassified").asInt()).isEqualTo(1);
        assertThat(graph.path("editedCount").asInt()).isZero();
        assertThat(service.graph(false).has("editedCount")).isFalse();
    }

    @Test void editsAreValidatedAgainstTheSourceNode() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> service.save("日", kanji(0, "N5"), null));
        assertCode(ErrorCode.NOT_FOUND, () -> service.save("x", kanji(0, "N5"), 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.save("日", kanji(0, "N6"), 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.save("日", new Edit(0, "", " ", "N5", List.of(), List.of(), "", "", List.of()), 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.save("日", new Edit(0, "", "x", "", List.of(), List.of(), "", "bộ", List.of()), 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.save("氵", new Edit(0, "", "", "", List.of(), List.of(), "", " ", List.of()), 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.save("氵", new Edit(0, "", "", "N5", List.of(), List.of(), "", "thuỷ", List.of()), 9L));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.save("日", kanji(-1, "N5"), 9L));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test void firstSaveInsertsVersionOneAndDeduplicatesReadings() {
        service.save("日", kanji(0, "N4"), 9L);
        verify(jdbc).update(contains("INSERT INTO kanji_map_content"), eq("日"),
                org.mockito.ArgumentMatchers.argThat((String json) -> json.contains("\"on\":[\"ニチ\"]") && json.contains("\"level\":\"N4\"")),
                any(), eq(9L));
    }

    @Test void concurrentEditsConflict() {
        doThrow(new DuplicateKeyException("uk")).when(jdbc).update(contains("INSERT INTO kanji_map_content"), any(Object[].class));
        assertCode(ErrorCode.CONFLICT, () -> service.save("日", kanji(0, "N5"), 9L));
        when(jdbc.update(contains("UPDATE kanji_map_content"), any(Object[].class))).thenReturn(0);
        assertCode(ErrorCode.CONFLICT, () -> service.save("日", kanji(3, "N5"), 9L));
    }

    @Test void entryWithoutSavedEditIsTheSourceAtVersionZero() {
        var entry = service.entry("日");
        assertThat(entry.version()).isZero();
        assertThat(entry.node().path("hanViet").asText()).isEqualTo("NHẬT");
        assertThat(entry.updatedBy()).isNull();
    }
}
