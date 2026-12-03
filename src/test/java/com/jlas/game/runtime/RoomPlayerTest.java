package com.jlas.game.runtime;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class RoomPlayerTest {
    @Test void retainsAppearanceWhenSeatChangesAndTracksReadiness() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var seat = new PlayerSeat(7L, "A", "/avatar.png", 0, "frame-cosmic", "cosmic");
        var player = new RoomPlayer(seat, 1, now);
        assertThat(player.toSeat()).isEqualTo(new PlayerSeat(7L, "A", "/avatar.png", 1,
                "frame-cosmic", "cosmic"));
        assertThat(player.isReady()).isFalse();
        player.setReady(true);
        assertThat(player.isReady()).isTrue();
    }
}
