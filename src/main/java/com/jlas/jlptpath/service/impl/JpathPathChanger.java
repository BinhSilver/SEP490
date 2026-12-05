package com.jlas.jlptpath.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathSliderKind;
import com.jlas.jlptpath.enums.JpathStage;
import com.jlas.jlptpath.entity.JpathUserLevelId;
import com.jlas.jlptpath.repository.JpathCheckSetRepository;
import com.jlas.jlptpath.repository.JpathDailyPlanRepository;
import com.jlas.jlptpath.repository.JpathSliderAdjustmentRepository;
import com.jlas.jlptpath.repository.JpathStudyEventRepository;
import com.jlas.jlptpath.repository.JpathStudySessionRepository;
import com.jlas.jlptpath.repository.JpathUserItemRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.service.JpathCatalogService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathSettingsService;
import com.jlas.jlptpath.service.JpathTodayTargetsPort;
import com.jlas.jlptpath.util.JpathPacingEngine;
import com.jlas.jlptpath.util.JpathPathSelection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static com.jlas.jlptpath.service.impl.JpathPathRules.LEVELS;

/**
 * [JLAS-W0108] Changes of the whole path: study a lower level, restart from the beginning, pause for a goal change and
 * resume. Runs inside the caller's transaction and follows the lock order of {@link JpathPathUpdater}: the path row is
 * locked first (and is the first load of the path in the transaction), then a level row, then anything is written.
 * Status changes go through {@link JpathUserPath#setStatus} so {@code active_flag} follows the status
 * (chk_jpath_path_active_flag) and are flushed at once, before any new ACTIVE path can be inserted.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class JpathPathChanger {

    private static final Logger log = LoggerFactory.getLogger(JpathPathChanger.class);
    static final String LOWER_ONLY = "Chỉ chuyển được xuống cấp thấp hơn.";
    static final String RETURN_ONLY = "Chỉ quay lại được cấp bạn đã lên tới, khi các cấp bên dưới đã vượt qua.";

    private final JpathUserPathRepository paths;
    private final JpathUserLevelRepository userLevels;
    private final JpathSliderAdjustmentRepository adjustments;
    private final JpathUserItemRepository userItems;
    private final JpathDailyPlanRepository plans;
    private final JpathStudySessionRepository sessions;
    private final JpathCheckSetRepository checks;
    private final JpathStudyEventRepository events;
    private final JpathCatalogService catalog;
    private final JpathPathViewAssembler views;
    private final JpathClock clock;
    private final ObjectProvider<JpathTodayTargetsPort> todayTargets;

    public JpathPathChanger(JpathUserPathRepository paths, JpathUserLevelRepository userLevels,
            JpathSliderAdjustmentRepository adjustments, JpathUserItemRepository userItems,
            JpathDailyPlanRepository plans, JpathStudySessionRepository sessions, JpathCheckSetRepository checks,
            JpathStudyEventRepository events, JpathCatalogService catalog, JpathPathViewAssembler views,
            JpathClock clock, ObjectProvider<JpathTodayTargetsPort> todayTargets) {
        this.paths = paths;
        this.userLevels = userLevels;
        this.adjustments = adjustments;
        this.userItems = userItems;
        this.plans = plans;
        this.sessions = sessions;
        this.checks = checks;
        this.events = events;
        this.catalog = catalog;
        this.views = views;
        this.clock = clock;
        this.todayTargets = todayTargets;
    }

    /**
     * Opens a released level below the open level. The level row is created when the path has none (recommended
     * sliders for the daily minutes, logged as LEVEL_START, not counted); an existing row is kept as it was, and so are
     * the rows of the levels above (progress to come back to). Today's targets are refreshed through the port.
     */
    public JpathPathUpdater.Change lowerLevel(Long userId, String level) {
        String wanted = JpathPathRules.releasedLevel(catalog, level);
        JpathUserPath path = lockActive(userId);
        if (LEVELS.indexOf(wanted) >= LEVELS.indexOf(path.getOpenLevel())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, LOWER_ONLY);
        }
        for (JpathUserPath other : paths.findByUserIdAndStatusIn(userId,
                java.util.List.of(JpathPathStatus.ACTIVE, JpathPathStatus.PAUSED))) {
            if (!other.getId().equals(path.getId())
                    && LEVELS.indexOf(wanted) <= LEVELS.indexOf(other.getTargetLevel())
                    && LEVELS.indexOf(other.getOpenLevel()) <= LEVELS.indexOf(path.getTargetLevel())) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED,
                        "Cấp này đã thuộc lộ trình JLPT khác.");
            }
        }
        JpathUserLevel row = userLevels.findForUpdate(path.getId(), wanted).orElse(null);
        if (row == null) {
            JpathSliderValues recommended = JpathPacingEngine.recommend(wanted, path.getDailyMinutes());
            row = userLevels.save(JpathUserLevel.builder()
                    .pathId(path.getId())
                    .level(wanted)
                    .stage(JpathStage.STUDY)
                    .sliderVocab(recommended.vocab())
                    .sliderKanji(recommended.kanji())
                    .sliderGrammar(recommended.grammar())
                    .adjustmentsUsed(0)
                    .firstDragUsed(false)
                    .openedAt(clock.now())
                    .build());
            adjustments.save(JpathPathRules.adjustment(path.getId(), wanted, JpathSliderKind.LEVEL_START, false, null,
                    recommended, path.getDailyMinutes()));
        }
        path.setOpenLevel(wanted);
        // Priority mode (#30) of the level now open, as JpathPathUpdater keeps it.
        JpathPathViewAssembler.Pacing pacing = views.pacing(path, row);
        row.setPriorityMode(pacing.pace().skippedLowPriority() > 0);
        // The port reads the stored open level and sliders.
        paths.flush();
        return new JpathPathUpdater.Change(path, row, pacing, JpathPathRules.refreshToday(todayTargets, userId));
    }

    /**
     * [JLAS-W0108] AI 1 #13: higher levels the learner may go straight back to after studying a lower one: a level
     * above the open level whose row exists, while every level from the open one up to it is already PASSED. A level
     * not passed yet still goes up through its mock test, as before.
     */
    public java.util.List<String> returnLevels(Long pathId, String openLevel) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int i = LEVELS.indexOf(openLevel); i >= 0 && i + 1 < LEVELS.size(); i++) {
            JpathUserLevel passed = userLevels.findById(new JpathUserLevelId(pathId, LEVELS.get(i))).orElse(null);
            if (passed == null || passed.getStage() != JpathStage.PASSED) break;
            String up = LEVELS.get(i + 1);
            if (userLevels.findById(new JpathUserLevelId(pathId, up)).isEmpty()) break;
            out.add(up);
        }
        return out;
    }

    /** Opens again a higher level from {@link #returnLevels}; its row (progress) is kept as it was. */
    public JpathPathUpdater.Change returnLevel(Long userId, String level) {
        String wanted = JpathPathRules.releasedLevel(catalog, level);
        JpathUserPath path = lockActive(userId);
        if (!returnLevels(path.getId(), path.getOpenLevel()).contains(wanted)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, RETURN_ONLY);
        }
        JpathUserLevel row = userLevels.findForUpdate(path.getId(), wanted).orElseThrow();
        path.setOpenLevel(wanted);
        JpathPathViewAssembler.Pacing pacing = views.pacing(path, row);
        row.setPriorityMode(pacing.pace().skippedLowPriority() > 0);
        paths.flush();
        return new JpathPathUpdater.Change(path, row, pacing, JpathPathRules.refreshToday(todayTargets, userId));
    }

    /**
     * Restart from the beginning: deletes the learner's own item rows, daily plans (their tabs cascade), study
     * sessions, check sets and study events — only {@code jpath_*} rows of this user — and archives the ACTIVE or
     * PAUSED path. Level rows, the slider log, settings, content reports, badges, reminders, credit points and the
     * team notebook are kept. A wrong confirmation text → JPATH_RESTART_CONFIRM_MISMATCH before anything is read.
     */
    public void restart(Long userId, String confirmText) {
        if (!JpathSettingsService.restartTextMatches(confirmText)) {
            throw new ApiException(ErrorCode.JPATH_RESTART_CONFIRM_MISMATCH);
        }
        requireSelectedPath(userId, java.util.List.of(JpathPathStatus.ACTIVE, JpathPathStatus.PAUSED));
        JpathUserPath path = paths.findActiveForUpdate(userId)
                .or(() -> paths.findPausedForUpdate(userId))
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
        boolean anotherPath = paths.findByUserIdAndStatusIn(userId,
                java.util.List.of(JpathPathStatus.ACTIVE, JpathPathStatus.PAUSED)).stream()
                .anyMatch(p -> !p.getId().equals(path.getId()));
        int deleted;
        if (anotherPath) {
            Long pathId = path.getId();
            deleted = checks.deleteByUserAndPath(userId, pathId)
                    + events.deleteByUserAndPath(userId, pathId)
                    + sessions.deleteByUserAndPath(userId, pathId)
                    + plans.deleteByUserAndPath(userId, pathId);
            java.util.List<String> levelsOfPath = userLevels.levelsOfPath(pathId);
            if (!levelsOfPath.isEmpty()) deleted += userItems.deleteByUserAndLevels(userId, levelsOfPath);
        } else {
            deleted = checks.deleteByUserId(userId) + events.deleteByUserId(userId)
                    + sessions.deleteByUserId(userId) + plans.deleteByUserId(userId) + userItems.deleteByUserId(userId);
        }
        path.setStatus(JpathPathStatus.ARCHIVED);
        path.setArchivedAt(clock.now());
        paths.flush();
        log.info("JLPT path {} of user {} restarted: archived, {} progress rows deleted", path.getId(), userId,
                deleted);
    }

    /** Pauses the ACTIVE path while the learner changes the survey goal; progress stays. */
    public void pauseForGoalChange(Long userId) {
        JpathUserPath path = lockActive(userId);
        path.setStatus(JpathPathStatus.PAUSED);
        paths.flush();
    }

    /**
     * Makes the PAUSED path ACTIVE again (none → JPATH_NO_ACTIVE_PATH; an ACTIVE path inserted meanwhile →
     * JPATH_ACTIVE_PATH_EXISTS) and refreshes the priority mode of its open level, since the exam came closer.
     */
    public JpathPathUpdater.Change resumePaused(Long userId) {
        if (pathSlotUsers != null) pathSlotUsers.findForCreditUpdate(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        JpathUserPath path = paths.findPausedForUpdate(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
        if (commPaths != null && commPaths.activeCount(userId) >= com.jlas.cpath.CpathService.MAX_ACTIVE) {
            throw new ApiException(ErrorCode.MY_PATHS_FULL);
        }
        JpathUserLevel level = userLevels.findForUpdate(path.getId(), path.getOpenLevel()).orElseThrow(() -> {
            log.error("Paused JLPT path {} of user {} has no row for its open level {}", path.getId(), userId,
                    path.getOpenLevel());
            return new ApiException(ErrorCode.INTERNAL_ERROR);
        });
        path.setStatus(JpathPathStatus.ACTIVE);
        try {
            paths.flush();
        } catch (DataIntegrityViolationException e) {
            if (JpathPathCreator.isActivePathKey(e)) {
                throw new ApiException(ErrorCode.JPATH_ACTIVE_PATH_EXISTS);
            }
            throw e;
        }
        pauseComm(userId);
        JpathPathViewAssembler.Pacing pacing = views.pacing(path, level);
        level.setPriorityMode(pacing.pace().skippedLowPriority() > 0);
        userLevels.flush();
        return new JpathPathUpdater.Change(path, level, pacing, null);
    }

    private JpathUserPath lockActive(Long userId) {
        requireSelectedPath(userId, java.util.List.of(JpathPathStatus.ACTIVE));
        return paths.findActiveForUpdate(userId).orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
    }

    private void requireSelectedPath(Long userId, java.util.List<JpathPathStatus> statuses) {
        if (JpathPathSelection.current() != null) return;
        java.util.List<JpathUserPath> candidates = paths.findByUserIdAndStatusIn(userId, statuses);
        if (candidates != null && candidates.size() > 1) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Hãy chọn lộ trình cần đổi trong Lộ trình của tôi.");
        }
    }

    private JpathCommPathPauser commPauser;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.auth.repository.UserRepository pathSlotUsers;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.cpath.CpathService commPaths;

    /** I3: optional so unit tests that build this class by hand need no communication tables. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setCommPauser(JpathCommPathPauser commPauser) {
        this.commPauser = commPauser;
    }

    private void pauseComm(Long userId) {
        if (commPauser != null) commPauser.pauseCommPaths(userId);
    }
}
