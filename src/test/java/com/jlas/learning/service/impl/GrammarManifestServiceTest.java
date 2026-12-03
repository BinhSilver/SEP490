package com.jlas.learning.service.impl;

import com.jlas.dictionary.entity.ContentItem;
import com.jlas.dictionary.entity.GrammarPoint;
import com.jlas.dictionary.entity.Lesson;
import com.jlas.dictionary.entity.Textbook;
import com.jlas.dictionary.entity.Unit;
import com.jlas.dictionary.repository.ContentItemRepository;
import com.jlas.learning.dto.GrammarManifest;
import com.jlas.learning.repository.LearningGrammarPointRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GrammarManifestServiceTest {
    private final LearningGrammarPointRepository points = mock(LearningGrammarPointRepository.class);
    private final ContentItemRepository items = mock(ContentItemRepository.class);
    private final GrammarManifestService service = new GrammarManifestService(points, items);

    private static GrammarPoint point(String lessonStatus, String bookStatus, String pattern, String meaning) {
        var book = Textbook.builder().id(1L).status(bookStatus).jlptLevel("N5").build();
        var lesson = Lesson.builder().id(3L).status(lessonStatus).unit(Unit.builder().id(2L).textbook(book).build()).build();
        return GrammarPoint.builder().id(9L).lesson(lesson).pattern(pattern).meaning(meaning).build();
    }

    private String blockReason(GrammarPoint point) {
        when(points.findWithLesson(9L)).thenReturn(Optional.ofNullable(point));
        var manifest = service.resolve(9L);
        assertThat(manifest.ready()).isFalse();
        assertThat(manifest.readiness()).isEqualTo(GrammarManifest.BLOCKED_CONTENT);
        return manifest.blockReason();
    }

    @Test void blocksMissingUnpublishedOrIncompletePoints() {
        assertThat(service.resolve(null).blockReason()).contains("Không có mẫu");
        assertThat(service.resolve(0L).ready()).isFalse();
        assertThat(blockReason(null)).contains("không tồn tại");
        assertThat(blockReason(point("DRAFT", "PUBLISHED", "～は", "là"))).contains("Bài nguồn");
        assertThat(blockReason(point("PUBLISHED", "DRAFT", "～は", "là"))).contains("Sách nguồn");
        assertThat(blockReason(point("PUBLISHED", "PUBLISHED", " ", "là"))).contains("thiếu pattern");
        assertThat(blockReason(point("PUBLISHED", "PUBLISHED", "～は", null))).contains("thiếu pattern");
    }

    @Test void readyManifestCarriesExamplesAndVersionFromItemIds() {
        when(points.findWithLesson(9L)).thenReturn(Optional.of(point("PUBLISHED", "PUBLISHED", "～は～です", "A là B")));
        when(items.findGrammarExamples(9L, 3L)).thenReturn(List.of(
                ContentItem.builder().id(31L).title("Ví dụ 1").content("わたしは がくせいです").translatedText("Tôi là sinh viên").orderIndex(1).build(),
                ContentItem.builder().id(32L).content("これは ほんです").orderIndex(2).build()));
        var manifest = service.resolve(9L);
        assertThat(manifest.ready()).isTrue();
        assertThat(manifest.level()).isEqualTo("N5");
        assertThat(manifest.unitId()).isEqualTo(2L);
        assertThat(manifest.curriculumVersion()).isEqualTo("gp:9:lesson:3:items:31,32");
        assertThat(manifest.examples()).extracting(GrammarManifest.ExampleBlock::contentItemId).containsExactly(31L, 32L);
    }
}
