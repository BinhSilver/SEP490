package com.jlas.auth.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class JwtUtilTest {
    private static final String SECRET = "a sufficiently long test secret";

    @Test void roundTrip() {
        String email = "user@example.com";
        String token = JwtUtil.generateToken(email, SECRET, 60);
        assertThat(token.split("\\.")).hasSize(3);
        assertThat(JwtUtil.extractEmail(token, SECRET)).isEqualTo(email);
        assertThat(JwtUtil.isTokenValid(token, SECRET)).isTrue();
    }

    @Test void rejectsExpiredAndTamperedTokens() {
        String expired = JwtUtil.generateToken("user@example.com", SECRET, -1);
        assertThat(JwtUtil.isTokenValid(expired, SECRET)).isFalse();
        assertThatThrownBy(() -> JwtUtil.extractEmail(expired, SECRET)).isInstanceOf(IllegalArgumentException.class);
        String valid = JwtUtil.generateToken("user@example.com", SECRET, 60);
        String tampered = valid.substring(0, valid.length() - 1) + (valid.endsWith("A") ? "B" : "A");
        assertThat(JwtUtil.isTokenValid(tampered, SECRET)).isFalse();
        assertThat(JwtUtil.isTokenValid(valid, "another secret")).isFalse();
        assertThat(JwtUtil.isTokenValid(null, SECRET)).isFalse();
        assertThat(JwtUtil.isTokenValid(valid, null)).isFalse();
        assertThat(JwtUtil.isTokenValid("garbage", SECRET)).isFalse();
    }
}
