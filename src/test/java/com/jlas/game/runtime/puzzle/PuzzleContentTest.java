package com.jlas.game.runtime.puzzle;

import com.jlas.game.enums.GameType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;

class PuzzleContentTest {
    @Test void packagedContentExposesOnlyRequestedJlptLevel() throws Exception {
        var content = new PuzzleContent(new ObjectMapper());
        for (var game : new GameType[] { GameType.SPHINX_RIDDLE, GameType.PICTURE_REBUS, GameType.DRAW_GUESS }) {
            var n5 = content.forLevel(game, "N5");
            assertThat(n5).isNotEmpty();
            assertThat(n5).allSatisfy(entry -> {
                assertThat(entry.jlpt()).isEqualTo("N5");
                assertThat(entry.accepted()).contains(entry.answer(), entry.reading());
            });
            assertThat(content.forLevel(game, "UNKNOWN")).isEmpty();
        }
    }
}
