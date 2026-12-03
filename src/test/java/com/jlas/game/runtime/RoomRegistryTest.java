package com.jlas.game.runtime;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RoomRegistryTest {
    private final RoomRegistry registry = new RoomRegistry(new GameProperties(
            new GameProperties.Arena(3, 25, 30, 1, 15000, null), null));

    @Test
    void codeLookupUserBindingAndRemovalStayConsistent() {
        GameRoom room = mock(GameRoom.class);
        when(room.getRoomId()).thenReturn("room-1");
        when(room.getCode()).thenReturn("001234");
        registry.register(room);
        registry.bindUser(7L, "room-1");
        assertThat(registry.findByCode(" 001-234 ")).contains(room);
        assertThat(registry.roomOf(7L)).contains(room);
        assertThat(registry.all()).containsExactly(room);
        assertThat(registry.newCode()).matches("[0-9]{6}").isNotEqualTo("001234");
        assertThat(RoomRegistry.normalizeCode(null)).isEmpty();
        assertThat(RoomRegistry.displayCode("001234")).isEqualTo("001234");
        registry.unbindUser(7L, "other-room");
        assertThat(registry.roomOf(7L)).contains(room);
        registry.remove(room);
        assertThat(registry.roomOf(7L)).isEmpty();
        assertThat(registry.findByCode("001234")).isEmpty();
    }

    @Test
    void capacityAndMissingRoomUseSpecificErrors() {
        GameRoom room = mock(GameRoom.class);
        when(room.getRoomId()).thenReturn("room-1");
        when(room.getCode()).thenReturn("001234");
        registry.register(room);
        assertThatThrownBy(() -> registry.register(mock(GameRoom.class)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> registry.require("missing"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
