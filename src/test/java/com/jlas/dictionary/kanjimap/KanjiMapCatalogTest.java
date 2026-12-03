package com.jlas.dictionary.kanjimap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jlas.dictionary.repository.KanjiMapCatalogRepository;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KanjiMapCatalogTest {
    @Test void containsOnlyKanjiNodesAndHandsOutDefensiveCopies() throws Exception {
        var repository = mock(KanjiMapCatalogRepository.class);
        var graph = (ObjectNode) new ObjectMapper().readTree(
                "{\"nodes\":[{\"character\":\"日\",\"isKanji\":true},{\"character\":\"⺅\",\"isKanji\":false}]}");
        when(repository.loadGraph()).thenReturn(graph);
        var catalog = new KanjiMapCatalog(repository);
        assertThat(catalog.contains("日")).isTrue();
        assertThat(catalog.contains("⺅")).isFalse();
        catalog.graph().putArray("nodes");
        assertThat(catalog.graph().path("nodes")).hasSize(2);
    }
}
