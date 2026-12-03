package com.jlas.moderation.security;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.moderation.service.BulkContentGuardService;
import com.jlas.moderation.service.BulkContentGuardService.Action;
import com.jlas.moderation.service.BulkContentGuardService.Hit;
import com.jlas.moderation.service.BulkContentGuardService.Kind;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BulkContentGuardFilterTest {
    private final BulkContentGuardService guard = mock(BulkContentGuardService.class);
    private final BulkContentGuardFilter filter = new BulkContentGuardFilter(guard);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static void login(String role) {
        var authorities = List.of(new SimpleGrantedAuthority(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(7L, "a", "x", authorities), null, authorities));
    }

    private static MockHttpServletRequest get(String uri) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        request.setRemoteAddr("10.0.0.1");
        return request;
    }

    private static Hit blocked(Kind kind, boolean newViolation, long retry) {
        return new Hit(true, newViolation, kind, null, 99, retry);
    }

    @Test void unclassifiedAndExemptRequestsPassUntouched() throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(get("/learning"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();

        login("ROLE_MODERATOR");
        when(guard.classify("GET", "/api/flashcards/1/export")).thenReturn(Kind.DOWNLOAD);
        var exempt = new MockFilterChain();
        filter.doFilter(get("/api/flashcards/1/export"), new MockHttpServletResponse(), exempt);
        assertThat(exempt.getRequest()).isNotNull();
        verify(guard, never()).hit(anyString(), any());
    }

    @Test void anonymousIsCountedByIpAndPassesWhileUnderLimit() throws Exception {
        when(guard.classify("GET", "/api/x")).thenReturn(Kind.DOWNLOAD);
        when(guard.hit("ip:10.0.0.1", Kind.DOWNLOAD)).thenReturn(new Hit(false, false, Kind.DOWNLOAD, null, 1, 0));
        var chain = new MockFilterChain();
        filter.doFilter(get("/api/x"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test void firstViolationOfLoggedInUserIsRecordedAndWarned() throws Exception {
        login("ROLE_LEARNER");
        var hit = blocked(Kind.UPLOAD, true, 45);
        when(guard.classify("GET", "/api/x")).thenReturn(Kind.UPLOAD);
        when(guard.hit("u:7", Kind.UPLOAD)).thenReturn(hit);
        when(guard.recordViolation(7L, hit, "/api/x")).thenReturn(Action.WARN);
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(get("/api/x"), response, chain);
        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("45");
        assertThat(response.getContentAsString()).contains("đăng tải nội dung quá nhanh", "45 giây", "cảnh báo",
                "\"action\":\"WARN\"", "\"retryAfterSeconds\":45");
    }

    @Test void suspendAndLockReplaceTheMessage() throws Exception {
        login("ROLE_LEARNER");
        when(guard.classify("GET", "/api/x")).thenReturn(Kind.DOWNLOAD);
        var hit = blocked(Kind.DOWNLOAD, true, 600);
        when(guard.hit("u:7", Kind.DOWNLOAD)).thenReturn(hit);
        when(guard.recordViolation(7L, hit, "/api/x")).thenReturn(Action.SUSPEND, Action.LOCK);
        var suspended = new MockHttpServletResponse();
        filter.doFilter(get("/api/x"), suspended, new MockFilterChain());
        assertThat(suspended.getContentAsString()).contains("tạm ngưng").doesNotContain("thử lại sau");
        var locked = new MockHttpServletResponse();
        filter.doFilter(get("/api/x"), locked, new MockFilterChain());
        assertThat(locked.getContentAsString()).contains("bị khoá", "\"action\":\"LOCK\"");
    }

    @Test void repeatedBlockAndRecordingFailureStillAnswer429WithoutAction() throws Exception {
        login("ROLE_LEARNER");
        when(guard.classify("GET", "/api/x")).thenReturn(Kind.DOWNLOAD);
        when(guard.hit("u:7", Kind.DOWNLOAD)).thenReturn(blocked(Kind.DOWNLOAD, false, 30));
        var repeated = new MockHttpServletResponse();
        filter.doFilter(get("/api/x"), repeated, new MockFilterChain());
        assertThat(repeated.getStatus()).isEqualTo(429);
        assertThat(repeated.getContentAsString()).doesNotContain("\"action\"");
        verify(guard, never()).recordViolation(any(), any(), anyString());

        var hit = blocked(Kind.DOWNLOAD, true, 30);
        when(guard.hit("u:7", Kind.DOWNLOAD)).thenReturn(hit);
        when(guard.recordViolation(7L, hit, "/api/x")).thenThrow(new IllegalStateException("db down"));
        var failed = new MockHttpServletResponse();
        filter.doFilter(get("/api/x"), failed, new MockFilterChain());
        assertThat(failed.getStatus()).isEqualTo(429);
        assertThat(failed.getContentAsString()).doesNotContain("\"action\"");
    }

    @Test void describeWaitRoundsUpToMinutesAndHours() {
        assertThat(BulkContentGuardFilter.describeWait(0)).isEqualTo("1 giây");
        assertThat(BulkContentGuardFilter.describeWait(89)).isEqualTo("89 giây");
        assertThat(BulkContentGuardFilter.describeWait(90)).isEqualTo("2 phút");
        assertThat(BulkContentGuardFilter.describeWait(5399)).isEqualTo("90 phút");
        assertThat(BulkContentGuardFilter.describeWait(5400)).isEqualTo("2 giờ");
    }
}
