package com.jlas.flashcard.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.dto.LessonContentResponse;
import com.jlas.dictionary.dto.LessonVocabularyResponse;
import com.jlas.dictionary.service.DictionaryService;
import com.jlas.flashcard.dto.FlashcardDtos.CardInput;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.dto.FlashcardDtos.SetDetailDto;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardCardRepository;
import com.jlas.flashcard.repository.FlashcardSetRepository;
import com.jlas.flashcard.repository.FlashcardTextbookLinks;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LessonFlashcardServiceTest {
    @Mock FlashcardTextbookLinks textbookLinks;
    @Mock FlashcardSetRepository sets;
    @Mock FlashcardService flashcards;
    @Mock DictionaryService dictionary;
    @Mock FlashcardCardRepository cardRepository;
    @Mock LessonHanViet hanViet;
    LessonFlashcardService service;

    @BeforeEach void setUp() {
        service = new LessonFlashcardService(textbookLinks, sets, flashcards, dictionary, cardRepository, hanViet);
    }

    @Test void requiresUserBeforeReadingLesson() {
        assertThatThrownBy(() -> service.studySet(1L, null)).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        verifyNoInteractions(textbookLinks, sets, flashcards, dictionary);
    }

    @Test void selectsFirstNonKanjiGeneratedSetWithCards() {
        when(textbookLinks.forLesson(1L)).thenReturn(List.of(
                new FlashcardTextbookLinks.Link(2L, "Kanji", true, 5),
                new FlashcardTextbookLinks.Link(3L, "Empty", false, 0),
                new FlashcardTextbookLinks.Link(4L, "Vocabulary", false, 7)));
        assertThat(service.studySet(1L, 7L)).isEqualTo(4L);
        verifyNoInteractions(sets, flashcards, dictionary, cardRepository);
    }

    @Test void createsPrivateSetFromDistinctValidLessonWordsAndMarksIt() {
        var first = word(11L, " 学校 ", "がっこう", "school");
        var duplicate = word(12L, "学校", "がっこう", "duplicate");
        var kana = word(13L, "あい", "あい", "love");
        when(textbookLinks.forLesson(1L)).thenReturn(List.of());
        when(dictionary.getLessonContent(1L)).thenReturn(LessonContentResponse.builder().id(1L)
                .title(" Lesson ").textbookTitle("Book")
                .vocabularies(List.of(first, duplicate, kana)).build());
        when(hanViet.byVocabularyId(List.of(11L, 12L, 13L))).thenReturn(Map.of(11L, "Học hiệu"));
        when(hanViet.compose(List.of("学校", "あい"))).thenReturn(Map.of("学校", "Composed"));
        SetDetailDto createdDetail = new SetDetailDto();
        createdDetail.setId(30L);
        when(flashcards.create(any(SetRequest.class), eq(7L))).thenReturn(createdDetail);
        FlashcardSet saved = FlashcardSet.builder().id(30L).build();
        when(sets.findById(30L)).thenReturn(Optional.of(saved));

        assertThat(service.studySet(1L, 7L)).isEqualTo(30L);
        ArgumentCaptor<SetRequest> request = ArgumentCaptor.forClass(SetRequest.class);
        verify(flashcards).create(request.capture(), eq(7L));
        assertThat(request.getValue().getVisibility()).isEqualTo("PRIVATE");
        assertThat(request.getValue().getTitle()).isEqualTo("Book · Lesson");
        assertThat(request.getValue().getCards()).hasSize(2);
        assertThat(request.getValue().getCards().getFirst().getHanViet()).isEqualTo("Học hiệu");
        assertThat(request.getValue().getCards().getFirst().getPosition()).isEqualTo(1);
        assertThat(request.getValue().getCards().get(1).getReading()).isNull();
        assertThat(saved.getModerationSummary()).isEqualTo("LESSON_VOCAB:1");
        verify(sets).save(same(saved));
    }

    @Test void existingSetUpdatesOnlyMissingOrAutomaticallyComposedHanViet() {
        FlashcardSet own = FlashcardSet.builder().id(30L).build();
        when(sets.findFirstByOwnerIdAndModerationSummaryAndDeletedAtIsNullOrderByIdDesc(7L, "LESSON_VOCAB:1"))
                .thenReturn(own);
        FlashcardCard missing = FlashcardCard.builder().front("学校").build();
        FlashcardCard auto = FlashcardCard.builder().front("先生").hanViet("Tiên sinh").build();
        FlashcardCard edited = FlashcardCard.builder().front("学生").hanViet("Mine").build();
        when(cardRepository.findBySetIdOrderByPositionAscIdAsc(30L)).thenReturn(List.of(missing, auto, edited));
        when(dictionary.getLessonContent(1L)).thenReturn(LessonContentResponse.builder().vocabularies(List.of(
                word(11L, "学校", "がっこう", "school"), word(12L, "先生", "せんせい", "teacher"),
                word(13L, "学生", "がくせい", "student"))).build());
        when(hanViet.byVocabularyId(List.of(11L, 12L, 13L))).thenReturn(Map.of(
                11L, "Học hiệu", 12L, "Thầy", 13L, "Học sinh"));
        when(hanViet.compose(List.of("学校", "先生", "学生"))).thenReturn(Map.of(
                "学校", "Học hiệu", "先生", "Tiên sinh", "学生", "Học sinh"));

        assertThat(service.studySet(1L, 7L)).isEqualTo(30L);
        assertThat(missing.getHanViet()).isEqualTo("Học hiệu");
        assertThat(auto.getHanViet()).isEqualTo("Thầy");
        assertThat(edited.getHanViet()).isEqualTo("Mine");
        verify(cardRepository).saveAll(List.of(missing, auto));
        verifyNoInteractions(flashcards);
    }

    @Test void noValidVocabularyReturnsBadRequest() {
        when(textbookLinks.forLesson(1L)).thenReturn(List.of());
        when(dictionary.getLessonContent(1L)).thenReturn(LessonContentResponse.builder().id(1L)
                .vocabularies(List.of(word(11L, "語", null, " "))).build());
        assertThatThrownBy(() -> service.studySet(1L, 7L)).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        verifyNoInteractions(flashcards);
    }

    @Test void cardsTrimsDeduplicatesAndCapsDatabaseFields() {
        String longFront = "語".repeat(501);
        String longReading = "あ".repeat(256);
        String longMeaning = "m".repeat(501);
        List<CardInput> cards = LessonFlashcardService.cards(List.of(
                word(1L, longFront, longReading, longMeaning), word(2L, longFront, longReading, longMeaning),
                word(3L, "あい", "あい", "love")));
        assertThat(cards).hasSize(2);
        assertThat(cards.getFirst().getFront()).hasSize(500);
        assertThat(cards.getFirst().getReading()).hasSize(255);
        assertThat(cards.getFirst().getMeaning()).hasSize(500);
        assertThat(cards.get(1).getReading()).isNull();
    }

    private static LessonVocabularyResponse word(Long id, String expression, String reading, String meaning) {
        return LessonVocabularyResponse.builder().id(id).expression(expression).reading(reading).meaning(meaning).build();
    }
}
