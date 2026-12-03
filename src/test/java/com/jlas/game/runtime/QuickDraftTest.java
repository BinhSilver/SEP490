package com.jlas.game.runtime;

import com.jlas.game.dto.GameDtos.DeckPairView;
import com.jlas.game.dto.GameDtos.GameOptions;
import com.jlas.game.dto.GameDtos.GameSettings;
import com.jlas.game.enums.DeckField;
import com.jlas.game.enums.GameType;
import java.time.Instant;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class QuickDraftTest {
    @Test void chooserCanPassOnlyOnceAndTimeoutAppliesRecommendedChoice() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var options = new GameOptions(null, 60, null, null, null, null, null, null);
        var settings = new GameSettings(1L, "Deck", DeckField.KANJI, DeckField.MEANING, options);
        var draft = new QuickDraft(GameType.NEKO_CATCH, 7L, 8L,
                List.of(new DeckPairView(DeckField.KANJI, DeckField.MEANING, 30, 30)),
                settings, now);
        var random = new Random(1);
        assertThat(draft.choose(7L, "fields", "KANJI>MEANING", now, random)).isNotNull();
        draft.onTimer(now, random);
        assertThat(draft.phase()).isEqualTo(QuickDraft.Phase.TOSS);
        draft.onTimer(now, random);
        assertThat(draft.phase()).isEqualTo(QuickDraft.Phase.CHOOSE);
        long chooser = draft.current().chooser();
        long other = chooser == 7L ? 8L : 7L;
        assertThat(draft.choose(other, "fields", "KANJI>MEANING", now, random)).isNotNull();
        assertThat(draft.pass(chooser, "fields", now)).isNull();
        assertThat(draft.pass(other, "fields", now)).isNotNull();
        draft.onTimer(now, random);
        assertThat(draft.steps().get(0).timedOut()).isTrue();
        assertThat(draft.steps().get(0).chosenValue()).isEqualTo("KANJI>MEANING");
        assertThat(draft.phase()).isEqualTo(QuickDraft.Phase.TOSS);
    }
}
