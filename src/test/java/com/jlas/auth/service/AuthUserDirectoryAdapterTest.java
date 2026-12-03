package com.jlas.auth.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthUserDirectoryAdapterTest {
    private final UserRepository users = mock(UserRepository.class);
    private final AuthUserDirectoryAdapter adapter = new AuthUserDirectoryAdapter(users);

    @Test void displayNameFallsBackToEmailThenGenericLabel() {
        when(users.findById(1L)).thenReturn(Optional.of(User.builder().id(1L).fullName(" Lan ").email("l@test.vn").build()));
        when(users.findById(2L)).thenReturn(Optional.of(User.builder().id(2L).fullName(" ").email(" m@test.vn ").build()));
        when(users.findById(3L)).thenReturn(Optional.of(User.builder().id(3L).build()));
        when(users.findById(4L)).thenReturn(Optional.empty());
        assertThat(adapter.displayName(1L)).isEqualTo("Lan");
        assertThat(adapter.displayName(2L)).isEqualTo("m@test.vn");
        assertThat(adapter.displayName(3L)).isEqualTo("Người dùng");
        assertThat(adapter.displayName(4L)).isEqualTo("Người dùng");
    }

    @Test void bulkLookupsSkipNullsDuplicatesAndBlankValues() {
        when(users.findAllById(List.of(1L, 2L))).thenReturn(List.of(
                User.builder().id(1L).fullName("Lan").avatarUrl(" /a.png ").build(),
                User.builder().id(2L).fullName(" ").avatarUrl(null).build()));
        assertThat(adapter.displayNames(Arrays.asList(1L, null, 2L, 1L))).containsExactlyEntriesOf(java.util.Map.of(1L, "Lan"));
        assertThat(adapter.avatarUrls(Arrays.asList(1L, 2L))).containsExactlyEntriesOf(java.util.Map.of(1L, "/a.png"));
    }

    @Test void emptyInputsDoNotQuery() {
        assertThat(adapter.displayNames(null)).isEmpty();
        assertThat(adapter.displayNames(List.of())).isEmpty();
        assertThat(adapter.avatarUrls(Arrays.asList((Long) null))).isEmpty();
        verify(users, never()).findAllById(any());
    }
}
