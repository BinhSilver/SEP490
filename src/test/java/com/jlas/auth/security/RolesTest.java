package com.jlas.auth.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RolesTest {
    @Test void canonicalMapsLegacyNamesAndDefaultsToLearner() {
        assertThat(Roles.canonical(null)).isEqualTo(Roles.LEARNER);
        assertThat(Roles.canonical("  ")).isEqualTo(Roles.LEARNER);
        assertThat(Roles.canonical(" super_admin ")).isEqualTo(Roles.ADMIN);
        assertThat(Roles.canonical("CONTENT_ADMIN")).isEqualTo(Roles.CONTENT_CREATOR);
        assertThat(Roles.canonical("moderator")).isEqualTo(Roles.MODERATOR);
        assertThat(Roles.canonical("Unknown")).isEqualTo("UNKNOWN");
    }
}
