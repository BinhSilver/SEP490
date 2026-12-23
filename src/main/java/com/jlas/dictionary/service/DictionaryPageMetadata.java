package com.jlas.dictionary.service;

import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import com.jlas.dictionary.service.impl.GrammarDictionaryService;
import com.jlas.dictionary.util.DictionaryUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Only public entries can supply indexable titles. Free-text searches still work in the browser. */
@Service
@RequiredArgsConstructor
public class DictionaryPageMetadata {
    private final VocabularyEntryRepository words;
    private final KanjiRepository kanji;
    private final GrammarDictionaryService grammar;

    public record Page(String heading, String title, String description, String canonicalPath) {}

    public Page resolve(String tab, String heading, String description, String query, String grammarCode) {
        String home = tab.equals("word") ? "/search" : "/search/" + tab;
        if (grammarCode == null && query == null) {
            return new Page(heading, heading + " - KotsuKotsu", description, home);
        }
        Page search = new Page(heading, heading + " - KotsuKotsu", description, null);
        if (grammarCode != null) {
            return grammar.findSummary(grammarCode)
                    .filter(item -> item.code().equals(grammarCode) && item.pattern() != null && !item.pattern().isBlank())
                    .map(DictionaryPageMetadata::grammarPage).orElse(search);
        }
        if (query.isBlank() || query.codePointCount(0, query.length()) > 64) return search;
        Optional<String> match = switch (tab) {
            case "word" -> words.findFirstByNormalizedExpressionAndDictionaryStatus(
                    DictionaryUtil.normalizeReading(query), "PUBLISHED").map(VocabularyEntry::getExpression);
            case "kanji" -> query.codePointCount(0, query.length()) == 1 && DictionaryUtil.containsKanji(query)
                    ? kanji.findByCharacter(query).map(Kanji::getCharacter) : Optional.empty();
            default -> Optional.empty();
        };
        // A prefix, reading or collation match is not the entry's own URL.
        return match.filter(query::equals).map(term -> {
            String label = term + " – " + heading;
            return new Page(label, label + " - KotsuKotsu", term + " – " + description,
                    "/search/" + tab + "/" + UriUtils.encodePathSegment(term, StandardCharsets.UTF_8));
        }).orElse(search);
    }

    private static Page grammarPage(GrammarDictionaryService.Summary item) {
        String heading = "Ngữ pháp " + item.pattern()
                + (item.level() == null || item.level().isBlank() ? "" : " (" + item.level() + ")");
        String label = heading + (item.meaningVi() == null || item.meaningVi().isBlank() ? "" : " – " + item.meaningVi());
        return new Page(heading, label + " – Cấu trúc và ví dụ | KotsuKotsu",
                label + ". Xem cấu trúc, cách dùng và ví dụ tiếng Nhật có bản dịch tiếng Việt.",
                "/search/grammar_details/" + UriUtils.encodePathSegment(item.code(), StandardCharsets.UTF_8));
    }
}
