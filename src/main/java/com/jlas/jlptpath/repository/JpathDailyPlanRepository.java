package com.jlas.jlptpath.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import com.jlas.jlptpath.entity.JpathDailyPlan;
import com.jlas.jlptpath.util.JpathPathSelection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** [JLAS-W0108] Daily study plans. */
@Repository
public interface JpathDailyPlanRepository extends JpaRepository<JpathDailyPlan, Long> {

    /** Plans of the user with {@code from <= study_day <= to}. */
    @Query("select p from JpathDailyPlan p where p.userId = :userId and p.studyDay between :from and :to "
            + "and p.pathId = (select max(up.id) from JpathUserPath up where up.userId = :userId "
            + "and up.status = com.jlas.jlptpath.enums.JpathPathStatus.ACTIVE)")
    List<JpathDailyPlan> findAllInRange(@Param("userId") Long userId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    List<JpathDailyPlan> findByPathIdAndStudyDayBetween(Long pathId, LocalDate from, LocalDate to);

    default List<JpathDailyPlan> findByUserIdAndStudyDayBetween(Long userId, LocalDate from, LocalDate to) {
        Long selected = JpathPathSelection.current();
        return selected == null ? findAllInRange(userId, from, to)
                : findByPathIdAndStudyDayBetween(selected, from, to).stream()
                        .filter(p -> userId.equals(p.getUserId())).toList();
    }

    /** The user's plan for {@code studyDay} (at most one: unique user_id, study_day). */
    @Query("select p from JpathDailyPlan p where p.userId = :userId and p.studyDay = :studyDay "
            + "and p.pathId = (select max(up.id) from JpathUserPath up where up.userId = :userId "
            + "and up.status = com.jlas.jlptpath.enums.JpathPathStatus.ACTIVE)")
    Optional<JpathDailyPlan> findFirstByUserIdAndStudyDayOrderByIdDesc(@Param("userId") Long userId,
            @Param("studyDay") LocalDate studyDay);

    Optional<JpathDailyPlan> findByPathIdAndStudyDay(Long pathId, LocalDate studyDay);

    default Optional<JpathDailyPlan> findByUserIdAndStudyDay(Long userId, LocalDate studyDay) {
        Long selected = JpathPathSelection.current();
        return selected == null ? findFirstByUserIdAndStudyDayOrderByIdDesc(userId, studyDay)
                : findByPathIdAndStudyDay(selected, studyDay).filter(p -> userId.equals(p.getUserId()));
    }

    /**
     * Restart: bulk-deletes every daily plan of the learner (all paths) and returns the row count (managed entities
     * are not detached). Their jpath_daily_tab rows go with them (FK ON DELETE CASCADE).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from JpathDailyPlan p where p.userId = :userId")
    int deleteAllByUser(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from JpathDailyPlan p where p.userId = :userId and p.pathId = :pathId")
    int deleteByUserAndPath(@Param("userId") Long userId, @Param("pathId") Long pathId);

    default int deleteByUserId(Long userId) {
        Long selected = JpathPathSelection.current();
        return selected == null ? deleteAllByUser(userId) : deleteByUserAndPath(userId, selected);
    }

    /**
     * The user's plan for {@code day} locked for writing (SELECT … FOR UPDATE on the existing row, so no gap lock);
     * a locking read sees the latest committed row, also one inserted after this transaction's snapshot.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from JpathDailyPlan p where p.userId = :userId and p.studyDay = :day "
            + "and p.pathId = (select max(up.id) from JpathUserPath up where up.userId = :userId "
            + "and up.status = com.jlas.jlptpath.enums.JpathPathStatus.ACTIVE) order by p.id desc")
    List<JpathDailyPlan> lockNewest(@Param("userId") Long userId, @Param("day") LocalDate day,
            org.springframework.data.domain.Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from JpathDailyPlan p where p.userId = :userId and p.pathId = :pathId and p.studyDay = :day")
    Optional<JpathDailyPlan> lockSelected(@Param("userId") Long userId, @Param("pathId") Long pathId,
            @Param("day") LocalDate day);

    default Optional<JpathDailyPlan> findForUpdate(Long userId, LocalDate day) {
        Long selected = JpathPathSelection.current();
        return selected == null ? lockNewest(userId, day, org.springframework.data.domain.Pageable.ofSize(1))
                .stream().findFirst() : lockSelected(userId, selected, day);
    }
}
