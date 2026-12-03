package com.jlas.flashcard.service.impl;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.history.ViewHistoryRepository;
import com.jlas.flashcard.ai.HanVietAiService;
import com.jlas.flashcard.dto.FlashcardDtos.FolderRequest;
import com.jlas.flashcard.dto.FlashcardDtos.SetRatingRequest;
import com.jlas.flashcard.dto.FlashcardDtos.StartQuizRequest;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.*;
import com.jlas.flashcard.service.FlashcardFileCodec;
import com.jlas.flashcard.service.FlashcardSrsService;
import com.jlas.flashcard.service.FlashcardStudyAccess;
import com.jlas.game.service.AvatarFrameService;
import com.jlas.moderation.repository.ContentCommentRatingRepository;
import com.jlas.moderation.repository.ContentCommentRepository;
import com.jlas.moderation.service.ContentModerationPort;
import com.jlas.moderation.service.ModerationRateLimitService;
import com.jlas.moderation.service.UserActionPolicyPort;
import com.jlas.notification.service.UserNotificationPort;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FlashcardServiceImplTest {
    @Mock FlashcardSetRepository sets;
    @Mock FlashcardCardRepository cards;
    @Mock FlashcardFolderRepository folders;
    @Mock FlashcardCardProgressRepository progress;
    @Mock FlashcardUserSetStateRepository states;
    @Mock FlashcardStudySessionRepository sessions;
    @Mock FlashcardStudySessionItemRepository sessionItems;
    @Mock UserRepository users;
    @Mock HanVietAiService hanVietAiService;
    @Mock ContentCommentRepository comments;
    @Mock ContentCommentRatingRepository ratings;
    @Mock ContentModerationPort moderation;
    @Mock ModerationRateLimitService imageRateLimits;
    @Mock UserActionPolicyPort actionPolicy;
    @Mock UserNotificationPort notifications;
    @Mock FlashcardStudyAccess studyAccess;
    @Mock FlashcardFileCodec fileCodec;
    @Mock FlashcardSrsService srs;
    @Mock AvatarFrameService frames;
    @Mock ViewHistoryRepository history;
    @Mock FlashcardSetStatsRepository setStats;
    @Mock JdbcTemplate jdbcTemplate;
    @InjectMocks FlashcardServiceImpl service;

    @Test void deleteMakesOwnedSetPrivateAndSoftDeletesIt() {
        FlashcardSet set = set(7L);
        set.setVisibility("PUBLIC");
        when(sets.findById(3L)).thenReturn(Optional.of(set));
        service.delete(3L, 7L);
        assertThat(set.getVisibility()).isEqualTo("PRIVATE");
        assertThat(set.getDeletedAt()).isNotNull();
        verify(sets).save(same(set));
    }

    @Test void onlyOwnerCanDeleteAndDeletedSetsStayMissing() {
        FlashcardSet set = set(7L);
        when(sets.findById(3L)).thenReturn(Optional.of(set));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.delete(3L, 8L));
        set.setDeletedAt(java.time.LocalDateTime.of(2026, 1, 1, 0, 0));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.delete(3L, 7L));
        verify(sets, never()).save(any());
    }

    @Test void folderNameMustBePresentAndUniqueForUser() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.createFolder(new FolderRequest(" "), 7L));
        when(folders.existsByOwnerIdAndNameIgnoreCase(7L, "Words")).thenReturn(true);
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.createFolder(new FolderRequest(" Words "), 7L));
        verify(folders, never()).save(any());
    }

    @Test void selfRatingAndOutOfRangeRatingAreRejectedBeforeSaving() {
        FlashcardSet owned = set(7L);
        FlashcardSet other = set(8L);
        when(studyAccess.readable(3L, 7L)).thenReturn(owned, other);
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.rate(3L, new SetRatingRequest(5), 7L));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.rate(3L, new SetRatingRequest(0), 7L));
        verifyNoInteractions(states);
    }

    @Test void quizRejectsSameQuestionAndAnswerAndInsufficientCardPool() {
        StartQuizRequest request = new StartQuizRequest();
        request.setSetId(3L);
        request.setQuestionField("MEANING");
        request.setAnswerField("MEANING");
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.startQuiz(request, 7L));
        verifyNoInteractions(studyAccess);

        request.setQuestionField("KANJI");
        when(studyAccess.studyable(3L, 7L)).thenReturn(set(7L));
        when(cards.findBySetIdOrderByPositionAscIdAsc(3L)).thenReturn(List.of());
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.startQuiz(request, 7L));
        verify(sessions, never()).save(any());
    }

    private static FlashcardSet set(long ownerId) {
        return FlashcardSet.builder().id(3L).owner(User.builder().id(ownerId).build()).build();
    }

    private static void assertStatus(HttpStatus status, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(status));
    }
}
