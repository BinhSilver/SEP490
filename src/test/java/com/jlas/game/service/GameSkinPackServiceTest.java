package com.jlas.game.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.enums.GameType;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class GameSkinPackServiceTest {
    private final GameSkinPackService service = new GameSkinPackService("unused");
    @TempDir Path temp;

    @Test void requirePackAcceptsSavedPackForMatchingGameOnly() throws Exception {
        String id = "12345678-1234-1234-1234-123456789abc";
        Path directory = Files.createDirectories(temp.resolve(id));
        Files.writeString(directory.resolve("manifest.json"), "{}");
        Files.writeString(directory.resolve("game.txt"), GameType.NEKO_CATCH.name());
        var saved = new GameSkinPackService(temp.toString());
        String url = GameSkinPackService.PACK_URL_PREFIX + id + "/";
        assertThatCode(() -> saved.requirePack(url, GameType.NEKO_CATCH)).doesNotThrowAnyException();
        assertThatThrownBy(() -> saved.requirePack(url, GameType.AIR_DEFENSE))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test void rejectsUnsupportedGameAndOversizedOrMissingZipBeforeAnyFileWrite() {
        assertThatThrownBy(() -> service.upload(GameType.MEMORY_MATCH, new byte[] {1}))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> service.upload(GameType.NEKO_CATCH, null))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> service.upload(GameType.NEKO_CATCH, new byte[(int) GameSkinPackService.MAX_ZIP_BYTES + 1]))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test void requirePackRejectsMalformedPathBeforeReadingDisk() {
        assertThatThrownBy(() -> service.requirePack("/uploads/game-skins/packs/../", GameType.NEKO_CATCH))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
