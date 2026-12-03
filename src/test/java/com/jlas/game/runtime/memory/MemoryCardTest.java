package com.jlas.game.runtime.memory;

import com.jlas.game.enums.DeckField;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MemoryCardTest {
    @Test void contentVisibilityFollowsCardState() {
        var card = new MemoryCard("instance", 3, 4, DeckField.MEANING, "hello");
        assertThat(card.isContentVisible()).isFalse();
        card.setState(MemoryCard.TEMP_REVEALED);
        assertThat(card.isContentVisible()).isTrue();
        card.setState(MemoryCard.MATCHED);
        card.setMatchedByUserId(7L);
        assertThat(card.isContentVisible()).isTrue();
        assertThat(card.getMatchedByUserId()).isEqualTo(7L);
        assertThat(card.getPairId()).isEqualTo(3);
    }
}
