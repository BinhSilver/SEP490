package com.jlas.dictionary.kanjimap;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KanjiMapProgressServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final KanjiMapCatalog catalog = mock(KanjiMapCatalog.class);
    private final KanjiMapProgressService service = new KanjiMapProgressService(jdbc, catalog);

    @Test void guestsCannotReadOrSaveProgress() {
        for (Runnable call : List.<Runnable>of(() -> service.mastered(null), () -> service.update(null, "日", true))) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        }
    }

    @Test void unknownCharacterIsNotFoundAndNothingIsWritten() {
        when(catalog.contains("x")).thenReturn(false);
        assertThatThrownBy(() -> service.update(7L, "x", true)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test void masteringIsIdempotentInsertAndUnmasteringDeletes() {
        when(catalog.contains("日")).thenReturn(true);
        service.update(7L, "日", true);
        verify(jdbc).update(contains("ON DUPLICATE KEY UPDATE"), eq(7L), eq("日"));
        service.update(7L, "日", false);
        verify(jdbc).update(contains("DELETE FROM user_kanji_mastery"), eq(7L), eq("日"));
    }

    @Test void masteredListIsQueriedForTheUser() {
        when(jdbc.queryForList(anyString(), eq(String.class), eq(7L))).thenReturn(List.of("日", "月"));
        assertThat(service.mastered(7L)).containsExactly("日", "月");
    }
}
