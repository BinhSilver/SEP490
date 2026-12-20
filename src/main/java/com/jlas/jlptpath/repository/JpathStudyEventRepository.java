package com.jlas.jlptpath.repository;

import com.jlas.jlptpath.entity.JpathStudyEvent;
import com.jlas.jlptpath.enums.JpathItemType;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** [JLAS-W0108] Study events. */
@Repository
public interface JpathStudyEventRepository extends JpaRepository<JpathStudyEvent, Long> {

    /** The event the learner recorded under {@code clientEventId} (idempotent replays of the offline queue). */
    Optional<JpathStudyEvent> findByUserIdAndClientEventId(Long userId, String clientEventId);

    /**
     * Restart: bulk-deletes every study event of the learner and returns the row count (managed entities are not
     * detached).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from JpathStudyEvent e where e.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from JpathStudyEvent e where e.userId = :userId and e.sessionId in "
            + "(select s.id from JpathStudySession s where s.planId in "
            + "(select p.id from JpathDailyPlan p where p.pathId = :pathId))")
    int deleteByUserAndPath(@Param("userId") Long userId, @Param("pathId") Long pathId);

    /**
     * True when the learner already forgot this item on {@code day}: a FIRST_RATE / REVIEW_RATE rated FORGOT or a
     * WRONG RETYPE (stored with rating FORGOT), so the forget counter moves once per day.
     */
    @Query("""
            select count(e) > 0 from JpathStudyEvent e
            where e.userId = :userId and e.itemType = :t and e.itemCode = :code
              and e.action in ('FIRST_RATE', 'REVIEW_RATE', 'RETYPE')
              and e.rating = com.jlas.jlptpath.enums.JpathRating.FORGOT
              and e.studyDay = :day
            """)
    boolean existsForgotToday(@Param("userId") Long userId, @Param("t") JpathItemType t,
                              @Param("code") String code, @Param("day") LocalDate day);

    /** True when the learner already submitted a session-bound FIRST_RATE for this item on {@code day}. */
    @Query("""
            select count(e) > 0 from JpathStudyEvent e
            where e.userId = :userId and e.itemType = :t and e.itemCode = :code
              and e.action = 'FIRST_RATE' and e.sessionId is not null and e.studyDay = :day
            """)
    boolean existsSessionFirstRateOnDay(@Param("userId") Long userId, @Param("t") JpathItemType t,
                                        @Param("code") String code, @Param("day") LocalDate day);

    /**
     * Distinct (study_day, item_type, item_code) of items newly learned in {@code [from, to]}: a FIRST_RATE or a
     * correct SKIP_KNOWN. Read through {@link #newLearnedByDay}.
     */
    @Query("""
            select distinct e.studyDay, e.itemType, e.itemCode from JpathStudyEvent e
            where e.userId = :userId and e.studyDay between :from and :to
              and (e.action = 'FIRST_RATE' or (e.action = 'SKIP_KNOWN' and e.correct = true))
            """)
    List<Object[]> findNewLearnedKeys(@Param("userId") Long userId, @Param("from") LocalDate from,
                                      @Param("to") LocalDate to);

    /**
     * "New learned" per study day in {@code [from, to]}: distinct items with a FIRST_RATE or a correct SKIP_KNOWN
     * that day. The one definition used by the day summary and the history; days without any are absent.
     */
    default Map<LocalDate, Integer> newLearnedByDay(Long userId, LocalDate from, LocalDate to) {
        Map<LocalDate, Integer> out = new TreeMap<>();
        for (Object[] row : findNewLearnedKeys(userId, from, to)) {
            out.merge((LocalDate) row[0], 1, Integer::sum);
        }
        return out;
    }

    /**
     * Distinct (study_day, item_type, item_code) of items reviewed in {@code [from, to]}: a REVIEW_RATE or a RETYPE.
     * Read through {@link #reviewedByDay}.
     */
    @Query("""
            select distinct e.studyDay, e.itemType, e.itemCode from JpathStudyEvent e
            where e.userId = :userId and e.studyDay between :from and :to
              and e.action in ('REVIEW_RATE', 'RETYPE')
            """)
    List<Object[]> findReviewedKeys(@Param("userId") Long userId, @Param("from") LocalDate from,
                                    @Param("to") LocalDate to);

    /** (study_day, item_code, client_event_id) of grammar check answers in {@code [from, to]}. */
    @Query("""
            select e.studyDay, e.itemCode, e.clientEventId from JpathStudyEvent e
            where e.userId = :userId and e.studyDay between :from and :to
              and e.action = 'CHECK_ANSWER' and e.itemType = com.jlas.jlptpath.enums.JpathItemType.GRAMMAR
            """)
    List<Object[]> findGrammarCheckAnswers(@Param("userId") Long userId, @Param("from") LocalDate from,
                                           @Param("to") LocalDate to);

    /** Ids of the learner's grammar review quizzes. */
    @Query("""
            select c.id from JpathCheckSet c
            where c.userId = :userId and c.kind = com.jlas.jlptpath.enums.JpathCheckKind.GRAMMAR_REVIEW
            """)
    List<Long> findGrammarReviewSetIds(@Param("userId") Long userId);

    /**
     * "Reviewed" per study day in {@code [from, to]}: distinct items with a REVIEW_RATE or RETYPE that day (an item
     * reviewed twice counts once), plus the patterns answered in a grammar review quiz (QA 17/12: grammar is reviewed
     * by quiz, its answers are CHECK_ANSWER events with ids "c{setId}-…"; the map counted them, the summary did not).
     * The set match is done here, not in SQL: the two id columns use different collations on MySQL. Days without any
     * are absent.
     */
    default Map<LocalDate, Integer> reviewedByDay(Long userId, LocalDate from, LocalDate to) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        Map<LocalDate, Integer> out = new TreeMap<>();
        for (Object[] row : findReviewedKeys(userId, from, to)) {
            if (keys.add(row[0] + "|" + row[1] + "|" + row[2])) out.merge((LocalDate) row[0], 1, Integer::sum);
        }
        List<Object[]> answers = findGrammarCheckAnswers(userId, from, to);
        if (answers.isEmpty()) return out;
        java.util.Set<String> prefixes = new java.util.HashSet<>();
        for (Long id : findGrammarReviewSetIds(userId)) prefixes.add("c" + id);
        for (Object[] row : answers) {
            String cid = (String) row[2];
            int dash = cid == null ? -1 : cid.indexOf('-');
            if (dash < 0 || !prefixes.contains(cid.substring(0, dash))) continue;
            if (keys.add(row[0] + "|" + JpathItemType.GRAMMAR + "|" + row[1])) out.merge((LocalDate) row[0], 1, Integer::sum);
        }
        return out;
    }

    /** CHECK_ANSWER (or another action) events of {@code day} with the given {@code correct}. */
    long countByUserIdAndStudyDayAndActionAndCorrect(Long userId, LocalDate studyDay, String action,
                                                     Boolean correct);

    /** Wrong events of {@code day}, oldest first: a wrong CHECK_ANSWER, or FIRST_RATE / REVIEW_RATE rated FORGOT. */
    @Query("""
            select e from JpathStudyEvent e
            where e.userId = :userId and e.studyDay = :day
              and ((e.action = 'CHECK_ANSWER' and e.correct = false)
                or (e.action in ('FIRST_RATE', 'REVIEW_RATE')
                    and e.rating = com.jlas.jlptpath.enums.JpathRating.FORGOT))
            order by e.id
            """)
    List<JpathStudyEvent> findWrongOn(@Param("userId") Long userId, @Param("day") LocalDate day);

    /** [code, wrong CHECK_ANSWER count] of the learner's items of {@code t} (confusable pairs, most mistakes first). */
    @Query("""
            select e.itemCode, count(e) from JpathStudyEvent e
            where e.userId = :userId and e.itemType = :t and e.action = 'CHECK_ANSWER' and e.correct = false
            group by e.itemCode
            """)
    List<Object[]> countWrongAnswersByItem(@Param("userId") Long userId,
                                           @Param("t") JpathItemType t);
}
