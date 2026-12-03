package com.jlas.dictionary.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.repository.GrammarPointRepository;
import com.jlas.jlptpath.entity.JpathGrammar;
import com.jlas.jlptpath.enums.JpathContentStatus;
import com.jlas.jlptpath.repository.JpathExampleRepository;
import com.jlas.jlptpath.repository.JpathGrammarRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GrammarDictionaryServiceTest {
    private final JpathGrammarRepository grammars = mock(JpathGrammarRepository.class);
    private final GrammarDictionaryService service = new GrammarDictionaryService(grammars, mock(JpathExampleRepository.class),
            mock(GrammarPointRepository.class), new ObjectMapper());

    private static JpathGrammar grammar(String code, String pattern, String level, String meaning, JpathContentStatus status) {
        return JpathGrammar.builder().code(code).pattern(pattern).level(level).meaningVi(meaning + "\nchi tiết")
                .status(status).sortOrder(0).patternVariantsJson("[\"" + pattern + "です\"]").build();
    }

    @Test void blankQuerySkipsTheDatabase() {
        assertThat(service.search(" ～ ", 0, 10).getContent()).isEmpty();
        verify(grammars, never()).findDictionaryCandidates(anyString());
    }

    @Test void resultsAreRankedThenOrderedByLevelEasiestFirstAndPaged() {
        when(grammars.findDictionaryCandidates("%に%つ%い%て%")).thenReturn(List.of(
                grammar("G3", "～について", "N3", "về", JpathContentStatus.REVIEWED),
                grammar("G4", "～について", "N4", "về (N4)", JpathContentStatus.HOLD),
                grammar("G9", "につき", "N2", "vì", JpathContentStatus.REVIEWED)));
        var page = service.search("について", 0, 1);
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getContent()).singleElement().satisfies(s -> {
            assertThat(s.code()).isEqualTo("G4");
            assertThat(s.meaningVi()).isEqualTo("về (N4)");
            assertThat(s.unreviewed()).isTrue();
        });
        assertThat(service.search("について", 1, 1).getContent()).extracting(s -> s.code()).containsExactly("G3");
    }

    @Test void draftOrReportHiddenGrammarHasNoDetailPage() {
        when(grammars.findById("G1")).thenReturn(Optional.of(grammar("G1", "～て", "N5", "và", JpathContentStatus.DRAFT)));
        var hidden = grammar("G2", "～て", "N5", "và", JpathContentStatus.REVIEWED);
        hidden.setReportHidden(true);
        when(grammars.findById("G2")).thenReturn(Optional.of(hidden));
        for (String code : new String[] {"G1", "G2", "G0"}) {
            assertThatThrownBy(() -> service.detail(code)).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        }
    }
}
