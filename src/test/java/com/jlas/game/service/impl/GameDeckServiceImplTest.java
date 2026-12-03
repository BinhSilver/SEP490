package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardCardRepository;
import com.jlas.flashcard.service.FlashcardStudyAccess;
import com.jlas.game.enums.DeckField;
import com.jlas.game.repository.GameDeckJdbcRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameDeckServiceImplTest {
    @Mock GameDeckJdbcRepository queries;
    @Mock FlashcardCardRepository cards;
    @Mock FlashcardStudyAccess access;
    @Mock FlashcardSet set;
    GameDeckServiceImpl service;

    @BeforeEach void setUp() { service = new GameDeckServiceImpl(queries, cards, access); }

    private FlashcardCard card(long id, String front, String meaning) {
        return FlashcardCard.builder().id(id).front(front).meaning(meaning).build();
    }

    @Test void loadWordsRemovesDuplicatePromptsAndAnswersCaseInsensitively() {
        when(access.studyable(2L, 7L)).thenReturn(set);
        when(set.getId()).thenReturn(2L);
        when(set.getTitle()).thenReturn("Deck");
        when(cards.findBySetIdOrderByPositionAscIdAsc(2L)).thenReturn(List.of(
                card(1, "One", "first"), card(2, "one", "second"),
                card(3, "Three", "FIRST"), card(4, "Four", "fourth")));
        var words = service.loadWords(7L, 2L, DeckField.KANJI, DeckField.MEANING);
        assertThat(words.words()).extracting(word -> word.cardId()).containsExactly(1L, 4L);
        assertThat(words.title()).isEqualTo("Deck");
    }

    @Test void pickRejectsForeignCardAndCardsMissingAnswer() {
        when(access.studyable(2L, 7L)).thenReturn(set);
        when(cards.findBySetIdOrderByPositionAscIdAsc(2L)).thenReturn(List.of(card(1, "One", "first")));
        assertThatThrownBy(() -> service.pickCards(7L, 2L, DeckField.KANJI, DeckField.MEANING,
                List.of(2L), 1, "Memory"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        when(cards.findBySetIdOrderByPositionAscIdAsc(2L)).thenReturn(List.of(card(1, "One", null)));
        assertThatThrownBy(() -> service.pickCards(7L, 2L, DeckField.KANJI, DeckField.MEANING,
                List.of(1L), 1, "Memory"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
