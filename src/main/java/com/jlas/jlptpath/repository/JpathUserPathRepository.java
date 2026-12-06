package com.jlas.jlptpath.repository;

import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.util.JpathPathLocks;
import com.jlas.jlptpath.util.JpathPathSelection;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** [JLAS-W0108] Learner paths. */
@Repository
public interface JpathUserPathRepository extends JpaRepository<JpathUserPath, Long> {

    boolean existsByUserIdAndStatus(Long userId, JpathPathStatus status);

    List<JpathUserPath> findByUserIdAndStatusIn(Long userId, java.util.Collection<JpathPathStatus> statuses);

    @Query("select p from JpathUserPath p where p.userId = :userId and p.status = :status order by p.id desc")
    List<JpathUserPath> findNewest(@Param("userId") Long userId, @Param("status") JpathPathStatus status,
            Pageable page);

    @Query("select p from JpathUserPath p where p.id = :id and p.userId = :userId and p.status = :status")
    Optional<JpathUserPath> findSelected(@Param("id") Long id, @Param("userId") Long userId,
            @Param("status") JpathPathStatus status);

    /** The dashboard's selected path, or the newest one for an older single-path link. */
    default Optional<JpathUserPath> findFirstByUserIdAndStatusOrderByIdDesc(Long userId, JpathPathStatus status) {
        Long selected = JpathPathSelection.current();
        return selected == null ? findNewest(userId, status, Pageable.ofSize(1)).stream().findFirst()
                : findSelected(selected, userId, status);
    }

    Optional<JpathUserPath> findFirstByUserIdAndStatusAndArchivedAtIsNullOrderByIdDesc(
            Long userId, JpathPathStatus status);

    /**
     * The user's ACTIVE path locked for writing (SELECT … FOR UPDATE) until the transaction ends; at most one exists
     * (uk_jpath_path_active). A locking read returns the latest committed row, not the transaction's snapshot.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from JpathUserPath p where p.id = :id and p.userId = :userId and p.status = :status")
    Optional<JpathUserPath> lockSelected(@Param("id") Long id, @Param("userId") Long userId,
            @Param("status") JpathPathStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from JpathUserPath p where p.userId = :userId and p.status = :status order by p.id desc")
    List<JpathUserPath> lockNewest(@Param("userId") Long userId, @Param("status") JpathPathStatus status,
            Pageable page);

    default Optional<JpathUserPath> findForUpdate(Long userId, JpathPathStatus status) {
        Long selected = JpathPathSelection.current();
        return selected == null ? lockNewest(userId, status, Pageable.ofSize(1)).stream().findFirst()
                : lockSelected(selected, userId, status);
    }

    /** {@link #findForUpdate} for the PAUSED path; marks the transaction as holding the path lock ({@link JpathPathLocks}). */
    default Optional<JpathUserPath> findPausedForUpdate(Long userId) {
        Optional<JpathUserPath> path = findForUpdate(userId, JpathPathStatus.PAUSED);
        path.ifPresent(p -> JpathPathLocks.markHeld());
        return path;
    }

    /** {@link #findForUpdate} for the ACTIVE path; marks the transaction as holding the path lock ({@link JpathPathLocks}). */
    default Optional<JpathUserPath> findActiveForUpdate(Long userId) {
        Optional<JpathUserPath> path = findForUpdate(userId, JpathPathStatus.ACTIVE);
        path.ifPresent(p -> JpathPathLocks.markHeld());
        return path;
    }

    /**
     * One page of ACTIVE paths with {@code id > afterId} in id order, for jobs that walk every learner (keyset paging:
     * pass the last id of the previous page, 0 to start).
     */
    @Query("""
            select p from JpathUserPath p
            where p.status = com.jlas.jlptpath.enums.JpathPathStatus.ACTIVE and p.id > :afterId
            order by p.id
            """)
    List<JpathUserPath> findActiveAfter(@Param("afterId") Long afterId, Pageable page);
}
