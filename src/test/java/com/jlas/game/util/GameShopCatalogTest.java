package com.jlas.game.util;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.enums.GameType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameShopCatalogTest {
    @Test
    void itemsArePartitionedByGameAndHaveTierPrices() {
        assertThat(GameShopCatalog.items(GameType.NEKO_CATCH)).hasSize(7)
                .allSatisfy(item -> {
                    assertThat(item.gameType()).isEqualTo(GameType.NEKO_CATCH);
                    assertThat(item.price()).isEqualTo(item.tier().priceFor(item.starter()));
                });
        assertThat(GameShopCatalog.items(GameType.AIR_DEFENSE)).hasSize(5);
        assertThat(GameShopCatalog.items(GameType.MEMORY_MATCH)).isEmpty();
    }

    @Test
    void lookupAndStarterCoverPresentAndMissingItems() {
        assertThat(GameShopCatalog.find("cat-classic")).get()
                .extracting(GameShopCatalog.ShopItem::price).isEqualTo(0);
        assertThat(GameShopCatalog.require("cat-classic")).isEqualTo(GameShopCatalog.starter(GameType.NEKO_CATCH));
        assertThat(GameShopCatalog.starter(GameType.AIR_DEFENSE).code()).isEqualTo("plane-blue");
        assertThat(GameShopCatalog.starter(GameType.MEMORY_MATCH)).isNull();
        assertThat(GameShopCatalog.find("missing")).isEmpty();
        assertThatThrownBy(() -> GameShopCatalog.require("missing"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void shopNavigationContainsOnlyGamesWithItems() {
        assertThat(GameShopCatalog.SHOP_GAMES).containsExactly(GameType.NEKO_CATCH, GameType.AIR_DEFENSE);
        assertThat(GameShopCatalog.sectionTitle(GameType.NEKO_CATCH)).contains("trang");
        assertThat(GameShopCatalog.sectionTitle(GameType.AIR_DEFENSE)).isNotBlank();
    }
}
