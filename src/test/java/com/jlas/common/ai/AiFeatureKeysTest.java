package com.jlas.common.ai;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AiFeatureKeysTest {
    @AfterEach void reset() { new AiFeatureKeys().setEnvironment(null); }

    @Test void featureUsesItsOwnKeyWhenConfiguredElseTheSharedKey() {
        new AiFeatureKeys().setEnvironment(new MockEnvironment()
                .withProperty("openrouter.feature-keys.flashcard-han-viet", " sk-own "));
        assertThat(AiFeatureKeys.lookup(AiFeature.FLASHCARD_HAN_VIET)).isEqualTo(" sk-own ");
        assertThat(AiFeature.FLASHCARD_HAN_VIET.apiKey("sk-shared")).isEqualTo("sk-own");
        assertThat(AiFeature.MODERATION_IMAGE.apiKey(" sk-shared ")).isEqualTo("sk-shared");
        assertThat(AiFeature.MODERATION_IMAGE.apiKey(null)).isEmpty();
    }

    @Test void withoutEnvironmentThereIsNoFeatureKey() {
        assertThat(AiFeatureKeys.lookup(AiFeature.FLASHCARD_HAN_VIET)).isNull();
        assertThat(AiFeature.FLASHCARD_HAN_VIET.configKey()).isEqualTo("flashcard-han-viet");
    }
}
