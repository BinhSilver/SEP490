package com.jlas.dictionary.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.entity.KanjiReading;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.KanjiReadingRepository;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyKanjiRepository;
import com.jlas.jlptpath.util.JpathStrokeSvgIndex;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DictionaryKanjiPrintServiceTest {
    private final KanjiRepository kanjis = mock(KanjiRepository.class);
    private final KanjiReadingRepository readings = mock(KanjiReadingRepository.class);
    private final VocabularyKanjiRepository vocabulary = mock(VocabularyKanjiRepository.class);
    private final JpathStrokeSvgIndex svg = mock(JpathStrokeSvgIndex.class);
    private final DictionaryKanjiPrintService service = new DictionaryKanjiPrintService(kanjis, readings, vocabulary, svg);

    private static VocabularyEntry word(String expression, String meaning, String status, String scope) {
        return VocabularyEntry.builder().expression(expression).reading("r").meaning(meaning)
                .dictionaryStatus(status).usageScope(scope).build();
    }

    @Test void rejectsNonKanjiInput() {
        for (String bad : new String[] {null, "", "日本", "あ", "A"}) {
            assertThatThrownBy(() -> service.sheet(bad)).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        when(kanjis.findByCharacter("龘")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.sheet("龘")).isInstanceOf(ApiException.class);
    }

    @Test void sheetHasThreeKanjiRowsAndUpToThreeVietnameseVocabRows() {
        when(kanjis.findByCharacter("日")).thenReturn(Optional.of(Kanji.builder().id(1L).character("日").hanViet("nhật")
                .meaningVi("ngày").strokeCount((byte) 4).strokeSvgUri("/db/065e5.svg").build()));
        when(readings.findByKanji_IdOrderByReadingTypeAscReadingTextAsc(1L)).thenReturn(List.of(
                KanjiReading.builder().readingType("KUN").readingText("ひ").build(),
                KanjiReading.builder().readingType("ON").readingText("ニチ").build(),
                KanjiReading.builder().readingType("NANORI").readingText("か").build()));
        when(svg.exists(anyInt())).thenReturn(false);
        when(vocabulary.findPrintableVocabularyByKanjiCharacter(eq("日"), any())).thenReturn(List.of(
                word("日", "ngày", "PUBLISHED", "GENERAL"),
                word("日本", "Nhật Bản", "PUBLISHED", "GENERAL"),
                word("日本", "Nhật Bản (lặp)", "PUBLISHED", "GENERAL"),
                word("毎日", "day only", "PUBLISHED", "GENERAL"),
                word("今日", "hôm nay; ngày hôm nay", "PUBLISHED", "GENERAL"),
                word("日曜日", "chủ nhật", "DRAFT", "GENERAL"),
                word("休日", "ngày nghỉ", "PUBLISHED", "TEXTBOOK"),
                word("日記", "nhật ký", "PUBLISHED", "GENERAL"),
                word("祝日", "ngày lễ", "PUBLISHED", "GENERAL")));
        var sheet = service.sheet("日");
        assertThat(sheet.title()).isEqualTo("Luyện viết 日");
        var rows = sheet.pages().stream().flatMap(List::stream).toList();
        assertThat(rows).hasSize(6);
        var kanjiRow = rows.get(0);
        assertThat(kanjiRow.reading()).isEqualTo("ニチ・ひ");
        assertThat(kanjiRow.hanViet()).isEqualTo("NHẬT");
        assertThat(kanjiRow.strokeSvgUrl()).isEqualTo("/db/065e5.svg");
        assertThat(rows.subList(3, 6)).extracting(r -> r.text()).containsExactly("日本", "今日", "日記");
        assertThat(rows.get(4).meaning()).isEqualTo("hôm nay");
    }
}
