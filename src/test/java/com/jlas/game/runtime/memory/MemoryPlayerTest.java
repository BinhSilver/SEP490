package com.jlas.game.runtime.memory;

import com.jlas.game.runtime.PlayerSeat;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MemoryPlayerTest {
    @Test void tracksAccuracyStreakMovesAndPositiveDecisionTimes() {
        var player = new MemoryPlayer(new PlayerSeat(7L, "A", null, 1));
        assertThat(player.accuracyPercent()).isNull();
        assertThat(player.averageDecisionMs()).isNull();
        player.recordMove();
        player.recordMatch();
        player.recordMatch();
        player.recordMistake();
        player.recordMatch();
        player.recordDecision(0);
        player.recordDecision(-5);
        player.recordDecision(101);
        player.recordDecision(200);
        assertThat(player.getUserId()).isEqualTo(7L);
        assertThat(player.getMoves()).isEqualTo(1);
        assertThat(player.getPairsFound()).isEqualTo(3);
        assertThat(player.getMistakes()).isEqualTo(1);
        assertThat(player.getStreak()).isEqualTo(1);
        assertThat(player.getBestStreak()).isEqualTo(2);
        assertThat(player.accuracyPercent()).isEqualTo(75);
        assertThat(player.averageDecisionMs()).isEqualTo(150);
    }
}
