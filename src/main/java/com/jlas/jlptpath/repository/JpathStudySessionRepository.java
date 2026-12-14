package com.jlas.jlptpath.repository;

import java.util.List;
import java.util.Optional;
import com.jlas.jlptpath.entity.JpathStudySession;
import com.jlas.jlptpath.util.JpathPathSelection;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** [JLAS-W0108] Study sessions. */
@Repository
public interface JpathStudySessionRepository extends JpaRepository<JpathStudySession, Long> {

    /**
     * Restart: bulk-deletes every study session of the learner and returns the row count (managed entities are not
     * detached).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from JpathStudySession s where s.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from JpathStudySession s where s.userId = :userId and s.planId in "
            + "(select p.id from JpathDailyPlan p where p.pathId = :pathId)")
    int deleteByUserAndPath(@Param("userId") Long userId, @Param("pathId") Long pathId);

    /** The session {@code id} when it belongs to {@code userId} (plan decision 43: never looked up without the owner). */
    @Query("select s from JpathStudySession s where s.id = :id and s.userId = :userId "
            + "and (:pathId is null or s.planId is null or s.planId in (select p.id from JpathDailyPlan p where p.pathId = :pathId))")
    Optional<JpathStudySession> findOwnedSelected(@Param("id") Long id, @Param("userId") Long userId,
            @Param("pathId") Long pathId);

    default Optional<JpathStudySession> findByIdAndUserId(Long id, Long userId) {
        return findOwnedSelected(id, userId, JpathPathSelection.current());
    }

    /** {@link #findByIdAndUserId} locked for writing (study events; taken after the path → level → plan → tabs locks). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from JpathStudySession s where s.id = :id and s.userId = :userId "
            + "and (:pathId is null or s.planId is null or s.planId in (select p.id from JpathDailyPlan p where p.pathId = :pathId))")
    Optional<JpathStudySession> lockOwnedSelected(@Param("id") Long id, @Param("userId") Long userId,
            @Param("pathId") Long pathId);

    default Optional<JpathStudySession> findForUpdateByIdAndUserId(Long id, Long userId) {
        return lockOwnedSelected(id, userId, JpathPathSelection.current());
    }

    /** Sessions of the user in {@code status} and {@code mode}, newest first. */
    @Query("select s from JpathStudySession s where s.userId = :userId and s.status = :status "
            + "and s.mode = :mode and s.planId in (select p.id from JpathDailyPlan p where p.pathId = "
            + "(select max(up.id) from JpathUserPath up where up.userId = :userId "
            + "and up.status = com.jlas.jlptpath.enums.JpathPathStatus.ACTIVE)) order by s.id desc")
    List<JpathStudySession> findAllModes(@Param("userId") Long userId, @Param("status") String status,
            @Param("mode") String mode);

    @Query("select s from JpathStudySession s where s.userId = :userId and s.status = :status "
            + "and s.mode = :mode and s.planId in "
            + "(select p.id from JpathDailyPlan p where p.pathId = :pathId) order by s.id desc")
    List<JpathStudySession> findSelectedModes(@Param("userId") Long userId, @Param("status") String status,
            @Param("mode") String mode, @Param("pathId") Long pathId);

    default List<JpathStudySession> findByUserIdAndStatusAndModeOrderByIdDesc(Long userId, String status, String mode) {
        Long selected = JpathPathSelection.current();
        return selected == null ? findAllModes(userId, status, mode)
                : findSelectedModes(userId, status, mode, selected);
    }
}
