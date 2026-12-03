package com.jlas.moderation.security;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.moderation.service.SanctionStatusService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BanEnforcementFilterTest {
    private final SanctionStatusService status = mock(SanctionStatusService.class);
    private final BanEnforcementFilter filter = new BanEnforcementFilter(status);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static void login() {
        var principal = new UserPrincipal(7L, "a@test.vn", "x", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    private static MockHttpServletRequest get(String uri) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        return request;
    }

    @Test void anonymousRequestsPassWithoutBanLookup() throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(get("/api/flashcards"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
        verify(status, never()).activeBan(anyLong());
    }

    @Test void bannedUserCanStillReachAppealAuthAndNotifications() throws Exception {
        login();
        for (String uri : new String[] {"/appeal.html", "/api/auth/logout", "/api/appeals/mine",
                "/api/notifications", "/css/app.css", "/uploads/avatar/7.png", "/logo.png"}) {
            var chain = new MockFilterChain();
            filter.doFilter(get(uri), new MockHttpServletResponse(), chain);
            assertThat(chain.getRequest()).as(uri).isNotNull();
        }
        verify(status, never()).activeBan(anyLong());
    }

    @Test void bannedApiCallGetsForbiddenJsonWithEndDate() throws Exception {
        login();
        when(status.activeBan(7L)).thenReturn(Optional.of(
                new SanctionStatusService.ActiveBan(1L, LocalDateTime.of(2026, 12, 24, 9, 30), "spam")));
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(get("/api/flashcards"), response, chain);
        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"code\":\"ACCOUNT_BANNED\"", "đến 09:30 24/12/2026",
                "/appeal.html");
    }

    @Test void permanentBanOnPageRedirectsToAppeal() throws Exception {
        login();
        when(status.activeBan(7L)).thenReturn(Optional.of(new SanctionStatusService.ActiveBan(1L, null, "spam")));
        var response = new MockHttpServletResponse();
        filter.doFilter(get("/learning"), response, new MockFilterChain());
        assertThat(response.getRedirectedUrl()).isEqualTo("/appeal.html");

        var api = new MockHttpServletResponse();
        filter.doFilter(get("/api/me"), api, new MockFilterChain());
        assertThat(api.getContentAsString()).contains("vĩnh viễn");
    }

    @Test void userWithoutActiveBanPasses() throws Exception {
        login();
        when(status.activeBan(7L)).thenReturn(Optional.empty());
        var chain = new MockFilterChain();
        filter.doFilter(get("/api/flashcards"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
    }
}
