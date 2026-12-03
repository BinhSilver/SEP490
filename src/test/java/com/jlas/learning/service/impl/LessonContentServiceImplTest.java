package com.jlas.learning.service.impl;

import com.jlas.dictionary.entity.ContentItem;
import com.jlas.dictionary.entity.GrammarPoint;
import com.jlas.dictionary.entity.Lesson;
import com.jlas.dictionary.entity.LessonSection;
import com.jlas.learning.repository.LearningCatalogRepository;
import com.jlas.learning.repository.LearningLessonContentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LessonContentServiceImplTest {
    private final LearningCatalogRepository catalog = mock(LearningCatalogRepository.class);
    private final LearningLessonContentRepository content = mock(LearningLessonContentRepository.class);
    private final LessonContentServiceImpl service = new LessonContentServiceImpl(catalog, content);

    @Test void invalidOrUnpublishedLessonHasNoContent() {
        assertThat(service.findPublished(null)).isEmpty();
        assertThat(service.findPublished(0L)).isEmpty();
        when(catalog.findPublishedLessonDetail(5L)).thenReturn(Optional.empty());
        assertThat(service.findPublished(5L)).isEmpty();
        verify(content, never()).findSections(anyLong());
    }

    @Test void groupsItemsUnderTheirSectionsAndListsGrammar() {
        when(catalog.findPublishedLessonDetail(5L)).thenReturn(Optional.of(Lesson.builder().id(5L).build()));
        var vocab = LessonSection.builder().id(1L).sectionType("VOCABULARY").title("Từ vựng").orderIndex(1).build();
        var empty = LessonSection.builder().id(2L).sectionType("NOTE").title("Ghi chú").orderIndex(2).build();
        when(content.findSections(5L)).thenReturn(List.of(vocab, empty));
        when(content.findContentItems(5L)).thenReturn(List.of(
                ContentItem.builder().id(11L).section(vocab).contentType("WORD").content("ねこ").translatedText("mèo").build(),
                ContentItem.builder().id(12L).section(vocab).contentType("WORD").content("いぬ").build()));
        when(content.findGrammarPoints(5L)).thenReturn(List.of(GrammarPoint.builder().id(7L).pattern("～です").meaning("là").build()));
        var response = service.findPublished(5L).orElseThrow();
        assertThat(response.sections()).hasSize(2);
        assertThat(response.sections().get(0).items()).extracting(i -> i.id()).containsExactly(11L, 12L);
        assertThat(response.sections().get(1).items()).isEmpty();
        assertThat(response.grammarPoints()).singleElement().satisfies(g -> assertThat(g.pattern()).isEqualTo("～です"));
    }
}
