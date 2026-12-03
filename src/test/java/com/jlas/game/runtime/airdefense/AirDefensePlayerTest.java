package com.jlas.game.runtime.airdefense;

import com.jlas.game.runtime.PlayerSeat;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AirDefensePlayerTest {
    @Test void reportsCapHpKeepBestComboAndResetMilestonesOnlyWhenComboFalls() {
        var player = new AirDefensePlayer(new PlayerSeat(7L, "A", null, 1));
        assertThat(player.getUserId()).isEqualTo(7L);
        assertThat(player.markKilled("word-1")).isTrue();
        assertThat(player.markKilled("word-1")).isFalse();
        player.verifiedKill();
        player.rejectedKill();
        player.applyReport(120, 110, 30, 3, 4, 2, 1);
        assertThat(player.getHp()).isEqualTo(110);
        assertThat(player.getScore()).isEqualTo(30);
        assertThat(player.getBestCombo()).isEqualTo(4);
        assertThat(player.getVerifiedKills()).isEqualTo(1);
        assertThat(player.getRejectedKills()).isEqualTo(1);
        assertThat(player.getWrongInputs()).isEqualTo(1);
        assertThat(player.getWave()).isEqualTo(2);
        assertThat(player.useMilestone(3)).isTrue();
        player.applyReport(80, 110, 40, 3, 2, 3, 2);
        assertThat(player.useMilestone(3)).isFalse();
        player.applyReport(70, 110, 50, 0, 2, 3, 3);
        assertThat(player.useMilestone(3)).isTrue();
        assertThat(player.getBestCombo()).isEqualTo(4);
    }

    @Test void finishIsIdempotent() {
        var player = new AirDefensePlayer(new PlayerSeat(7L, "A", null, 1));
        var first = Instant.parse("2026-01-01T00:00:00Z");
        player.finish(first, false);
        player.finish(first.plusSeconds(1), true);
        assertThat(player.isFinished()).isTrue();
        assertThat(player.isAlive()).isFalse();
        assertThat(player.getFinishedAt()).isEqualTo(first);
    }
}
