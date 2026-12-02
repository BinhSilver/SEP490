package com.jlas.flashcard.service;

import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Hán Việt for cards made from a lesson's words: the word's own value from the dictionary first, otherwise the first
 * reading of each Kanji put together (時間 → THỜI GIAN), as tools/flashcard_textbook/han_viet.py composes it.
 * Words in kana, or with a Kanji that has no reading, get none.
 */
@Component
@RequiredArgsConstructor
public class LessonHanViet {
    private static final Pattern SPLIT = Pattern.compile("[,/;、，]");
    private static final char REPEAT = '々';

    private final VocabularyEntryRepository vocabularies;
    private final KanjiRepository kanji;

    /** Word-level values by vocabulary id, for the ids that have one. */
    public Map<Long, String> byVocabularyId(Collection<Long> ids) {
        Map<Long, String> values = new HashMap<>();
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) return values;
        for (VocabularyEntry entry : vocabularies.findAllById(wanted)) {
            if (StringUtils.hasText(entry.getHanViet())) values.put(entry.getId(), entry.getHanViet().trim());
        }
        return values;
    }

    /** Composes a value for each word; a word left out has a character without a known reading. */
    public Map<String, String> compose(Collection<String> words) {
        Set<String> chars = new LinkedHashSet<>();
        for (String word : words) chars.addAll(slots(word));
        Map<String, String> first = new HashMap<>();
        if (!chars.isEmpty()) {
            for (Kanji row : kanji.findByCharacterIn(new ArrayList<>(chars))) {
                String reading = firstReading(row.getHanViet());
                if (reading != null) first.put(row.getCharacter(), reading);
            }
        }
        Map<String, String> result = new HashMap<>();
        for (String word : words) {
            String value = compose(word, first);
            if (value != null) result.put(word, value);
        }
        return result;
    }

    static String compose(String word, Map<String, String> first) {
        List<String> slots = slots(word);
        if (slots.isEmpty()) return null;
        List<String> parts = new ArrayList<>();
        for (String slot : slots) {
            String reading = first.get(slot);
            if (reading == null) return null;
            parts.add(reading);
        }
        return String.join(" ", parts);
    }

    /** The Kanji of a word in order; 々 repeats the one before it (人々 → 人, 人). */
    static List<String> slots(String word) {
        List<String> slots = new ArrayList<>();
        if (word == null) return slots;
        word.codePoints().forEach(cp -> {
            if (cp == REPEAT) {
                if (!slots.isEmpty()) slots.add(slots.get(slots.size() - 1));
            } else if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) {
                slots.add(new String(Character.toChars(cp)));
            }
        });
        return slots;
    }

    static String firstReading(String value) {
        if (!StringUtils.hasText(value)) return null;
        for (String part : SPLIT.split(value)) {
            String reading = part.trim();
            if (!reading.isEmpty() && !reading.contains(" ")) return reading.toUpperCase(new Locale("vi"));
        }
        return null;
    }
}
