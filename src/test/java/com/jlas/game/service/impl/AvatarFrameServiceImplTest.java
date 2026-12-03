package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import com.jlas.game.repository.AvatarFrameJdbcRepository;
import com.jlas.game.repository.AvatarFrameJdbcRepository.Style;
import com.jlas.game.repository.GameShopJdbcRepository;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.service.AvatarFrameCatalogService;
import com.jlas.game.util.AvatarFrameCatalog.Frame;
import com.jlas.moderation.credit.service.UserCreditService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AvatarFrameServiceImplTest {
    @Mock AvatarFrameJdbcRepository frames;
    @Mock GameShopJdbcRepository shop;
    @Mock UserCreditService credits;
    @Mock ArenaRateLimiter limiter;
    @Mock AvatarFrameCatalogService catalog;
    AvatarFrameServiceImpl service;

    private final Frame frame = new Frame(3, "frame-cosmic", "Cosmic", "", 400,
            "/images/avatar-frames/cosmic.webp", "cosmic", "cosmic", "Cosmic", null, 1, true, false);

    @BeforeEach void setUp() {
        var rate = new GameProperties.RateLimit(40, 60, 15, 30, 120, 180);
        var props = new GameProperties(new GameProperties.Arena(3, 25, 30, 5000, 15000, rate),
                new GameProperties.Memory(900, 20, 5000));
        service = new AvatarFrameServiceImpl(frames, shop, credits, limiter, props, catalog);
    }

    @Test void buyingAlreadyOwnedFrameEquipsWithoutChargingAgain() {
        when(catalog.require("frame-cosmic")).thenReturn(frame);
        when(frames.owns(7L, "frame-cosmic")).thenReturn(true);
        when(frames.ownedCodes(7L)).thenReturn(Set.of("frame-cosmic"));
        when(frames.style(7L)).thenReturn(new Style("frame-cosmic", "cosmic"));
        when(catalog.find("frame-cosmic")).thenReturn(Optional.of(frame));
        when(catalog.unlocking("cosmic")).thenReturn(List.of(frame));
        when(catalog.all()).thenReturn(List.of(frame));
        var view = service.buy(7L, "frame-cosmic");
        assertThat(view.frameCode()).isEqualTo("frame-cosmic");
        verify(frames).saveStyle(7L, "frame-cosmic", "cosmic");
        verify(credits, never()).spend(any(), anyInt(), any(), any(), any(), any());
        verify(frames, never()).addOwned(anyLong(), anyString(), anyInt());
    }

    @Test void equipRequiresOwnershipAndKnownNameStyle() {
        when(catalog.require("frame-cosmic")).thenReturn(frame);
        assertThatThrownBy(() -> service.equip(7L, "frame-cosmic", null))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        assertThatThrownBy(() -> service.equip(7L, null, "missing"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        verify(frames, never()).saveStyle(anyLong(), any(), any());
    }

    @Test void invalidSavedStyleIsRemovedFromReadView() {
        when(frames.style(7L)).thenReturn(new Style("frame-cosmic", "cosmic"));
        when(frames.ownedCodes(7L)).thenReturn(Set.of());
        when(catalog.find("frame-cosmic")).thenReturn(Optional.of(frame));
        assertThat(service.style(7L)).isEqualTo(new Style(null, null));
    }
}
