package com.jlas.flashcard.service;

import com.jlas.auth.entity.User;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardSetRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlashcardStudyAccessTest {
    @Mock FlashcardSetRepository sets;
    FlashcardStudyAccess access;

    @BeforeEach void setUp() { access = new FlashcardStudyAccess(sets); }

    @Test void ownerCanReadPrivateDraftButCannotStudyIt() {
        FlashcardSet set = set("PRIVATE", true);
        when(sets.findById(3L)).thenReturn(Optional.of(set));
        assertThat(access.readable(3L, 7L)).isSameAs(set);
        assertStatus(HttpStatus.BAD_REQUEST, () -> access.studyable(3L, 7L));
    }

    @Test void publishedPublicSetIsReadableAndStudyableByOthers() {
        FlashcardSet set = set("PUBLIC", false);
        when(sets.findById(3L)).thenReturn(Optional.of(set));
        assertThat(access.readable(3L, null)).isSameAs(set);
        assertThat(access.studyable(3L, 8L)).isSameAs(set);
    }

    @Test void privateAndPublicDraftSetsRejectOtherUsers() {
        when(sets.findById(3L)).thenReturn(Optional.of(set("PRIVATE", false)),
                Optional.of(set("PUBLIC", true)));
        assertStatus(HttpStatus.FORBIDDEN, () -> access.readable(3L, 8L));
        assertStatus(HttpStatus.FORBIDDEN, () -> access.studyable(3L, 8L));
    }

    @Test void missingAndDeletedSetsAreNotFoundEvenForOwner() {
        FlashcardSet deleted = set("PUBLIC", false);
        deleted.setDeletedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        when(sets.findById(3L)).thenReturn(Optional.empty(), Optional.of(deleted));
        assertStatus(HttpStatus.NOT_FOUND, () -> access.readable(3L, 7L));
        assertStatus(HttpStatus.NOT_FOUND, () -> access.studyable(3L, 7L));
    }

    private static FlashcardSet set(String visibility, boolean draft) {
        return FlashcardSet.builder().id(3L).owner(User.builder().id(7L).build())
                .visibility(visibility).draft(draft).build();
    }

    private static void assertStatus(HttpStatus expected, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(expected));
    }
}
