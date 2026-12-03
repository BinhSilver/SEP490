package com.jlas.auth.security;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurrentUserTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static void login(Object principal) {
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, authorities));
    }

    @Test void anonymousHasNoUserAndRequireThrowsUnauthorized() {
        assertThat(CurrentUser.current()).isEmpty();
        assertThat(CurrentUser.hasRole("ROLE_ADMIN")).isFalse();
        assertThatThrownBy(CurrentUser::requireUserId).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    @Test void principalOfAnotherTypeIsIgnored() {
        login("plain-string-principal");
        assertThat(CurrentUser.currentUserId()).isEmpty();
    }

    @Test void unauthenticatedTokenIsIgnored() {
        var principal = new UserPrincipal(7L, "a@test.vn", "x", List.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null));
        assertThat(CurrentUser.current()).isEmpty();
    }

    @Test void loggedInPrincipalExposesIdAndRoles() {
        login(new UserPrincipal(7L, "a@test.vn", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        assertThat(CurrentUser.requireUserId()).isEqualTo(7L);
        assertThat(CurrentUser.hasRole("ROLE_ADMIN")).isTrue();
        assertThat(CurrentUser.hasRole("ROLE_MODERATOR")).isFalse();
    }
}
