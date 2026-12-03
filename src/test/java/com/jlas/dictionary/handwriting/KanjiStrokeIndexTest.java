package com.jlas.dictionary.handwriting;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.repository.KanjiRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ResourceLoader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KanjiStrokeIndexTest {
    private static final String SVG = "<path id=\"kvg:04e00-s1\" d=\"M10,50 L90,50\"/>";
    private final KanjiRepository kanji = mock(KanjiRepository.class);
    private final ResourceLoader loader = mock(ResourceLoader.class);
    private final KanjiStrokeIndex index = new KanjiStrokeIndex(kanji, loader);

    private static Kanji k(String character, String uri) {
        return Kanji.builder().character(character).strokeSvgUri(uri).jlptLevel("N5").build();
    }

    private void file(String location, String content) {
        when(loader.getResource(location)).thenReturn(new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test void buildsIndexFromKanjiVgAndExtraFoldersAndCachesIt() {
        when(kanji.findAll()).thenReturn(List.of(k("一", "/assets/kanjivg/kanji/04e00.svg"),
                k("𠀋", "/assets/stroke-order-extra/2000b.svg"), k("無", null)));
        file("classpath:/static/assets/kanjivg/kanji/04e00.svg", SVG);
        file("classpath:/static/assets/stroke-order-extra/2000b.svg", SVG);
        var refs = index.refs();
        assertThat(refs).extracting(StrokeMatcher.Ref::character).containsExactly("一", "𠀋");
        assertThat(index.refs()).isSameAs(refs);
        verify(kanji, times(1)).findAll();
    }

    @Test void pathTraversalUriIsSkippedWithoutReadingFiles() {
        when(kanji.findAll()).thenReturn(List.of(k("一", "/assets/kanjivg/kanji/04e00.svg"),
                k("二", "/assets/kanjivg/kanji/../../secret.svg")));
        file("classpath:/static/assets/kanjivg/kanji/04e00.svg", SVG);
        assertThat(index.refs()).hasSize(1);
        verify(loader, never()).getResource("classpath:/static/assets/kanjivg/kanji/secret.svg");
    }

    @Test void missingMoreThanHalfOfTheFilesFailsWithoutCaching() {
        when(kanji.findAll()).thenReturn(List.of(k("一", "/a/04e00.svg"), k("二", "/a/04e8c.svg"), k("三", "/a/04e09.svg")));
        file("classpath:/static/assets/kanjivg/kanji/04e00.svg", SVG);
        when(loader.getResource("classpath:/static/assets/kanjivg/kanji/04e8c.svg")).thenReturn(new ByteArrayResource(new byte[0]));
        when(loader.getResource("classpath:/static/assets/kanjivg/kanji/04e09.svg")).thenReturn(new ByteArrayResource(new byte[0]));
        assertThatThrownBy(index::refs).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        assertThatThrownBy(index::refs).isInstanceOf(ApiException.class);
        verify(kanji, times(2)).findAll();
    }

    @Test void warmUpSwallowsFailures() {
        when(kanji.findAll()).thenReturn(List.of());
        index.warmUp();
        verify(loader, never()).getResource(anyString());
    }
}
