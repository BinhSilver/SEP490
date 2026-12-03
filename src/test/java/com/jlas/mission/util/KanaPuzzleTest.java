package com.jlas.mission.util;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class KanaPuzzleTest {
    @Test void tokenizesCombinedKanaAndRejectsMalformedReadings() {
        assertThat(KanaPuzzle.tokenize("きょう")).containsExactly("きょ", "う");
        assertThat(KanaPuzzle.tokenize("ガッコウ")).containsExactly("ガ", "ッ", "コ", "ウ");
        assertThat(KanaPuzzle.tokenize("  かな  ")).containsExactly("か", "な");
        assertThat(KanaPuzzle.tokenize(null)).isEmpty();
        assertThat(KanaPuzzle.tokenize("ゃく")).isEmpty();
        assertThat(KanaPuzzle.tokenize("っか")).isEmpty();
        assertThat(KanaPuzzle.tokenize("漢字")).isEmpty();
        assertThat(KanaPuzzle.tokenize("か な")).isEmpty();
    }

    @Test void recognizesLessonFormsOnlyWhereApplicable() {
        assertThat(KanaPuzzle.isLessonForm("かしこまりました", false)).isTrue();
        assertThat(KanaPuzzle.isLessonForm("たら", false)).isFalse();
        assertThat(KanaPuzzle.isLessonForm("たら", true)).isTrue();
        assertThat(KanaPuzzle.isLessonForm("ことば", true)).isFalse();
        assertThat(KanaPuzzle.isLessonForm(null, true)).isFalse();
    }

    @Test void adjacencyIsOrthogonal() {
        var center = new KanaPuzzle.Cell(5, 1, 1, "か");
        assertThat(KanaPuzzle.adjacent(center, new KanaPuzzle.Cell(6, 1, 2, "な"))).isTrue();
        assertThat(KanaPuzzle.adjacent(center, new KanaPuzzle.Cell(10, 2, 2, "な"))).isFalse();
        assertThat(KanaPuzzle.adjacent(center, center)).isFalse();
    }
}
