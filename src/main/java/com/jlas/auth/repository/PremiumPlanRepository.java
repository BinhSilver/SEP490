package com.jlas.auth.repository;

import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.enums.PlanTier;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Repository thao tác dữ liệu cho {@link PremiumPlan}.
 */
@Repository
public interface PremiumPlanRepository extends JpaRepository<PremiumPlan, Long> {
    List<PremiumPlan> findByTierAndIsActiveTrueOrderByDurationDaysAscPriceAsc(PlanTier tier);
}
