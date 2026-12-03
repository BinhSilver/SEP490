package com.jlas.game.runtime.neko;

import com.jlas.game.runtime.PlayerSeat;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class NekoPlayerTest {
    @Test void correctAnswersAwardComboBonusAndMistakeResetsCombo() {
        var player = new NekoPlayer(new PlayerSeat(7L, "A", null, 1), 2,
                Instant.parse("2026-01-01T00:01:00Z"));
        player.recordCorrect();
        player.recordCorrect();
        player.recordCorrect();
        assertThat(player.getScore()).isEqualTo(40);
        assertThat(player.getMaxCombo()).isEqualTo(3);
        player.recordWrong(null);
        player.recordWrong(null);
        player.recordWrong(null);
        assertThat(player.getLives()).isZero();
        assertThat(player.getCombo()).isZero();
        assertThat(player.getWrong()).isEqualTo(3);
        player.recordCorrect();
        assertThat(player.getScore()).isEqualTo(50);
        assertThat(player.getMaxCombo()).isEqualTo(3);
    }

    @Test void bonusAndFinishAreIdempotent() {
        var first = Instant.parse("2026-01-01T00:00:00Z");
        var player = new NekoPlayer(new PlayerSeat(7L, "A", null, 1), 3, first);
        assertThat(player.claimBonus("round-1")).isTrue();
        assertThat(player.claimBonus("round-1")).isFalse();
        player.advance();
        player.finish(NekoPlayer.FINISH_TIME, first);
        player.finish(NekoPlayer.FINISH_FORFEIT, first.plusSeconds(1));
        assertThat(player.getRoundIndex()).isEqualTo(1);
        assertThat(player.getFinishReason()).isEqualTo(NekoPlayer.FINISH_TIME);
        assertThat(player.getFinishedAt()).isEqualTo(first);
    }
}
