package com.jlas.admin.service;

import com.jlas.admin.dto.AdminPlanRequest;
import com.jlas.admin.repository.AdminUserRepository;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.repository.PremiumPlanRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminPlanServiceTest {
    @Mock PremiumPlanRepository plans;
    @Mock AdminUserRepository users;
    @Mock AdminAuditService audit;
    AdminPlanService service;
    PremiumPlan monthly;
    PremiumPlan free;

    @BeforeEach void setUp() {
        service = new AdminPlanService(plans, users, audit);
        monthly = PremiumPlan.builder().id(2L).name("Monthly").description("30 ngày").price(new BigDecimal("99000"))
                .durationDays(30).isActive(true).build();
        free = PremiumPlan.builder().id(1L).name("FREE").price(BigDecimal.ZERO).durationDays(36500).isActive(true).build();
        when(plans.findAll()).thenReturn(List.of(free, monthly));
        when(users.countRunningByPlan(any())).thenReturn(List.<Object[]>of(new Object[] {2L, 5L}));
    }

    private static AdminPlanRequest request(String name, String price, int days) {
        var request = new AdminPlanRequest();
        ReflectionTestUtils.setField(request, "name", name);
        ReflectionTestUtils.setField(request, "description", "30 ngày");
        ReflectionTestUtils.setField(request, "price", new BigDecimal(price));
        ReflectionTestUtils.setField(request, "durationDays", days);
        ReflectionTestUtils.setField(request, "reason", "Điều chỉnh giá");
        return request;
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void listCountsRunningSubscribersPerPlan() {
        when(plans.findAll(any(Sort.class))).thenReturn(List.of(free, monthly));
        var list = service.list();
        assertThat(list).extracting(v -> v.activeSubscribers()).containsExactly(0L, 5L);
        assertThat(list.get(0).free()).isTrue();
    }

    @Test void createRejectsDuplicateOrFreeNameCaseInsensitively() {
        assertCode(ErrorCode.CONFLICT, () -> service.create(9L, request("monthly", "1", 30)));
        assertCode(ErrorCode.CONFLICT, () -> service.create(9L, request("Free", "1", 30)));
        verify(audit, org.mockito.Mockito.times(2)).recordRejected(eq(9L), eq("PREMIUM_PLAN_CREATE"), eq("PREMIUM_PLAN"),
                isNull(), eq("Điều chỉnh giá"), anyMap());
        verify(plans, never()).save(any());
    }

    @Test void createSavesActivePlanAndAudits() {
        when(plans.save(any())).thenAnswer(inv -> {
            PremiumPlan plan = inv.getArgument(0);
            plan.setId(3L);
            return plan;
        });
        var view = service.create(9L, request("Yearly", "990000", 365));
        assertThat(view.id()).isEqualTo(3L);
        assertThat(view.active()).isTrue();
        verify(users).lockAdminRole();
        verify(audit).record(eq(9L), eq("PREMIUM_PLAN_CREATE"), eq("PREMIUM_PLAN"), eq("3"), eq("Điều chỉnh giá"),
                eq("SUCCESS"), anyMap());
    }

    @Test void updateRejectsFreePlanUnknownPlanAndNoOpChange() {
        when(plans.findById(1L)).thenReturn(Optional.of(free));
        when(plans.findById(2L)).thenReturn(Optional.of(monthly));
        when(plans.findById(99L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.CONFLICT, () -> service.update(9L, 1L, request("Free+", "1", 1)));
        assertCode(ErrorCode.NOT_FOUND, () -> service.update(9L, 99L, request("X plan", "1", 1)));
        // 99000.00 equals the stored 99000 after stripping trailing zeros, so nothing changed
        assertCode(ErrorCode.BAD_REQUEST, () -> service.update(9L, 2L, request("Monthly", "99000.00", 30)));
    }

    @Test void updateAuditsBeforeAndAfterSnapshots() {
        when(plans.findById(2L)).thenReturn(Optional.of(monthly));
        var view = service.update(9L, 2L, request("Monthly", "79000", 30));
        assertThat(view.price()).isEqualByComparingTo("79000");
        assertThat(view.activeSubscribers()).isEqualTo(5L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit).record(eq(9L), eq("PREMIUM_PLAN_UPDATE"), eq("PREMIUM_PLAN"), eq("2"), any(), eq("SUCCESS"),
                details.capture());
        assertThat(details.getValue().get("before").toString()).contains("price=99000");
        assertThat(details.getValue().get("after").toString()).contains("price=79000");
    }

    @Test void setActiveTogglesOnlyWhenStateChanges() {
        when(plans.findById(2L)).thenReturn(Optional.of(monthly));
        assertCode(ErrorCode.CONFLICT, () -> service.setActive(9L, 2L, true, "Mở bán lại"));
        var view = service.setActive(9L, 2L, false, "Ngừng bán");
        assertThat(view.active()).isFalse();
        verify(audit).record(eq(9L), eq("PREMIUM_PLAN_DEACTIVATE"), eq("PREMIUM_PLAN"), eq("2"), eq("Ngừng bán"),
                eq("SUCCESS"), anyMap());
    }
}
