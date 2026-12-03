package com.jlas.flashcard.service;

import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class LessonHanVietTest {
    private final VocabularyEntryRepository vocabularies = mock(VocabularyEntryRepository.class);
    private final KanjiRepository kanji = mock(KanjiRepository.class);
    private final LessonHanViet service = new LessonHanViet(vocabularies, kanji);

    @Test
    void wordValuesTrimAndIgnoreMissingIdsOrBlankReadings() {
        VocabularyEntry first = mock(VocabularyEntry.class);
        when(first.getId()).thenReturn(1L);
        when(first.getHanViet()).thenReturn(" THỜI ");
        VocabularyEntry blank = mock(VocabularyEntry.class);
        when(blank.getHanViet()).thenReturn(" ");
        when(vocabularies.findAllById(List.of(1L, 2L))).thenReturn(List.of(first, blank));
        assertThat(service.byVocabularyId(java.util.Arrays.asList(1L, null, 2L, 1L)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(1L, "THỜI"));
        assertThat(service.byVocabularyId(List.of())).isEmpty();
        verify(vocabularies, times(1)).findAllById(any());
    }

    @Test
    void composesOrderedKanjiReadingsAndSkipsUnknownCharacters() {
        Kanji person = mock(Kanji.class);
        when(person.getCharacter()).thenReturn("人");
        when(person.getHanViet()).thenReturn("NHÂN / NGƯỜI");
        Kanji day = mock(Kanji.class);
        when(day.getCharacter()).thenReturn("日");
        when(day.getHanViet()).thenReturn("NHẬT");
        when(kanji.findByCharacterIn(any())).thenReturn(List.of(person, day));
        assertThat(service.compose(List.of("日本", "人々", "ひと", "人日")))
                .containsEntry("人々", "NHÂN NHÂN")
                .containsEntry("人日", "NHÂN NHẬT")
                .doesNotContainKeys("日本", "ひと");
    }

    @Test
    void firstReadingRejectsPhrasesAndSlotsRepeatPreviousHan() {
        assertThat(LessonHanViet.firstReading("  ")).isNull();
        assertThat(LessonHanViet.firstReading("MỘT HAI / NHẤT")).isEqualTo("NHẤT");
        assertThat(LessonHanViet.slots("時々に")).containsExactly("時", "時");
        assertThat(LessonHanViet.slots("かな")).isEmpty();
    }
}
