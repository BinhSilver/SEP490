package com.jlas.game.service.impl;

import com.jlas.game.dto.GameDtos.ResultSummary;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.PlayMode;
import com.jlas.game.runtime.ArenaEventHub;
import com.jlas.game.runtime.GameSession;
import com.jlas.game.runtime.GameSessionFinishedEvent;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameSessionLifecycleTest {
    @Mock ArenaEventHub hub;
    @Mock GameMatchRecorder recorder;
    @Mock ApplicationEventPublisher publisher;
    @Mock GameSession session;

    @Test void completionRecordsOfflinePlayersAndPublishesEvenWhenPersistenceFails() {
        when(session.userIds()).thenReturn(List.of(7L, 8L));
        when(session.isOnline(7L)).thenReturn(false);
        when(session.isOnline(8L)).thenReturn(true);
        when(session.getMatchId()).thenReturn(3L);
        when(session.getSessionId()).thenReturn("s");
        when(session.getRoomId()).thenReturn("r");
        doThrow(new IllegalStateException("storage unavailable")).when(recorder)
                .finish(eq(3L), any(), eq(false), eq(Set.of(8L)), eq(Set.of(7L)));
        var summary = new ResultSummary("s", GameType.MEMORY_MATCH, PlayMode.VERSUS, 7L,
                false, List.of(), 1L);
        new GameSessionLifecycle(hub, recorder, publisher).completed(session, summary, "detail", Set.of(8L));
        verify(hub).send(eq(List.of(7L, 8L)), argThat(event -> event.type().equals("SESSION_FINISHED")));
        var captured = ArgumentCaptor.forClass(GameSessionFinishedEvent.class);
        verify(publisher).publishEvent(captured.capture());
        assertThat(captured.getValue().summary()).isSameAs(summary);
        assertThat(captured.getValue().roomId()).isEqualTo("r");
    }

    @Test void abortMarksMatchAndPublishesNullResult() {
        when(session.userIds()).thenReturn(List.of(7L));
        when(session.getMatchId()).thenReturn(3L);
        when(session.getSessionId()).thenReturn("s");
        new GameSessionLifecycle(hub, recorder, publisher).aborted(session);
        verify(recorder).finish(3L, null, true, Set.of(), Set.of());
        verify(publisher).publishEvent(new GameSessionFinishedEvent("s", null, null));
    }
}
