package com.jlas.dictionary.service.impl;

import com.jlas.auth.security.UserPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LessonPageImageServiceImplTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final LessonPageImageServiceImpl service = new LessonPageImageServiceImpl(jdbc);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void missingTableDisablesPageImagesAndIsRecheckedOnlyAfterAMinute() {
        when(jdbc.queryForObject(contains("information_schema"), eq(Integer.class))).thenThrow(new QueryTimeoutException("x"));
        var response = service.listForLesson(5L);
        assertThat(response.isAvailable()).isFalse();
        assertThat(response.getItems()).isEmpty();
        assertThat(service.isAvailable()).isFalse();
        verify(jdbc, times(1)).queryForObject(contains("information_schema"), eq(Integer.class));
    }

    @Test @SuppressWarnings("unchecked")
    void learnersOnlySeePublishedLessonsButContentCreatorsSeeDrafts() {
        when(jdbc.queryForObject(contains("information_schema"), eq(Integer.class))).thenReturn(1);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(5L))).thenReturn(List.of());
        assertThat(service.listForLesson(5L).isAvailable()).isTrue();
        verify(jdbc).query(contains("l.status = 'PUBLISHED'"), any(RowMapper.class), eq(5L));

        var authorities = List.of(new SimpleGrantedAuthority("ROLE_CONTENT_CREATOR"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(9L, "c", "x", authorities), null, authorities));
        service.listForLesson(5L);
        verify(jdbc, times(1)).query(argThat((String sql) -> !sql.contains("l.status = 'PUBLISHED'")), any(RowMapper.class), eq(5L));
        verify(jdbc, times(1)).queryForObject(contains("information_schema"), eq(Integer.class));
        verify(jdbc, never()).update(anyString());
    }
}
