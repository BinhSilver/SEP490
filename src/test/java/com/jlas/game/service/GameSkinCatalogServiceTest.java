package com.jlas.game.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.enums.GameType;
import com.jlas.game.enums.SkinTier;
import com.jlas.game.repository.GameSkinRepository;
import com.jlas.game.util.GameShopCatalog.ShopItem;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GameSkinCatalogServiceTest {
    @Mock GameSkinRepository repository;
    @Mock GameSkinPackService packs;
    GameSkinCatalogService service;

    @BeforeEach void setUp() { service = new GameSkinCatalogService(repository, packs); }

    private ShopItem starter() {
        return new ShopItem(1, "cat-classic", GameType.NEKO_CATCH, "Starter", "", SkinTier.COMMON,
                "/arena/starter.png", true);
    }

    @Test void rejectsUnsafeImageAndChangingExistingIdentity() {
        var input = new GameSkinCatalogService.SkinInput("cat-new", GameType.NEKO_CATCH, "New", "", 0,
                "/arena/../unsafe.png", "cat-classic", true);
        assertThatThrownBy(() -> service.create(input)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        when(repository.find("cat-classic")).thenReturn(Optional.of(starter()));
        var changed = new GameSkinCatalogService.SkinInput("cat-other", GameType.NEKO_CATCH, "New", "", 0,
                "/arena/safe.png", "cat-classic", true);
        assertThatThrownBy(() -> service.update("cat-classic", changed)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test void starterCannotBeDisabledOrDeleted() {
        when(repository.find("cat-classic")).thenReturn(Optional.of(starter()));
        var inactive = new GameSkinCatalogService.SkinInput("cat-classic", GameType.NEKO_CATCH, "Starter", "", 0,
                "/arena/starter.png", "cat-classic", false);
        assertThatThrownBy(() -> service.update("cat-classic", inactive)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        assertThatThrownBy(() -> service.delete("cat-classic")).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        verify(repository, never()).delete(anyString());
    }

    @Test void switchingStarterPassesOldAndNewCodesToRepository() {
        var old = starter();
        var next = new ShopItem(2, "cat-cowboy", GameType.NEKO_CATCH, "Cowboy", "", SkinTier.COMMON,
                "/arena/cowboy.png", false);
        when(repository.find("cat-cowboy")).thenReturn(Optional.of(next));
        when(repository.all()).thenReturn(List.of(old, next));
        service.setStarter("cat-cowboy");
        verify(repository).setStarter(GameType.NEKO_CATCH, "cat-classic", "cat-cowboy");
    }
}
