package com.jlas.flashcard.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardCardRepository;
import com.jlas.flashcard.repository.FlashcardSetRepository;
import com.jlas.moderation.entity.ContentComment;
import com.jlas.moderation.repository.ContentCommentRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlashcardModerationTargetHandlerTest {
    @Mock FlashcardSetRepository sets;
    @Mock FlashcardCardRepository cards;
    @Mock ContentCommentRepository comments;
    FlashcardModerationTargetHandler handler;

    @BeforeEach void setUp() { handler = new FlashcardModerationTargetHandler(sets, cards, comments); }

    @Test void supportsOnlyFlashcardTargets() {
        assertThat(handler.supports("FLASHCARD_SET")).isTrue();
        assertThat(handler.supports("FLASHCARD_COMMENT")).isTrue();
        assertThat(handler.supports("VIDEO")).isFalse();
        assertThat(handler.supports(null)).isFalse();
    }

    @Test void snapshotIncludesSetAndCardTextOrCommentText() {
        FlashcardSet set = FlashcardSet.builder().id(3L).title("Title").description("Description").build();
        FlashcardCard card = FlashcardCard.builder().front("漢字").reading("かんじ").meaning("kanji")
                .back("back").hanViet("Hán tự").exampleJa("日本語").exampleVi("Japanese").build();
        ContentComment comment = ContentComment.builder().targetId(3L).content("Report text").build();
        when(sets.findById(3L)).thenReturn(Optional.of(set));
        when(cards.findBySetIdOrderByPositionAscIdAsc(3L)).thenReturn(List.of(card));
        when(comments.findById(9L)).thenReturn(Optional.of(comment));

        var setSnapshot = handler.snapshot("FLASHCARD_SET", 3L);
        assertThat(setSnapshot.contentPreview()).contains("Title", "Description", "漢字", "かんじ", "kanji", "back", "Hán tự", "日本語", "Japanese");
        assertThat(setSnapshot.targetUrl()).isEqualTo("/flashcard/study.html?setId=3");
        var commentSnapshot = handler.snapshot("FLASHCARD_COMMENT", 9L);
        assertThat(commentSnapshot.contentPreview()).isEqualTo("Report text");
        assertThat(commentSnapshot.targetUrl()).isEqualTo("/flashcard/study.html?setId=3");
    }

    @Test void resolveApprovalAndRejectionSetVisibilityAndSummary() {
        FlashcardSet set = FlashcardSet.builder().id(3L).visibility("PRIVATE").build();
        when(sets.findById(3L)).thenReturn(Optional.of(set));
        handler.resolve("FLASHCARD_SET", 3L, true, "ignored");
        assertThat(set.getModerationStatus()).isEqualTo("SAFE");
        assertThat(set.getVisibility()).isEqualTo("PUBLIC");
        assertThat(set.getModerationCheckedAt()).isNotNull();
        handler.resolve("FLASHCARD_SET", 3L, false, "  unsafe  ");
        assertThat(set.getModerationStatus()).isEqualTo("BLOCKED");
        assertThat(set.getModerationSummary()).isEqualTo("unsafe");
        assertThat(set.getVisibility()).isEqualTo("PRIVATE");
        verify(sets, times(2)).save(same(set));
    }

    @Test void resolveCommentTogglesHiddenState() {
        ContentComment comment = ContentComment.builder().id(9L).targetId(3L).build();
        when(comments.findById(9L)).thenReturn(Optional.of(comment));
        handler.resolve("FLASHCARD_COMMENT", 9L, false, null);
        assertThat(comment.getIsHidden()).isTrue();
        handler.resolve("FLASHCARD_COMMENT", 9L, true, null);
        assertThat(comment.getIsHidden()).isFalse();
        verify(comments, times(2)).save(same(comment));
    }

    @Test void missingOrDeletedTargetsReturnExactErrorCode() {
        FlashcardSet deleted = FlashcardSet.builder().id(3L)
                .deletedAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        when(sets.findById(3L)).thenReturn(Optional.empty(), Optional.of(deleted));
        when(comments.findById(9L)).thenReturn(Optional.empty());
        assertNotFound(() -> handler.resolve("FLASHCARD_SET", 3L, true, null));
        assertNotFound(() -> handler.resolve("FLASHCARD_SET", 3L, true, null));
        assertNotFound(() -> handler.resolve("FLASHCARD_COMMENT", 9L, true, null));
        verify(sets, never()).save(any());
        verify(comments, never()).save(any());
    }

    private static void assertNotFound(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
