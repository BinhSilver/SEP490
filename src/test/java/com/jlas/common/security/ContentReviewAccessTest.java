package com.jlas.common.security;

import com.jlas.auth.security.UserPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

class ContentReviewAccessTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static void login(long userId, String role) {
        var authorities = List.of(new SimpleGrantedAuthority(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(userId, "u", "x", authorities), null, authorities));
    }

    @Test void onlyCreatorOrAdminActingAsThemselvesIsAllowed() {
        assertThat(ContentReviewAccess.allowed(7L)).isFalse();
        login(7L, "ROLE_CONTENT_CREATOR");
        assertThat(ContentReviewAccess.allowed(7L)).isTrue();
        assertThat(ContentReviewAccess.allowed(8L)).isFalse();
        login(7L, "ROLE_ADMIN");
        assertThat(ContentReviewAccess.allowed(7L)).isTrue();
        login(7L, "ROLE_MODERATOR");
        assertThat(ContentReviewAccess.allowed(7L)).isFalse();
    }
}
