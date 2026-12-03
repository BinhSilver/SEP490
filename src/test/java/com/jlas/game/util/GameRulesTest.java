package com.jlas.game.util;

import com.jlas.common.exception.ApiException;
import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class GameRulesTest {
    @Test void normalizesDefaultsAndSoloVersusClocks() {
        assertThat(GameRules.puzzleLevel(null)).isEqualTo("N5");
        assertThat(GameRules.puzzleLevel(" n1 ")).isEqualTo("N1");
        assertThat(GameRules.normalize(GameType.NEKO_CATCH, PlayMode.SOLO, null).difficulty()).isEqualTo("NORMAL");
        assertThat(GameRules.normalize(GameType.MEMORY_MATCH, PlayMode.VERSUS, null).boardSize()).isEqualTo(20);
        assertThat(GameRules.normalize(GameType.AIR_DEFENSE, PlayMode.SOLO, null).durationSeconds()).isZero();
        assertThat(GameRules.normalize(GameType.AIR_DEFENSE, PlayMode.VERSUS, null).durationSeconds()).isEqualTo(180);
        assertThat(GameRules.normalize(GameType.SPHINX_RIDDLE, PlayMode.SOLO, null).durationSeconds()).isZero();
        assertThat(GameRules.normalize(GameType.SPHINX_RIDDLE, PlayMode.VERSUS, null).durationSeconds()).isNull();
        assertThat(GameRules.minWords(GameType.MEMORY_MATCH, GameRules.normalize(GameType.MEMORY_MATCH, PlayMode.SOLO, null))).isEqualTo(10);
    }

    @Test void rejectsOutOfRangeOptionsAndSameDeckFields() {
        assertThatThrownBy(() -> GameRules.puzzleLevel("N0")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> GameRules.validateFields(null, DeckField.MEANING)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> GameRules.validateFields(DeckField.KANJI, DeckField.KANJI)).isInstanceOf(ApiException.class);
        assertThatCode(() -> GameRules.validateFields(DeckField.KANJI, DeckField.HIRAGANA)).doesNotThrowAnyException();
        var bad = new GameOptions("IMPOSSIBLE", null, null, null, null, null, null, null);
        assertThatThrownBy(() -> GameRules.normalize(GameType.NEKO_CATCH, PlayMode.SOLO, bad)).isInstanceOf(ApiException.class);
        var tooShort = new GameOptions(null, 19, null, null, null, null, null, null);
        assertThatThrownBy(() -> GameRules.normalize(GameType.SPHINX_RIDDLE, PlayMode.SOLO, tooShort)).isInstanceOf(ApiException.class);
    }
}
