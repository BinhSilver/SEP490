package com.jlas.game.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarFrameCatalogTest {
    @Test
    void seedsHaveStableIdentityDisplayOrderAndSupportedThemes() {
        var frames = AvatarFrameCatalog.seeds();

        assertThat(frames).extracting(AvatarFrameCatalog.Frame::id)
                .containsExactly(3001L, 3002L, 3003L, 3004L);
        assertThat(frames).extracting(AvatarFrameCatalog.Frame::sortOrder)
                .containsExactly(1, 2, 3, 4);
        assertThat(frames).allSatisfy(frame -> {
            assertThat(frame.active()).isTrue();
            assertThat(frame.deleted()).isFalse();
            assertThat(frame.price()).isEqualTo(400);
            assertThat(AvatarFrameCatalog.THEMES).containsKey(frame.theme());
            assertThat(frame.nameStyle()).isEqualTo(frame.theme());
            assertThat(frame.image()).startsWith("/images/avatar-frames/");
        });
    }
}
