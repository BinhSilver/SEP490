package com.jlas.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleTokenServiceTest {
    @Test void unconfiguredClientIdMeansServiceUnavailable() {
        assertThatThrownBy(() -> new GoogleTokenService(" ").verify("token"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test void malformedTokenIsUnauthorizedWithoutCallingGoogle() {
        assertThatThrownBy(() -> new GoogleTokenService("client-id").verify("not-a-jwt"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }
}
