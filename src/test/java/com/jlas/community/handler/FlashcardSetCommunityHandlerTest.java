package com.jlas.community.handler;

import com.jlas.community.enums.CommunityContentType;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FlashcardSetCommunityHandlerTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final FlashcardSetCommunityHandler handler = new FlashcardSetCommunityHandler(jdbc);

    @Test @SuppressWarnings("unchecked")
    void resolveMapsRowIncludingPublicFlagAndCardCount() throws Exception {
        ArgumentCaptor<RowMapper<CommunitySource>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
        when(jdbc.query(anyString(), params.capture(), mapper.capture())).thenReturn(List.of());
        assertThat(handler.resolve(3L)).isEmpty();
        assertThat(((MapSqlParameterSource) params.getValue()).getValue("id")).isEqualTo(3L);

        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(3L);
        when(rs.getString("title")).thenReturn("N5 kanji");
        when(rs.getLong("owner_id")).thenReturn(7L);
        when(rs.getTimestamp("created_at")).thenReturn(Timestamp.valueOf(LocalDateTime.of(2026, 12, 1, 8, 0)));
        when(rs.getInt("is_public")).thenReturn(1);
        when(rs.getLong("card_count")).thenReturn(40L);
        var source = mapper.getValue().mapRow(rs, 0);
        assertThat(source.contentType()).isEqualTo(CommunityContentType.FLASHCARD_SET);
        assertThat(source.publicAtSource()).isTrue();
        assertThat(source.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 1, 8, 0));
        assertThat(source.extra()).containsEntry("cardCount", 40L);
    }

    @Test @SuppressWarnings("unchecked")
    void nullIdSkipsQueryAndFeedOnlyListsPublicSets() {
        assertThat(handler.resolve(null)).isEmpty();
        verify(jdbc, never()).query(anyString(), any(SqlParameterSource.class), any(RowMapper.class));
        assertThat(handler.feedSelectSql()).contains("s.visibility = 'PUBLIC'", "s.is_draft = 0",
                "NOT IN ('BLOCKED','UNSAFE','REMOVED')");
    }
}
