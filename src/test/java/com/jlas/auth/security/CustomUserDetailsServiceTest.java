package com.jlas.auth.security;

import com.jlas.auth.entity.Role;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomUserDetailsServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final CustomUserDetailsService service = new CustomUserDetailsService(users);

    @Test void loadsPrincipalWithCanonicalRole() {
        when(users.findByEmail("a@test.vn")).thenReturn(Optional.of(User.builder().id(7L).email("a@test.vn")
                .passwordHash("hash").role(Role.builder().name("SUPER_ADMIN").build()).build()));
        var principal = (UserPrincipal) service.loadUserByUsername("a@test.vn");
        assertThat(principal.userId()).isEqualTo(7L);
        assertThat(principal.getPassword()).isEqualTo("hash");
        assertThat(principal.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
    }

    @Test void userWithoutRoleIsLearner() {
        when(users.findByEmail("a@test.vn")).thenReturn(Optional.of(User.builder().id(7L).email("a@test.vn").build()));
        assertThat(service.loadUserByUsername("a@test.vn").getAuthorities())
                .extracting(Object::toString).containsExactly("ROLE_LEARNER");
    }

    @Test void unknownAndLockedAccountsAreRejected() {
        when(users.findByEmail("x@test.vn")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.loadUserByUsername("x@test.vn")).isInstanceOf(UsernameNotFoundException.class);
        when(users.findByEmail("a@test.vn")).thenReturn(Optional.of(User.builder().id(7L).email("a@test.vn")
                .lockedAt(LocalDateTime.of(2026, 12, 1, 0, 0)).build()));
        assertThatThrownBy(() -> service.loadUserByUsername("a@test.vn")).isInstanceOf(LockedException.class);
    }
}
