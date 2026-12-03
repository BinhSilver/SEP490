package com.jlas.dictionary.kanjimap;

import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KanjiMapQuotaTest {
    private final PremiumAccess premium = mock(PremiumAccess.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-03T02:00:00Z"));
    private final KanjiMapQuota quota = new KanjiMapQuota(premium, new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    });

    private void advance(long seconds) { now.set(now.get().plusSeconds(seconds)); }

    @Test void visibleTimeIsChargedInCappedStepsAndHiddenTimeIsNot() {
        assertThat(quota.heartbeat(null, "1.1.1.1", true).remainingSeconds()).isEqualTo(600);
        advance(30);
        assertThat(quota.heartbeat(null, "1.1.1.1", false).remainingSeconds()).isEqualTo(570);
        advance(300);
        assertThat(quota.heartbeat(null, "1.1.1.1", true).remainingSeconds()).isEqualTo(570);
        advance(500);
        // a gap longer than a minute only counts as 60 seconds
        assertThat(quota.heartbeat(null, "1.1.1.1", true).remainingSeconds()).isEqualTo(510);
    }

    @Test void usersAndIpsHaveSeparateQuotasAndItResetsNextVietnamDay() {
        quota.heartbeat(7L, "1.1.1.1", true);
        advance(60);
        assertThat(quota.heartbeat(7L, "1.1.1.1", true).remainingSeconds()).isEqualTo(540);
        assertThat(quota.heartbeat(null, "1.1.1.1", true).remainingSeconds()).isEqualTo(600);
        advance(24 * 3600);
        assertThat(quota.heartbeat(7L, "1.1.1.1", true).remainingSeconds()).isEqualTo(600);
    }

    @Test void exhaustedQuotaRequiresPremiumButPremiumIsUnlimited() {
        quota.heartbeat(null, "2.2.2.2", true);
        for (int i = 0; i < 10; i++) { advance(60); quota.heartbeat(null, "2.2.2.2", true); }
        assertThatThrownBy(() -> quota.requireAvailable(null, "2.2.2.2")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.KANJI_MAP_PREMIUM_REQUIRED));
        when(premium.isActive(7L)).thenReturn(true);
        assertThat(quota.heartbeat(7L, "2.2.2.2", true).unlimited()).isTrue();
        quota.requireAvailable(7L, "2.2.2.2");
    }
}
