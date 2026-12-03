package com.jlas.auth.security;

import com.jlas.auth.util.JwtUtil;
import com.jlas.config.AuthProperties;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {
    private static final String SECRET = "a-test-secret-that-is-at-least-32-chars";
    private final UserDetailsService users = mock(UserDetailsService.class);
    private final JwtAuthenticationFilter filter =
            new JwtAuthenticationFilter(new AuthProperties(SECRET, 900, 86400), users);
    private final UserPrincipal principal = new UserPrincipal(7L, "a@test.vn", "hash",
            List.of(new SimpleGrantedAuthority("ROLE_LEARNER")));

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private MockHttpServletRequest request(String uri) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        return request;
    }

    private void run(MockHttpServletRequest request) throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).as("chain always continues").isNotNull();
    }

    @Test void bearerHeaderAuthenticatesUser() throws Exception {
        when(users.loadUserByUsername("a@test.vn")).thenReturn(principal);
        var request = request("/api/me");
        request.addHeader("Authorization", "Bearer " + JwtUtil.generateToken("a@test.vn", SECRET, 60));
        run(request);
        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isInstanceOf(UsernamePasswordAuthenticationToken.class);
        assertThat(auth.getPrincipal()).isEqualTo(principal);
        assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_LEARNER");
    }

    @Test void tokenIsAlsoReadFromCookiesAndQueryParameter() throws Exception {
        when(users.loadUserByUsername("a@test.vn")).thenReturn(principal);
        String token = JwtUtil.generateToken("a@test.vn", SECRET, 60);
        for (String cookie : new String[] {"access_token", "accessToken", "jwt"}) {
            var request = request("/learning");
            request.setCookies(new Cookie("other", "x"), new Cookie(cookie, token));
            run(request);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).as(cookie).isNotNull();
            SecurityContextHolder.clearContext();
        }
        var query = request("/arena/ws");
        query.setParameter("access_token", " " + token + " ");
        run(query);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test void invalidOrExpiredTokensStayAnonymousWithoutUserLookup() throws Exception {
        for (String token : new String[] {"garbage", JwtUtil.generateToken("a@test.vn", SECRET, -5),
                JwtUtil.generateToken("a@test.vn", "another-secret-also-thirty-two-chars!", 60)}) {
            var request = request("/api/me");
            request.addHeader("Authorization", "Bearer " + token);
            run(request);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }
        verify(users, never()).loadUserByUsername(anyString());
    }

    @Test void lockedAccountClearsContextAndFlagsRequest() throws Exception {
        when(users.loadUserByUsername("a@test.vn")).thenThrow(new LockedException("locked"));
        var request = request("/api/me");
        request.addHeader("Authorization", "Bearer " + JwtUtil.generateToken("a@test.vn", SECRET, 60));
        run(request);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getAttribute(JwtAuthenticationFilter.ACCOUNT_LOCKED_ATTRIBUTE)).isEqualTo(true);
    }

    @Test void existingAuthenticationIsNotReplaced() throws Exception {
        var existing = new UsernamePasswordAuthenticationToken("someone", null, List.of());
        SecurityContextHolder.getContext().setAuthentication(existing);
        var request = request("/api/me");
        request.addHeader("Authorization", "Bearer " + JwtUtil.generateToken("a@test.vn", SECRET, 60));
        run(request);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(existing);
        verify(users, never()).loadUserByUsername(anyString());
    }

    @Test void publicStaticFilesSkipTheFilter() throws Exception {
        for (String uri : new String[] {"/css/app.css", "/js/pages/x.js", "/favicon.ico", "/flashcard/style.css",
                "/uploads/avatar/1.png", "/shadowing/icon/a.svg"}) {
            var request = request(uri);
            request.addHeader("Authorization", "Bearer " + JwtUtil.generateToken("a@test.vn", SECRET, 60));
            run(request);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).as(uri).isNull();
        }
        verify(users, never()).loadUserByUsername(anyString());
    }
}
