package com.jlas.cpath;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CpathPathFactsTest {
    @Test void situationCountIsTheNumberOfOrderedSituations() {
        var service = mock(CpathService.class);
        Map<String, Object> path = Map.of("goal", "TRAVEL");
        when(service.orderedSituations(path)).thenReturn(List.of(Map.of(), Map.of(), Map.of()));
        assertThat(new CpathPathFacts(service).situationCount(path)).isEqualTo(3);
    }
}
