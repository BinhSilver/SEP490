package com.jlas.flashcard.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.dto.LessonContentResponse;
import com.jlas.dictionary.dto.LessonVocabularyResponse;
import com.jlas.dictionary.service.DictionaryService;
import com.jlas.flashcard.dto.FlashcardDtos.CardInput;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardSetRepository;
import com.jlas.flashcard.repository.FlashcardTextbookLinks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * "Ôn tập bằng Flashcard" on a lesson page: the set to study for that lesson.
 * A lesson with a generated textbook set uses it; any other lesson gets the learner's own private set,
 * built once from the lesson's vocabulary and found again next time by its marker.
 */
@Service
@RequiredArgsConstructor
public class LessonFlashcardService {
    /** Kept in moderation_summary of the learner's set; private sets are never moderated, so it stays. */
    static final String MARKER = "LESSON_VOCAB:";
    private static final int TITLE_MAX = 100;

    private final FlashcardTextbookLinks textbookLinks;
    private final FlashcardSetRepository sets;
    private final FlashcardService flashcards;
    private final DictionaryService dictionary;

    @Transactional
    public Long studySet(Long lessonId, Long userId) {
        if (userId == null) throw new ApiException(ErrorCode.UNAUTHORIZED);
        Long generated = textbookLinks.forLesson(lessonId).stream()
                .filter(link -> !link.kanji() && link.cardCount() > 0)
                .map(FlashcardTextbookLinks.Link::setId).findFirst().orElse(null);
        if (generated != null) return generated;

        String marker = MARKER + lessonId;
        FlashcardSet own = sets.findFirstByOwnerIdAndModerationSummaryAndDeletedAtIsNullOrderByIdDesc(userId, marker);
        if (own != null) return own.getId();

        // Goes through the lesson API's own checks (draft, premium book) before reading its words.
        LessonContentResponse lesson = dictionary.getLessonContent(lessonId);
        List<CardInput> cards = cards(lesson.getVocabularies());
        if (cards.isEmpty()) throw new ApiException(ErrorCode.BAD_REQUEST, "Bài này chưa có từ vựng để tạo flashcard.");

        SetRequest request = new SetRequest();
        request.setTitle(title(lesson));
        request.setDescription("Từ vựng của bài, tự tạo khi bạn bấm Ôn tập bằng Flashcard.");
        request.setVisibility("PRIVATE");
        request.setCards(cards);
        Long id = flashcards.create(request, userId).getId();
        FlashcardSet created = sets.findById(id).orElseThrow();
        created.setModerationSummary(marker);
        sets.save(created);
        return id;
    }

    private static String title(LessonContentResponse lesson) {
        String name = StringUtils.hasText(lesson.getTitle()) ? lesson.getTitle().trim() : "Bài " + lesson.getId();
        String title = StringUtils.hasText(lesson.getTextbookTitle()) ? lesson.getTextbookTitle().trim() + " · " + name : name;
        return cut(title, TITLE_MAX);
    }

    static List<CardInput> cards(List<LessonVocabularyResponse> words) {
        List<CardInput> cards = new ArrayList<>();
        if (words == null) return cards;
        Set<String> seen = new HashSet<>();
        for (LessonVocabularyResponse word : words) {
            if (word == null || !StringUtils.hasText(word.getExpression()) || !StringUtils.hasText(word.getMeaning())) continue;
            String front = word.getExpression().trim();
            String reading = StringUtils.hasText(word.getReading()) ? word.getReading().trim() : null;
            if (!seen.add(front + '\u0000' + Objects.toString(reading, ""))) continue;
            CardInput card = new CardInput();
            card.setFront(cut(front, 500));
            card.setReading(reading == null || reading.equals(front) ? null : cut(reading, 255));
            card.setMeaning(cut(word.getMeaning().trim(), 500));
            card.setJlptLevel(word.getJlptLevel());
            card.setWordType(word.getWordType());
            card.setExampleJa(word.getExampleJa());
            card.setExampleVi(word.getExampleVi());
            card.setPosition(cards.size() + 1);
            cards.add(card);
        }
        return cards;
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
