package com.jlas.learning.service;

import com.jlas.auth.entity.User;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import com.jlas.flashcard.dto.FlashcardDtos.CardDto;
import com.jlas.flashcard.dto.FlashcardDtos.SetDetailDto;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.dto.FlashcardDtos.StudySummaryDto;
import com.jlas.flashcard.service.FlashcardService;
import com.jlas.learning.entity.UserLearningPath;
import com.jlas.learning.entity.UserLearningPathItem;
import com.jlas.learning.repository.UserLearningPathItemRepository;
import com.jlas.learning.repository.UserLearningPathRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WarmUpFlashcardServiceTest {
    private final FlashcardService flashcards = mock(FlashcardService.class);
    private final UserLearningPathRepository paths = mock(UserLearningPathRepository.class);
    private final UserLearningPathItemRepository items = mock(UserLearningPathItemRepository.class);
    private final VocabularyEntryRepository vocabulary = mock(VocabularyEntryRepository.class);
    private final WarmUpFlashcardService service = new WarmUpFlashcardService(flashcards, paths, items, vocabulary);
    private UserLearningPath path;

    @BeforeEach void setUp() {
        path = UserLearningPath.builder().id(3L).user(User.builder().id(7L).build()).build();
        when(paths.findActiveForFlashcardUpdate(7L)).thenReturn(Optional.of(path));
        when(items.findVocabularyEntryIdsIn(eq(3L), any())).thenReturn(List.of(2L, 1L, 4L));
        when(vocabulary.findAllById(List.of(2L, 1L, 4L))).thenReturn(List.of(
                word(2L, "ねこ", "ねこ", "mèo"), word(1L, "犬", "いぬ", "chó"),
                word(4L, "犬", "いぬ", "chó (trùng)"), word(5L, "x", "", "thiếu cách đọc")));
    }

    private static VocabularyEntry word(long id, String expression, String reading, String meaning) {
        return VocabularyEntry.builder().id(id).expression(expression).reading(reading).meaning(meaning).build();
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void onlyWarmUpWeakVocabularyItemsBecomeCards() {
        var vocab = word(1L, "犬", "いぬ", "chó");
        assertThat(WarmUpFlashcardService.isFlashcardItem(UserLearningPathItem.builder().phase("WARM_UP")
                .vocabularyEntry(vocab).reasonCode("WEAK_VOCAB_ITEM").build())).isTrue();
        assertThat(WarmUpFlashcardService.isFlashcardItem(UserLearningPathItem.builder().phase("GOAL_LEARNING")
                .vocabularyEntry(vocab).reasonCode("WEAK_VOCAB_ITEM").build())).isFalse();
        assertThat(WarmUpFlashcardService.isFlashcardItem(UserLearningPathItem.builder().phase("WARM_UP")
                .reasonCode("WEAK_VOCAB_ITEM").build())).isFalse();
    }

    @Test void ensureSetCreatesPrivateDeduplicatedSetOnce() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> service.ensureSet(null));
        var created = new SetDetailDto();
        created.setId(40L);
        when(flashcards.create(any(SetRequest.class), eq(7L))).thenReturn(created);
        assertThat(service.ensureSet(7L)).isEqualTo(40L);
        var request = ArgumentCaptor.forClass(SetRequest.class);
        verify(flashcards).create(request.capture(), eq(7L));
        assertThat(request.getValue().getVisibility()).isEqualTo("PRIVATE");
        assertThat(request.getValue().getCards()).extracting(c -> c.getFront()).containsExactly("犬", "ねこ");
        assertThat(path.getWarmUpFlashcardSetId()).isEqualTo(40L);
        verify(paths).save(path);

        // same membership: the existing set (and its remembered progress) is kept
        assertThat(service.ensureSet(7L)).isEqualTo(40L);
        verify(flashcards, org.mockito.Mockito.times(1)).create(any(), anyLong());
    }

    @Test void changedMembershipUpdatesSetKeepingExistingCardIds() {
        path.setWarmUpFlashcardSetId(40L);
        path.setWarmUpFlashcardVersion("old");
        var existing = new SetDetailDto();
        existing.setCards(List.of(CardDto.builder().id(900L).front("犬").reading("いぬ").build()));
        when(flashcards.set(40L, 7L)).thenReturn(existing);
        assertThat(service.ensureSet(7L)).isEqualTo(40L);
        var request = ArgumentCaptor.forClass(SetRequest.class);
        verify(flashcards).update(eq(40L), request.capture(), eq(7L));
        assertThat(request.getValue().getCards()).extracting(c -> c.getId()).containsExactly(900L, null);
    }

    @Test void noActivePathOrNoWeakWords() {
        when(paths.findActiveForFlashcardUpdate(8L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.ensureSet(8L));
        when(items.findVocabularyEntryIdsIn(eq(3L), any())).thenReturn(List.of());
        when(vocabulary.findAllById(List.of())).thenReturn(List.of());
        assertThat(service.ensureSet(7L)).isNull();
        assertThat(service.isCompleted(path)).isFalse();
    }

    @Test void completedOnlyWhenCurrentSetIsFullyRemembered() {
        var created = new SetDetailDto();
        created.setId(40L);
        when(flashcards.create(any(SetRequest.class), eq(7L))).thenReturn(created);
        service.ensureSet(7L);
        when(flashcards.summary(40L, 7L)).thenReturn(StudySummaryDto.builder().remembered(1).total(2).build());
        assertThat(service.isCompleted(path)).isFalse();
        when(flashcards.summary(40L, 7L)).thenReturn(StudySummaryDto.builder().remembered(2).total(2).build());
        assertThat(service.isCompleted(path)).isTrue();
        path.setWarmUpFlashcardVersion("stale");
        assertThat(service.isCompleted(path)).isFalse();
    }

    @Test void rememberValidatesSetCardAndStatus() {
        path.setWarmUpFlashcardSetId(40L);
        assertCode(ErrorCode.CONFLICT, () -> service.remember(7L, 41L, 900L, "REMEMBERED"));
        var set = new SetDetailDto();
        set.setCards(List.of(CardDto.builder().id(900L).build()));
        when(flashcards.set(40L, 7L)).thenReturn(set);
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.remember(7L, 40L, 901L, "REMEMBERED"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.remember(7L, 40L, 900L, "MAYBE"));
        verify(flashcards, never()).updateProgress(anyLong(), any(), anyLong());
        service.remember(7L, 40L, 900L, "NOT_REMEMBERED");
        verify(flashcards).updateProgress(eq(900L), any(), eq(7L));
    }
}
