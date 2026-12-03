package com.jlas.game.runtime;

import com.jlas.game.enums.GameType;
import com.jlas.game.enums.RoomVisibility;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class GameRoomTest {
    @Test void reusesFreedSlotAndOrdersPlayersBySeat() {
        var now = Instant.parse("2026-01-01T00:00:00Z");
        var room = new GameRoom("r", "C", GameType.NEKO_CATCH, RoomVisibility.PUBLIC, 7L,
                null, now, false);
        var second = new RoomPlayer(8L, "B", null, 1, now);
        var first = new RoomPlayer(7L, "A", null, 0, now);
        room.playersByUserId().put(8L, second);
        room.playersByUserId().put(7L, first);
        assertThat(room.isFull()).isTrue();
        assertThat(room.freeSlot()).isEqualTo(-1);
        assertThat(room.orderedPlayers()).containsExactly(first, second);
        assertThat(room.memberIds()).containsExactly(8L, 7L);
        room.playersByUserId().remove(7L);
        assertThat(room.freeSlot()).isZero();
        room.touch(now.plusSeconds(1));
        assertThat(room.getVersion()).isEqualTo(1);
        assertThat(room.getLastActivityAt()).isEqualTo(now.plusSeconds(1));
    }
}
