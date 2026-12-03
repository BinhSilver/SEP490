package com.jlas.game.runtime;

import com.jlas.game.dto.GameDtos.ArenaEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ArenaEventHubTest {
    @Mock ApplicationEventPublisher publisher;
    @Mock GameScheduler scheduler;

    @Test void firstSubscriptionPublishesPresenceOnlyOnceAcrossMultipleTabs() {
        var hub = new ArenaEventHub(publisher, scheduler);
        var first = hub.subscribe(7L);
        var second = hub.subscribe(7L);
        assertThat(hub.isOnline(7L)).isTrue();
        assertThat(hub.onlineCount()).isEqualTo(1);
        verify(publisher).publishEvent(new ArenaPresenceEvent(7L, true));
        hub.send(7L, ArenaEvent.of("NOTICE", null, null, "message"));
        first.complete();
        second.complete();
    }
}
