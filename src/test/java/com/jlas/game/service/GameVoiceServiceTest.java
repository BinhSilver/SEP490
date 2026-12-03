package com.jlas.game.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameVoiceProperties;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.runtime.GameSessionRegistry;
import com.jlas.game.runtime.GameRoom;
import com.jlas.game.runtime.RoomPlayer;
import com.jlas.game.runtime.RoomRegistry;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.RoomVisibility;
import io.livekit.server.RoomServiceClient;
import java.time.Instant;
import java.util.List;
import livekit.LivekitModels;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import retrofit2.Call;
import retrofit2.Response;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameVoiceServiceTest {
    @Mock RoomRegistry rooms;
    @Mock GameSessionRegistry sessions;
    @Mock ArenaRateLimiter limiter;
    @Mock RoomServiceClient liveKit;

    @Test void validMemberReceivesRoomScopedToken() throws Exception {
        var props = new GameVoiceProperties(true, "wss://voice.example.com", "key",
                "secret-secret-secret-secret-secret-123456", "https://allowed.example.com", false, 60, 10);
        var room = new GameRoom("room", "C", GameType.NEKO_CATCH, RoomVisibility.PRIVATE, 7L,
                null, Instant.parse("2026-01-01T00:00:00Z"), false);
        room.playersByUserId().put(7L, new RoomPlayer(7L, "A", null, 0, room.getCreatedAt()));
        when(rooms.require("room")).thenReturn(room);
        @SuppressWarnings("unchecked") Call<List<LivekitModels.Room>> listed = mock(Call.class);
        @SuppressWarnings("unchecked") Call<LivekitModels.Room> created = mock(Call.class);
        when(liveKit.listRooms(List.of("arena:room"))).thenReturn(listed);
        when(listed.execute()).thenReturn(Response.success(List.of()));
        when(liveKit.createRoom("arena:room", 60, 2)).thenReturn(created);
        when(created.execute()).thenReturn(Response.success(LivekitModels.Room.getDefaultInstance()));
        var service = new GameVoiceService(props, rooms, sessions, limiter, liveKit);
        try {
            var credentials = service.join(7L, "room", null, "https://allowed.example.com");
            assertThat(credentials.serverUrl()).isEqualTo("wss://voice.example.com");
            assertThat(credentials.participantToken().split("\\.")).hasSize(3);
            verify(limiter).check(7L, "voice-token", 10);
            verify(rooms, atLeast(2)).require("room");
        } finally {
            service.stopCleanup();
        }
    }

    @Test void disabledVoiceRejectsTokenWithoutContactingCollaborators() {
        var props = new GameVoiceProperties(false, "", "", "", "", false, 60, 10);
        var service = new GameVoiceService(props, rooms, sessions, limiter, null);
        try {
            assertThat(service.status().enabled()).isFalse();
            assertThatThrownBy(() -> service.join(7L, "room", null, "https://example.com"))
                    .isInstanceOfSatisfying(ApiException.class,
                            ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
            verifyNoInteractions(rooms, sessions, limiter);
        } finally {
            service.stopCleanup();
        }
    }

    @Test void invalidOriginIsRejectedBeforeRoomOrLiveKitAccess() {
        var props = new GameVoiceProperties(true, "wss://voice.example.com", "key", "secret",
                "https://allowed.example.com", false, 60, 10);
        var service = new GameVoiceService(props, rooms, sessions, limiter, liveKit);
        try {
            assertThat(service.status().enabled()).isTrue();
            assertThatThrownBy(() -> service.join(7L, "room", null, "https://other.example.com"))
                    .isInstanceOfSatisfying(ApiException.class,
                            ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
            verifyNoInteractions(rooms, sessions, limiter, liveKit);
        } finally {
            service.stopCleanup();
        }
    }
}
