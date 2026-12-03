package com.jlas.game.runtime;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import com.jlas.game.enums.GameType;
import com.jlas.game.runtime.memory.MemorySession;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class GameSessionRegistryTest {
    private final GameSessionRegistry registry = new GameSessionRegistry(new GameProperties(null,
            new GameProperties.Memory(900, 20, 1)));

    @Test
    void registrationLookupOwnershipAndCapacity() {
        MemorySession session = mock(MemorySession.class);
        when(session.getSessionId()).thenReturn("s1");
        when(session.getGameType()).thenReturn(GameType.MEMORY_MATCH);
        when(session.isParticipant(7L)).thenReturn(true);
        registry.register(session);

        assertThat(registry.find("s1")).contains(session);
        assertThat(registry.find(null)).isEmpty();
        assertThat(registry.require("s1", MemorySession.class, 7L)).isSameAs(session);
        assertThat(registry.all(MemorySession.class)).containsExactly(session);
        assertThat(registry.of(GameType.MEMORY_MATCH)).containsExactly(session);
        assertThatThrownBy(() -> registry.require("s1", MemorySession.class, 8L))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatThrownBy(() -> registry.register(mock(MemorySession.class)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
        registry.remove(session);
        assertThatThrownBy(() -> registry.require("s1"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
