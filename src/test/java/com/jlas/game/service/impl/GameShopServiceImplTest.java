package com.jlas.game.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.config.GameProperties;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.SkinTier;
import com.jlas.game.repository.GameShopJdbcRepository;
import com.jlas.game.runtime.ArenaRateLimiter;
import com.jlas.game.service.GameSkinCatalogService;
import com.jlas.game.util.GameShopCatalog.ShopItem;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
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
class GameShopServiceImplTest {
    @Mock GameShopJdbcRepository shop;
    @Mock UserCreditService credits;
    @Mock ArenaRateLimiter rateLimiter;
    @Mock GameSkinCatalogService catalog;
    GameShopServiceImpl service;

    private final ShopItem starter = new ShopItem(1L, "cat-start", GameType.NEKO_CATCH,
            "Starter", "", SkinTier.COMMON, "/arena/starter.png", true);
    private final ShopItem paid = new ShopItem(2L, "cat-paid", GameType.NEKO_CATCH,
            "Paid", "", SkinTier.RARE, "/arena/paid.png", false);

    @BeforeEach void setUp() {
        var rate = new GameProperties.RateLimit(40, 60, 15, 30, 120, 180);
        var props = new GameProperties(new GameProperties.Arena(3, 25, 30, 5000, 15000, rate),
                new GameProperties.Memory(900, 20, 5000));
        service = new GameShopServiceImpl(shop, credits, rateLimiter, props, catalog);
    }

    @Test void firstPurchaseSpendsAndEquipsButRepeatPurchaseDoesNotSpendAgain() {
        when(catalog.require("cat-paid")).thenReturn(paid);
        when(catalog.starter(GameType.NEKO_CATCH)).thenReturn(starter);
        when(catalog.all()).thenReturn(List.of(starter, paid));
        when(shop.ownedCodes(7L)).thenReturn(Set.of("cat-paid"));
        when(shop.owns(7L, "cat-paid")).thenReturn(false, true);
        service.buy(7L, "cat-paid");
        service.buy(7L, "cat-paid");
        verify(credits).spend(7L, paid.price(), CreditReason.GAME_ITEM_PURCHASE,
                "GAME_ITEM", 2L, "Mua Paid");
        verify(shop).addOwned(7L, "cat-paid", paid.price());
        verify(shop, times(2)).equip(7L, GameType.NEKO_CATCH, "cat-paid");
    }

    @Test void cannotBuyStarterOrEquipUnownedSkin() {
        when(catalog.require("cat-start")).thenReturn(starter);
        assertThatThrownBy(() -> service.buy(7L, "cat-start"))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        when(catalog.require("cat-paid")).thenReturn(paid);
        assertThatThrownBy(() -> service.equip(7L, "cat-paid"))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        verify(shop, never()).equip(anyLong(), any(), anyString());
    }

    @Test void invalidSavedEquipmentFallsBackToStarter() {
        when(catalog.starter(GameType.NEKO_CATCH)).thenReturn(starter);
        when(shop.equipped(7L, GameType.NEKO_CATCH)).thenReturn(Optional.of("cat-paid"));
        when(catalog.find("cat-paid")).thenReturn(Optional.of(paid));
        assertThat(service.equippedCode(7L, GameType.NEKO_CATCH)).isEqualTo("cat-start");
    }
}
