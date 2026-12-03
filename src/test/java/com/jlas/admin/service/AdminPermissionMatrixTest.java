package com.jlas.admin.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AdminPermissionMatrixTest {
    @Test void matrixHasOneCellPerRoleAndGroupMatchingSecurityRules() {
        var matrix = AdminPermissionMatrix.matrix();
        assertThat(matrix.cells()).hasSize(AdminPermissionMatrix.ROLES.size() * AdminPermissionMatrix.GROUPS.size());
        assertThat(matrix.cells()).filteredOn(c -> c.role().equals("LEARNER")).noneMatch(c -> c.allowed());
        assertThat(matrix.cells()).filteredOn(c -> c.role().equals("MODERATOR") && c.allowed())
                .extracting(c -> c.group()).containsExactly("MODERATION");
        assertThat(matrix.cells()).filteredOn(c -> c.role().equals("CONTENT_CREATOR") && c.allowed())
                .extracting(c -> c.group()).containsExactly("CONTENT");
        assertThat(matrix.cells()).filteredOn(c -> c.role().equals("ADMIN") && !c.allowed())
                .extracting(c -> c.group()).containsExactly("CONTENT");
        assertThat(AdminPermissionMatrix.GROUPS.getFirst().endpoint()).isEqualTo("/api/admin/moderation/reports");
    }
}
