package com.jlas.learning.service.impl;

import com.jlas.learning.config.MockTestProperties;
import com.jlas.learning.dto.MockTestDestination;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConfiguredMockTestDestinationProviderTest {
    private static ConfiguredMockTestDestinationProvider provider(String url, String origins) {
        var properties = new MockTestProperties();
        properties.setDestinationUrl(url);
        properties.setApprovedOrigins(origins);
        return new ConfiguredMockTestDestinationProvider(properties);
    }

    @Test void bundledJlptLibraryGetsTheTargetLevelFilter() {
        var destination = provider(" /jlpt ", "").resolveDestination("N4");
        assertThat(destination.available()).isTrue();
        assertThat(destination.status()).isEqualTo(MockTestDestination.STATUS_AVAILABLE);
        assertThat(destination.url()).isEqualTo("/jlpt?level=N4");
        assertThat(provider("/jlpt", "").resolveDestination("BELOW_N5").url()).isEqualTo("/jlpt");
        assertThat(provider("/exam/start", "").resolveDestination("N4").url()).isEqualTo("/exam/start");
    }

    @Test void externalUrlMustBeHttpsOnApprovedHost() {
        var provider = provider("https://mock.partner.vn/test", "mock.partner.vn, other.vn");
        assertThat(provider.resolveDestination("N3").url()).isEqualTo("https://mock.partner.vn/test");
        assertThat(provider.isApprovedDestination("http://mock.partner.vn/test")).isFalse();
        assertThat(provider.isApprovedDestination("https://evil.vn/test")).isFalse();
        assertThat(provider.isApprovedDestination("//mock.partner.vn/test")).isFalse();
        assertThat(provider.isApprovedDestination("relative/path")).isFalse();
        assertThat(provider.isApprovedDestination("https://bad host")).isFalse();
    }

    @Test void missingOrUnapprovedDestinationIsBlocked() {
        for (String url : new String[] {null, " ", "https://evil.vn"}) {
            var destination = provider(url, "").resolveDestination("N5");
            assertThat(destination.available()).isFalse();
            assertThat(destination.status()).isEqualTo(MockTestDestination.STATUS_BLOCKED_INTEGRATION);
            assertThat(destination.targetLevel()).isEqualTo("N5");
        }
    }
}
