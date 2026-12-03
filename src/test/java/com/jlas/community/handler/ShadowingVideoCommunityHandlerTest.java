package com.jlas.community.handler;

import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.enums.ReportReason;
import com.jlas.shadowing.dto.RatingSummaryDto;
import com.jlas.shadowing.service.InteractionService;
import com.jlas.shadowing.service.ShadowingReportService;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShadowingVideoCommunityHandlerTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final InteractionService interactions = mock(InteractionService.class);
    private final ShadowingReportService reports = mock(ShadowingReportService.class);
    private final ShadowingVideoCommunityHandler handler = new ShadowingVideoCommunityHandler(jdbc, interactions, reports);

    private static CommunitySource source(Long owner, boolean publicAtSource, String state) {
        return new CommunitySource(CommunityContentType.SHADOWING_VIDEO, 1L, "t", null, owner, null, null, null, null,
                publicAtSource, Map.of(), state);
    }

    @SuppressWarnings("unchecked")
    private CommunitySource mapRow(String status, String visibility, String moderation) throws Exception {
        ArgumentCaptor<RowMapper<CommunitySource>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        when(jdbc.query(anyString(), any(SqlParameterSource.class), mapper.capture())).thenReturn(List.of());
        handler.resolve(1L);
        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(1L);
        when(rs.getObject("owner_id")).thenReturn(7L);
        when(rs.getLong("owner_id")).thenReturn(7L);
        when(rs.getString("status")).thenReturn(status);
        when(rs.getString("visibility")).thenReturn(visibility);
        when(rs.getString("moderation_status")).thenReturn(moderation);
        when(rs.getObject("duration_seconds")).thenReturn(95);
        return mapper.getValue().mapRow(rs, 0);
    }

    @Test void resolveDerivesPublicFlagAndSourceState() throws Exception {
        var ready = mapRow("READY", null, null);
        assertThat(ready.publicAtSource()).isTrue();
        assertThat(ready.sourceState()).isNull();
        assertThat(ready.extra()).containsEntry("durationSeconds", 95.0);
        assertThat(mapRow("PROCESSING", "PUBLIC", null).sourceState()).isEqualTo("NOT_READY");
        assertThat(mapRow("READY", "PRIVATE", null).sourceState()).isEqualTo("PRIVATE");
        var reported = mapRow("READY", "PUBLIC", "reported");
        assertThat(reported.sourceState()).isEqualTo("REPORTED");
        assertThat(reported.publicAtSource()).isFalse();
    }

    @Test void nonPublicVisibilityFollowsShadowingRules() {
        assertThat(handler.canViewNonPublic(source(7L, false, "REMOVED"), 7L, false)).isFalse();
        assertThat(handler.canViewNonPublic(source(7L, false, "REMOVED"), 9L, true)).isTrue();
        assertThat(handler.canViewNonPublic(source(7L, false, "REPORTED"), 7L, false)).isTrue();
        assertThat(handler.canViewNonPublic(source(7L, false, "PRIVATE"), 9L, true)).isFalse();
        assertThat(handler.canViewNonPublic(source(7L, true, null), 9L, true)).isTrue();
        assertThat(handler.canViewNonPublic(source(null, false, "PRIVATE"), null, false)).isFalse();
    }

    @Test void sourceNoticeExplainsWhyVideoIsHidden() {
        assertThat(handler.sourceNotice(source(7L, false, "REMOVED"), true)).contains("đã bị gỡ");
        assertThat(handler.sourceNotice(source(7L, false, "REVIEW"), true)).contains("chưa qua kiểm duyệt");
        assertThat(handler.sourceNotice(source(7L, false, "NOT_READY"), true)).contains("chưa xử lý xong");
        assertThat(handler.sourceNotice(source(7L, false, "PRIVATE"), true)).isNull();
    }

    @Test void reportMapsCommunityReasonsToShadowingCodes() {
        handler.report(1L, ReportReason.COPYRIGHT, " link ");
        verify(reports).report(1L, "COPYRIGHT", "link");
        handler.report(2L, ReportReason.SPAM, null);
        verify(reports).report(2L, "OTHER", "Spam");
        handler.report(3L, ReportReason.WRONG_CONTENT, "sai phụ đề");
        verify(reports).report(3L, "OTHER", "Nội dung sai: sai phụ đề");
        handler.report(4L, ReportReason.OTHER, "");
        verify(reports).report(4L, "OTHER", "");
    }

    @Test void ratingsComeFromShadowingInteractions() {
        var empty = new RatingSummaryDto();
        empty.setRatingCount(0);
        when(interactions.getRatingSummary(null, 1L)).thenReturn(empty);
        assertThat(handler.ratingOf(1L, 7L).ratingAvg()).isZero();
        var rated = new RatingSummaryDto();
        rated.setAvgRating(4.5);
        rated.setRatingCount(2);
        rated.setUserRating(5);
        when(interactions.saveRating(null, 1L, 5)).thenReturn(rated);
        var snapshot = handler.rate(1L, 5);
        assertThat(snapshot.ratingAvg()).isEqualTo(4.5);
        assertThat(snapshot.myRating()).isEqualTo(5);
        assertThat(handler.feedSelectSql()).contains("v.status = 'READY'", ":viewerId");
    }
}
