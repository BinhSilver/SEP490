package com.jlas.jlptpath.service.impl;

import com.jlas.jlptpath.enums.JpathStage;
import com.jlas.jlptpath.entity.JpathUserLevelId;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.entity.JpathDailyPlan;
import com.jlas.jlptpath.entity.JpathDailyTab;
import com.jlas.jlptpath.entity.JpathStudySession;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.enums.JpathDayKind;
import com.jlas.jlptpath.enums.JpathSessionMode;
import com.jlas.jlptpath.enums.JpathSkill;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathDailyPlanRepository;
import com.jlas.jlptpath.repository.JpathDailyTabRepository;
import com.jlas.jlptpath.repository.JpathKanaRowRepository;
import com.jlas.jlptpath.repository.JpathSkillSessionRepository;
import com.jlas.jlptpath.repository.JpathStudySessionRepository;
import com.jlas.jlptpath.repository.JpathUserItemRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.service.JpathCalendarService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathPathService;
import com.jlas.jlptpath.service.JpathProgressService;
import com.jlas.jlptpath.util.JpathPathLocks;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * [JLAS-W0108] Writes of the daily plan: the insert of a day's plan in its own transaction (plan decision 32) and the
 * switch to a review day. Both lock path → level → plan, the module's lock order. The day rules live in
 * {@link JpathDayRules}.
 */
@Component
public class JpathDailyPlanInserter {

    /** Optional (setter): the skill sessions, to tell whether a plan was started on its skill part. */
    private ObjectProvider<JpathSkillSessionRepository> skillSessions;

    @org.springframework.beans.factory.annotation.Autowired
    void setSkillSessions(ObjectProvider<JpathSkillSessionRepository> skillSessions) {
        this.skillSessions = skillSessions;
    }


    private static final Logger log = LoggerFactory.getLogger(JpathDailyPlanInserter.class);

    static final String OPEN = "OPEN";
    static final String ABANDONED = "ABANDONED";

    private final JpathUserPathRepository paths;
    private final JpathUserLevelRepository levels;
    private final JpathDailyPlanRepository plans;
    private final JpathDailyTabRepository dailyTabs;
    private final JpathStudySessionRepository sessions;
    private final JpathUserItemRepository userItems;
    private final JpathKanaRowRepository kanaRows;
    private final JpathPathService pathService;
    private final JpathProgressService progress;
    private final JpathCalendarService calendar;
    private final JpathContentReader content;
    private final JpathClock clock;
    private final ObjectProvider<JpathDayCompletion> completion;
    // Plan 3: which skills have visible content at a level; field-injected so the constructor stays as it was
    @Autowired
    private ObjectProvider<JpathSkillPicker> skillPicker;
    // F237: today's words raised after missed study days; optional so unit wiring stays as it was
    @Autowired(required = false)
    private ObjectProvider<JpathAutoPaceService> autoPace;
    // owner 28/11: fewer new items per day while Smart Test warm-ups are pending
    @Autowired(required = false)
    private ObjectProvider<JpathWarmupService> warmups;

    public JpathDailyPlanInserter(JpathUserPathRepository paths, JpathUserLevelRepository levels,
            JpathDailyPlanRepository plans, JpathDailyTabRepository dailyTabs, JpathStudySessionRepository sessions,
            JpathUserItemRepository userItems, JpathKanaRowRepository kanaRows, JpathPathService pathService,
            JpathProgressService progress, JpathCalendarService calendar, JpathContentReader content,
            JpathClock clock, ObjectProvider<JpathDayCompletion> completion) {
        this.completion = completion;
        this.paths = paths;
        this.levels = levels;
        this.plans = plans;
        this.dailyTabs = dailyTabs;
        this.sessions = sessions;
        this.userItems = userItems;
        this.kanaRows = kanaRows;
        this.pathService = pathService;
        this.progress = progress;
        this.calendar = calendar;
        this.content = content;
        this.clock = clock;
    }

    /**
     * Inserts the plan of {@code day} with its tabs unless it exists. Must not run while the caller's transaction
     * holds the path lock ({@link JpathPathLocks}): IllegalStateException instead of waiting on its own lock. Takes
     * the path lock first (archived or missing path → JPATH_NO_ACTIVE_PATH), then re-evaluates the stage (#15) and
     * the pacing (#30) — both lock path → level inside this transaction — and only then reads the level row with its
     * lock. A SKILL day whose quiz has no source (#25) gets its SKILL check passed at once. Abandons the open TODAY
     * sessions of older plans. A parallel insert surfaces as {@code DataIntegrityViolationException} on
     * uk_jpath_plan_user_day at flush.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertIfAbsent(Long userId, LocalDate day) {
        if (JpathPathLocks.held()) {
            throw new IllegalStateException("Daily plan insert called while the transaction holds the path lock");
        }
        try {
            insert(userId, day);
        } finally {
            JpathPathLocks.release();
        }
    }

    /**
     * Makes today's STUDY plan a review day (REVIEW_ONLY, caps 4× the sliders read under the level lock) with path →
     * level → plan locks; a day that is not STUDY or has a new item done → JPATH_REVIEW_DAY_NOT_ALLOWED; no plan →
     * INTERNAL_ERROR (the caller runs {@code ensurePlanExists} first).
     */
    @Transactional
    public void switchToReviewDay(Long userId) {
        boolean heldBefore = JpathPathLocks.held();
        try {
            JpathUserPath path = paths.findActiveForUpdate(userId)
                    .orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
            JpathUserLevel level = lockLevel(path);
            LocalDate today = clock.today(userId);
            JpathDailyPlan plan = plans.findForUpdate(userId, today)
                    .orElseThrow(() -> missingPlan(plans, userId, today));
            List<JpathDailyTab> tabs = dailyTabs.findForUpdateByPlanId(plan.getId());
            if (plan.getDayKind() != JpathDayKind.STUDY || tabs.stream().anyMatch(t -> t.getNewDone() > 0)) {
                throw new ApiException(ErrorCode.JPATH_REVIEW_DAY_NOT_ALLOWED);
            }
            plan.setDayKind(JpathDayKind.REVIEW_ONLY);
            JpathDayRules.applyRows(plan, tabs, JpathDayRules.tabRows(JpathDayKind.REVIEW_ONLY, plan.isKanaPhase(),
                            path.isKanaTab(), path.getStudyMode(), level, path.getDailyMinutes(),
                            JpathDayRules.kanaRows(path, plan.getStudyDay())),
                    EnumSet.noneOf(JpathTab.class), clock.now(), dailyTabs);
            dailyTabs.flush();
            JpathDayCompletion days = completion.getIfAvailable();
            if (days != null) {
                // A review day with no card due is done at once (no CP); rows added by applyRows are read again.
                days.settleWithoutReward(userId, plan, dailyTabs.findForUpdateByPlanId(plan.getId()));
            }
        } finally {
            if (!heldBefore) {
                JpathPathLocks.release();
            }
        }
    }

    /** Kana is over: stamped on the path, or all {@link JpathTabCountsReader#KANA_ROWS} rows passed (same rule as the path page). */
    boolean kanaFinished(Long userId, JpathUserPath path) {
        return path.isKanaTab() && (path.getKanaCompletedAt() != null
                || kanaRows.countCompletedRows(userId) >= JpathTabCountsReader.KANA_ROWS);
    }

    /** True when the learner's active path has passed its target level. */
    @Transactional(readOnly = true)
    public boolean pathComplete(Long userId) {
        return pathService.findActive(userId).map(p -> p.getOpenLevel().equals(p.getTargetLevel())
                && levels.findById(new JpathUserLevelId(p.getId(), p.getOpenLevel()))
                        .map(l -> l.getStage() == JpathStage.PASSED).orElse(false)).orElse(false);
    }

    /** {@link #kanaFinished} for the learner's active path (false without one). */
    @Transactional(readOnly = true)
    public boolean kanaFinished(Long userId) {
        return pathService.findActive(userId).map(p -> kanaFinished(userId, p)).orElse(false);
    }

    private void insert(Long userId, LocalDate day) {
        JpathUserPath path = paths.findActiveForUpdate(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
        java.util.Optional<JpathDailyPlan> existing = plans.findByUserIdAndStudyDay(userId, day);
        if (existing.isPresent()) {
            // bug 25/11: a day planned while kana was still running keeps "học chữ cái" after kana is done; rebuild it
            // when nothing of it was studied yet, so the new words open on the first day after kana
            if (existing.get().isKanaPhase() && kanaFinished(userId, path)) {
                if (path.getKanaCompletedAt() == null) {
                    path.setKanaCompletedAt(clock.now()); // all 36 rows passed but the moment was never stamped
                }
                JpathUserLevel level = lockLevel(path);
                plans.findForUpdate(userId, day).ifPresent(plan -> {
                    List<JpathDailyTab> tabs = dailyTabs.findForUpdateByPlanId(plan.getId());
                    boolean started = (plan.getCpAwarded() != null && plan.getCpAwarded() > 0)
                            || tabs.stream().anyMatch(t -> t.getNewDone() > 0 || t.getExtraDone() > 0 || t.getReviewDone() > 0);
                    // a kana day already begun is rebuilt too (no kana row is left to learn): the reviews and
                    // extra cards done today carry over, so nothing studied is lost
                    // only a kana STUDY day not finished yet: a skill day or a finished day keeps what it earned
                    if (plan.getDayKind() != JpathDayKind.STUDY || plan.getAllDoneAt() != null) {
                        return;
                    }
                    java.util.Map<JpathTab, int[]> kept = new java.util.EnumMap<>(JpathTab.class);
                    for (JpathDailyTab t : tabs) {
                        kept.put(t.getTab(), new int[] {t.getReviewDone(), t.getExtraDone(),
                                t.getTab() == JpathTab.KANA ? 0 : t.getNewDone()});
                    }
                    if (rebuildForSchedule(path, level, plan, tabs) && started) {
                        for (JpathDailyTab t : dailyTabs.findForUpdateByPlanId(plan.getId())) {
                            int[] k = kept.get(t.getTab());
                            if (k == null) continue;
                            t.setReviewDone(k[0]);
                            t.setExtraDone(k[1]);
                            t.setNewDone(k[2]);
                        }
                        dailyTabs.flush();
                    }
                });
            }
            return;
        }
        progress.reevaluateStage(userId);
        if (path.getKanaCompletedAt() == null && kanaFinished(userId, path)) {
            path.setKanaCompletedAt(clock.now());
        }
        pathService.refreshPacing(userId);
        JpathUserLevel level = lockLevel(path);
        JpathDayRules.DayPlan dayPlan = JpathDayRules.dayPlan(content, calendar, plans, path, level, day);
        JpathDailyPlan plan = plans.save(JpathDailyPlan.builder().userId(userId).pathId(path.getId()).studyDay(day)
                .level(level.getLevel()).dayKind(dayPlan.kind()).kanaPhase(dayPlan.kanaPhase())
                .skillMakeup(dayPlan.skillMakeup()).build());
        JpathSliderValues sliders = autoSliders(plan, path, level);
        List<JpathDailyTab> saved = dailyTabs.saveAll(freshTabs(plan, dayPlan, path, sliders, clock.now()));
        JpathDayCompletion days = completion.getIfAvailable();
        if (days != null) {
            days.settleWithoutReward(userId, plan, saved);
        }
        for (JpathStudySession s : sessions.findByUserIdAndStatusAndModeOrderByIdDesc(userId, OPEN,
                JpathSessionMode.TODAY.name())) {
            if (!plan.getId().equals(s.getPlanId())) {
                s.setStatus(ABANDONED);
            }
        }
        plans.flush();
    }

    /** The tab rows of a new plan of {@code dayPlan}'s kind, linked to {@code plan}. */
    private List<JpathDailyTab> freshTabs(JpathDailyPlan plan, JpathDayRules.DayPlan dayPlan, JpathUserPath path,
            JpathSliderValues sliders, LocalDateTime now) {
        String levelCode = plan.getLevel();
        List<JpathDailyTab> tabs = JpathDayRules.tabRows(dayPlan.kind(), dayPlan.kanaPhase(), path.isKanaTab(),
                path.getStudyMode(), sliders, path.getDailyMinutes(), JpathDayRules.kanaRows(path, plan.getStudyDay()));
        for (JpathDailyTab tab : tabs) {
            tab.setPlanId(plan.getId());
            JpathDayRules.markZeroTargetDone(tab, now);
            if (tab.getTab() == JpathTab.SKILL) {
                int skills = skillsWithContent(levelCode);
                tab.setNewTarget(skills);
                if (skills == 0) {
                    tab.setDoneAt(now); // no visible skill content: the skill day is done by its reviews
                }
            }
        }
        return tabs;
    }

    /** F237: the sliders of the plan's tabs (raised after missed study days when due); the raise is kept on it. */
    JpathSliderValues autoSliders(JpathDailyPlan plan, JpathUserPath path, JpathUserLevel level) {
        JpathAutoPaceService auto = autoPace == null ? null : autoPace.getIfAvailable();
        JpathSliderValues base = auto == null ? JpathAutoPaceService.chosen(level) : auto.applyTo(plan, path, level);
        JpathWarmupService warm = warmups == null ? null : warmups.getIfAvailable();
        int pct = warm == null ? 100 : warm.pacePct(path);
        return pct >= 100 ? base : new JpathSliderValues(JpathWarmupRules.scale(base.vocab(), pct),
                JpathWarmupRules.scale(base.kanji(), pct), JpathWarmupRules.scale(base.grammar(), pct));
    }

    /** True when a skill session (open or done) runs on the plan; false without the skill module. */
    boolean hasSkillSession(Long userId, Long planId) {
        JpathSkillSessionRepository repo = skillSessions == null ? null : skillSessions.getIfAvailable();
        return repo != null && repo.existsByUserIdAndPlanId(userId, planId);
    }

    /**
     * Today's plan, untouched (the caller checked it and holds path → level → plan → tabs locks), for the current
     * week schedule: when the schedule now makes today a study day of another kind (or make-up) the tabs are rebuilt as
     * a fresh insert would; a new rest or skill day on today waits for tomorrow (F130). True when the plan changed.
     */
    boolean rebuildForSchedule(JpathUserPath path, JpathUserLevel level, JpathDailyPlan plan, List<JpathDailyTab> tabs) {
        JpathDayRules.DayPlan dayPlan = JpathDayRules.dayPlan(content, calendar, plans, path, level, plan.getStudyDay());
        // bug 25/11: kana finished after this plan was made → rebuild at once, like a new level (new words open today)
        boolean levelChanged = !java.util.Objects.equals(level.getLevel(), plan.getLevel())
                || (plan.isKanaPhase() && !dayPlan.kanaPhase());
        if (!levelChanged && dayPlan.kind() == plan.getDayKind() && dayPlan.skillMakeup() == plan.isSkillMakeup()) {
            return false;
        }
        // F130: a rest or skill day moved onto today applies from tomorrow (as JpathRestDayStreakJob expects), so
        // the learner cannot turn an untouched study day into a rest day that keeps the streak without studying.
        // Giving up a rest or skill day (today becomes a study day), or opening a new level (#79/#86), applies at once.
        if (!levelChanged && (dayPlan.kind() == JpathDayKind.REST || dayPlan.kind() == JpathDayKind.SKILL)) {
            return false;
        }
        dailyTabs.deleteAll(tabs);
        dailyTabs.flush();
        plan.setLevel(level.getLevel());
        plan.setDayKind(dayPlan.kind());
        plan.setSkillMakeup(dayPlan.skillMakeup());
        plan.setKanaPhase(dayPlan.kanaPhase());
        plan.setAllDoneAt(null);
        plan.setReviewsClearedAt(null);
        JpathSliderValues sliders = autoSliders(plan, path, level);
        List<JpathDailyTab> saved = dailyTabs.saveAll(freshTabs(plan, dayPlan, path, sliders, clock.now()));
        dailyTabs.flush();
        JpathDayCompletion days = completion.getIfAvailable();
        if (days != null) {
            days.settleWithoutReward(path.getUserId(), plan, saved);
        }
        return true;
    }

    /**
     * Today's plan moves to the level that just opened (#79; the caller holds the path → level → plan → tabs locks).
     * The rows keep what was already done today (reviews, extra cards); only their targets are the new level's.
     */
    void moveToLevel(JpathUserPath path, JpathUserLevel level, JpathDailyPlan plan, List<JpathDailyTab> tabs) {
        JpathDayRules.DayPlan dayPlan = JpathDayRules.dayPlan(content, calendar, plans, path, level, plan.getStudyDay());
        plan.setLevel(level.getLevel());
        plan.setDayKind(dayPlan.kind());
        plan.setSkillMakeup(dayPlan.skillMakeup());
        plan.setKanaPhase(dayPlan.kanaPhase());
        plan.setAllDoneAt(null);
        LocalDateTime now = clock.now();
        java.util.Map<JpathTab, JpathDailyTab> byTab = new java.util.EnumMap<>(JpathTab.class);
        tabs.forEach(t -> byTab.put(t.getTab(), t));
        List<JpathDailyTab> out = new java.util.ArrayList<>();
        for (JpathDailyTab fresh : freshTabs(plan, dayPlan, path, autoSliders(plan, path, level), now)) {
            JpathDailyTab row = byTab.remove(fresh.getTab());
            if (row == null) {
                out.add(dailyTabs.save(fresh));
                continue;
            }
            row.setNewTarget(fresh.getNewTarget());
            row.setReviewCap(fresh.getReviewCap());
            row.setDoneAt(fresh.getDoneAt() == null ? null : now);
            out.add(row);
        }
        dailyTabs.deleteAll(byTab.values());
        dailyTabs.flush();
        JpathDayCompletion days = completion.getIfAvailable();
        if (days != null) {
            days.settleWithoutReward(path.getUserId(), plan, out);
        }
    }

    private JpathUserLevel lockLevel(JpathUserPath path) {
        return levels.findForUpdate(path.getId(), path.getOpenLevel()).orElseThrow(() -> {
            log.error("Active JLPT path {} of user {} has no row for its open level {}", path.getId(),
                    path.getUserId(), path.getOpenLevel());
            return new ApiException(ErrorCode.INTERNAL_ERROR);
        });
    }

    static ApiException missingPlan(Long userId, LocalDate day) {
        log.error("No daily plan of user {} for {} under lock; ensurePlanExists must run first", userId, day);
        return new ApiException(ErrorCode.INTERNAL_ERROR);
    }

    /**
     * Today's plan is missing under lock. When yesterday's plan exists, the learner's day rolled over between
     * {@code ensurePlanExists} and the lock: CONFLICT (the page reloads). Otherwise a bug: logged INTERNAL_ERROR.
     */
    static ApiException missingPlan(JpathDailyPlanRepository plans, Long userId, LocalDate day) {
        if (plans.findByUserIdAndStudyDay(userId, day.minusDays(1)).isPresent()) {
            log.info("Day of user {} rolled over to {} between ensurePlanExists and the plan lock", userId, day);
            return new ApiException(ErrorCode.CONFLICT);
        }
        return missingPlan(userId, day);
    }

    /** Plan 3 Task 16: skills (Reading, Listening) with a visible type at {@code level}; 2 without the skill module. */
    int skillsWithContent(String level) {
        JpathSkillPicker picker = skillPicker == null ? null : skillPicker.getIfAvailable();
        if (picker == null) {
            return JpathDayRules.SKILL_SESSIONS_PER_DAY;
        }
        JpathSkillPicker.LevelContent content = picker.content(level);
        return (content.hasAvailable(JpathSkill.READING) ? 1 : 0) + (content.hasAvailable(JpathSkill.LISTENING) ? 1 : 0);
    }
}
