package com.jlas.kaiwa.repository;

import com.jlas.kaiwa.dto.ScenarioCatalogItem;
import com.jlas.kaiwa.model.Scenario;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Scenario rows carry large flow/learning JSON. MySQL sorts whole rows, so an ORDER BY over them fails with
 * "Out of sort memory" once one row (plus a fetched parent) exceeds sort_buffer_size; order these lists in Java.
 */
public interface ScenarioRepository extends JpaRepository<Scenario, Long> {
    @Query("""
        SELECT new com.jlas.kaiwa.dto.ScenarioCatalogItem(s.id, s.category.id, s.slug, s.title, s.jlptLevel)
        FROM Scenario s WHERE s.category.id IN :categoryIds AND s.active = true AND s.parentScenario IS NULL
        ORDER BY s.id
        """)
    List<ScenarioCatalogItem> findCatalogRoots(@Param("categoryIds") Collection<Long> categoryIds);

    @Query("""
        SELECT s FROM Scenario s
        LEFT JOIN FETCH s.aiRole
        WHERE s.category.id = :categoryId AND s.active = true AND s.parentScenario IS NULL
        """)
    List<Scenario> findActiveRootsInCategory(@Param("categoryId") Long categoryId);

    default List<Scenario> findByCategoryIdAndActiveTrueOrderByIdAsc(Long categoryId) {
        return findActiveRootsInCategory(categoryId).stream()
                .sorted(Comparator.comparing(Scenario::getId))
                .toList();
    }

    @Query("""
        SELECT s FROM Scenario s
        JOIN FETCH s.category
        LEFT JOIN FETCH s.aiRole
        LEFT JOIN FETCH s.userRole
        LEFT JOIN FETCH s.promptTemplate
        LEFT JOIN FETCH s.parentScenario parent
        WHERE s.id = :id AND s.active = true AND (parent IS NULL OR parent.active = true)
        """)
    Optional<Scenario> findActiveDetail(@Param("id") Long id);

    long countByCategoryIdAndActiveTrueAndParentScenarioIsNull(Long categoryId);

    @Query("""
        SELECT s FROM Scenario s
        LEFT JOIN FETCH s.parentScenario parent
        WHERE s.active = true AND (s.id = :rootId OR parent.id = :rootId)
          AND (parent IS NULL OR parent.active = true)
        """)
    List<Scenario> findActiveCasesUnordered(@Param("rootId") Long rootId);

    /** The root case first, then its variants by ID. */
    default List<Scenario> findActiveCases(Long rootId) {
        return findActiveCasesUnordered(rootId).stream()
                .sorted(Comparator.comparing((Scenario s) -> !s.getId().equals(rootId)).thenComparing(Scenario::getId))
                .toList();
    }

    @Query("""
        SELECT s FROM Scenario s
        LEFT JOIN FETCH s.parentScenario parent
        WHERE s.active = true AND (s.id IN :rootIds OR parent.id IN :rootIds)
          AND (parent IS NULL OR parent.active = true)
        """)
    List<Scenario> findActiveCasesUnorderedIn(@Param("rootIds") Collection<Long> rootIds);

    /** {@link #findActiveCases} for several roots at once, keyed by root. */
    default Map<Long, List<Scenario>> findActiveCasesByRoot(Collection<Long> rootIds) {
        Map<Long, List<Scenario>> byRoot = new HashMap<>();
        if (rootIds.isEmpty()) return byRoot;
        for (Scenario scenario : findActiveCasesUnorderedIn(rootIds)) {
            if (rootIds.contains(scenario.getId())) {
                byRoot.computeIfAbsent(scenario.getId(), id -> new ArrayList<>()).add(scenario);
            }
            Scenario parent = scenario.getParentScenario();
            if (parent != null && rootIds.contains(parent.getId())) {
                byRoot.computeIfAbsent(parent.getId(), id -> new ArrayList<>()).add(scenario);
            }
        }
        byRoot.forEach((root, cases) -> cases.sort(
                Comparator.comparing((Scenario s) -> !s.getId().equals(root)).thenComparing(Scenario::getId)));
        return byRoot;
    }

    Optional<Scenario> findBySlug(String slug);
}
