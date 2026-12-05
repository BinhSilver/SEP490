package com.jlas.flashcard.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.dto.LessonContentResponse;
import com.jlas.dictionary.dto.LessonVocabularyResponse;
import com.jlas.dictionary.service.DictionaryService;
import com.jlas.flashcard.dto.FlashcardDtos.CardInput;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.entity.FlashcardSet;
import com.jlas.flashcard.repository.FlashcardCardRepository;
import com.jlas.flashcard.repository.FlashcardSetRepository;
import com.jlas.flashcard.repository.FlashcardTextbookLinks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * "Ôn tập bằng Flashcard" on a lesson page: the set to study for that lesson.
 * A lesson with a generated textbook set uses it; any other lesson gets the learner's own private set,
 * built once from the lesson's vocabulary and found again next time by its marker. Cards get Hán Việt from
 * {@link LessonHanViet}; a set made earlier is brought up to date each time it is opened this way.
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
    private final FlashcardCardRepository cardRepository;
    private final LessonHanViet hanViet;

    @Transactional
    public Long studySet(Long lessonId, Long userId) {
        if (userId == null) throw new ApiException(ErrorCode.UNAUTHORIZED);
        Long generated = textbookLinks.forLesson(lessonId).stream()
                .filter(link -> !link.kanji() && link.cardCount() > 0)
                .map(FlashcardTextbookLinks.Link::setId).findFirst().orElse(null);
        if (generated != null) return generated;

        String marker = MARKER + lessonId;
        FlashcardSet own = sets.findFirstByOwnerIdAndModerationSummaryAndDeletedAtIsNullOrderByIdDesc(userId, marker);
        if (own != null) {
            fillHanViet(own.getId(), lessonId);
            return own.getId();
        }

        // Goes through the lesson API's own checks (draft, premium book) before reading its words.
        LessonContentResponse lesson = dictionary.getLessonContent(lessonId);
        List<CardInput> cards = cards(lesson.getVocabularies());
        addHanViet(lesson.getVocabularies(), cards);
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

    /** Word-level Hán Việt from the dictionary, otherwise composed from the Kanji. */
    private void addHanViet(List<LessonVocabularyResponse> words, List<CardInput> cards) {
        if (cards.isEmpty()) return;
        Map<String, String> fromWords = wordLevel(words);
        Map<String, String> composed = hanViet.compose(cards.stream().map(CardInput::getFront).toList());
        for (CardInput card : cards) {
            String value = fromWords.getOrDefault(card.getFront(), composed.get(card.getFront()));
            if (StringUtils.hasText(value)) card.setHanViet(cut(value, 255));
        }
    }

    /** The dictionary's own Hán Việt of each lesson word, by the word as written on the card. */
    private Map<String, String> wordLevel(List<LessonVocabularyResponse> words) {
        Map<String, String> result = new java.util.HashMap<>();
        if (words == null) return result;
        Map<Long, String> byId = hanViet.byVocabularyId(words.stream()
                .filter(Objects::nonNull).map(LessonVocabularyResponse::getId).toList());
        for (LessonVocabularyResponse word : words) {
            if (word == null || word.getExpression() == null) continue;
            String value = byId.get(word.getId());
            if (StringUtils.hasText(value)) result.putIfAbsent(word.getExpression().trim(), value);
        }
        return result;
    }

    /**
     * A set made earlier: cards with no Hán Việt get one, and a value this service composed from the Kanji is replaced
     * once the dictionary has the word's own (a learner's own edit is neither of those, so it stays).
     */
    private void fillHanViet(Long setId, Long lessonId) {
        List<FlashcardCard> cards = cardRepository.findBySetIdOrderByPositionAscIdAsc(setId).stream()
                .filter(card -> StringUtils.hasText(card.getFront())).toList();
        if (cards.isEmpty()) return;
        Map<String, String> fromWords;
        try {
            fromWords = wordLevel(dictionary.getLessonContent(lessonId).getVocabularies());
        } catch (ApiException e) {
            fromWords = Map.of(); // the lesson is no longer readable: composing still fills the gaps
        }
        Map<String, String> composed = hanViet.compose(cards.stream().map(FlashcardCard::getFront).toList());
        List<FlashcardCard> changed = new ArrayList<>();
        for (FlashcardCard card : cards) {
            String auto = composed.get(card.getFront());
            String target = fromWords.getOrDefault(card.getFront(), auto);
            String current = card.getHanViet();
            boolean replaceable = !StringUtils.hasText(current) || current.equals(auto);
            if (replaceable && StringUtils.hasText(target) && !target.equals(current)) {
                card.setHanViet(cut(target, 255));
                changed.add(card);
            }
        }
        if (!changed.isEmpty()) cardRepository.saveAll(changed);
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
