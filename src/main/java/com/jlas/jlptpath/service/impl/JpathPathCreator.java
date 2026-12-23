package com.jlas.jlptpath.service.impl;

import com.jlas.assessment.entity.UserLearningSurvey;
import com.jlas.assessment.repository.UserLearningSurveyRepository;
import com.jlas.assessment.service.AssessmentService;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.config.JpathProperties;
import com.jlas.jlptpath.dto.JpathCreateRequest;
import com.jlas.jlptpath.dto.JpathModeSuggestion;
import com.jlas.jlptpath.dto.JpathPaceView;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.dto.JpathSmartTestSnapshot;
import com.jlas.jlptpath.dto.JpathTabCount;
import com.jlas.jlptpath.entity.JpathEntryPreference;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.entity.JpathUserSettings;
import com.jlas.jlptpath.enums.JpathEntrySource;
import com.jlas.jlptpath.enums.JpathKanaChoice;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathSliderKind;
import com.jlas.jlptpath.enums.JpathStage;
import com.jlas.jlptpath.repository.JpathEntryPreferenceRepository;
import com.jlas.jlptpath.repository.JpathSliderAdjustmentRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.repository.JpathUserSettingsRepository;
import com.jlas.jlptpath.service.JpathCatalogService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathSmartTestImporter;
import com.jlas.jlptpath.util.JpathDays;
import com.jlas.jlptpath.util.JpathModeRule;
import com.jlas.jlptpath.util.JpathPacingEngine;
import com.jlas.jlptpath.util.JpathSliderBounds;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static com.jlas.jlptpath.service.impl.JpathPathRules.IN_PROGRESS;
import static com.jlas.jlptpath.service.impl.JpathPathRules.JLPT;
import static com.jlas.jlptpath.service.impl.JpathPathRules.LEVELS;
import static com.jlas.jlptpath.service.impl.JpathPathRules.SUBMITTED;

/**
 * [JLAS-W0108] Checks a create request and writes the new path (see {@code JpathPathService.create}). Runs inside the
 * caller's transaction so the path, its level, the slider log, settings and the Smart Test import commit together.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class JpathPathCreator {

    static final String ACTIVE_PATH_KEY = "uk_jpath_path_active_pair";
    private static final int EXAM_MAX_YEARS = 3;
    private static final String FROM_ZERO = "FROM_ZERO";

    private final JpathEntryPreferenceRepository preferences;
    private final JpathUserPathRepository paths;
    private final JpathUserLevelRepository userLevels;
    private final JpathSliderAdjustmentRepository adjustments;
    private final JpathUserSettingsRepository settings;
    private final UserLearningSurveyRepository surveys;
    private final JpathSmartTestReader smartTests;
    private final JpathCatalogService catalog;
    private final JpathTabCountsReader tabCounts;
    private final JpathPaceService paceService;
    private final JpathClock clock;
    private final ObjectProvider<JpathSmartTestImporter> importer;
    private final AssessmentService assessment;
    private final JpathProperties props;
    @org.springframework.beans.factory.annotation.Autowired
    private JpathEntryConsentService entryConsents;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private JpathWarmupService warmups;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.jlptpath.service.JpathPremiumGate premiumGate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.auth.repository.UserRepository users;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.cpath.CpathService commPaths;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private JpathAddDraftService addDrafts;

    public JpathPathCreator(JpathEntryPreferenceRepository preferences, JpathUserPathRepository paths,
            JpathUserLevelRepository userLevels, JpathSliderAdjustmentRepository adjustments,
            JpathUserSettingsRepository settings, UserLearningSurveyRepository surveys,
            JpathSmartTestReader smartTests, JpathCatalogService catalog, JpathTabCountsReader tabCounts,
            JpathPaceService paceService, JpathClock clock, ObjectProvider<JpathSmartTestImporter> importer,
            AssessmentService assessment, JpathProperties props) {
        this.preferences = preferences;
        this.paths = paths;
        this.userLevels = userLevels;
        this.adjustments = adjustments;
        this.settings = settings;
        this.surveys = surveys;
        this.smartTests = smartTests;
        this.catalog = catalog;
        this.tabCounts = tabCounts;
        this.paceService = paceService;
        this.clock = clock;
        this.importer = importer;
        this.assessment = assessment;
        this.props = props;
    }

    /** Checks everything, then writes; returns the saved path. */
    public JpathUserPath create(Long userId, JpathCreateRequest request) {
        // ---- checks, in order; nothing is written before all of them pass ----
        // Serialize path creation with communication path creation for this learner.
        if (users != null) users.findForCreditUpdate(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        JpathAddDraftService.Answers draft = request.source() == JpathEntrySource.ADD_PATH && addDrafts != null
                ? addDrafts.require(userId) : null;
        UserLearningSurvey survey = (draft == null ? surveys.findById(userId) : Optional.of(draft.survey()))
                .filter(s -> s.getGoal() != null && JLPT.equals(s.getGoal().trim().toUpperCase(Locale.ROOT)))
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED,
                        "Mục tiêu học hiện tại không phải JLPT. Hãy làm lại khảo sát."));
        Optional<JpathEntryPreference> preference = draft == null ? preferences.findById(userId)
                : Optional.of(draft.preference());
        JpathEntrySource source = request.source();
        if (source == null || request.mode() == null || request.sliders() == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Thiếu thông tin để tạo lộ trình.");
        }
        JpathSmartTestSnapshot snapshot = snapshot(userId, source, request.assessmentAttemptId(), survey,
                preference);
        // Task 17/18: a submitted attempt without a stored result counts as no Smart Test (no scores, no import).
        boolean withResult = JpathPathRules.usableResult(source, snapshot);
        // an unfinished Smart Test starts from N5 like a path without a test (no level is skipped on a partial result)
        var consent = withResult && entryConsents != null ? entryConsents.read(userId, snapshot.attemptId()) : null;

        int minutes = request.dailyMinutes() == null ? -1 : request.dailyMinutes();
        JpathPacingEngine.requireMinuteOption(minutes);
        EnumSet<DayOfWeek> skillDays = JpathDays.parseCodes(request.skillDays());
        EnumSet<DayOfWeek> restDays = JpathDays.parseCodes(request.restDays());
        JpathDays.validate(skillDays, restDays);

        // The open level is decided here, never taken from the client's what-if estimate.
        String targetLevel = JpathPathRules.releasedLevel(catalog, request.targetLevel());
        var decision = withResult ? JpathPathRules.decision(snapshot, targetLevel,
                consent == null ? null : consent.getReinforcement()) : null;
        if (withResult && consent != null) entryConsents.requireAnswered(snapshot, consent, decision);
        if (decision != null && decision.requiresCompletion()) throw new ApiException(ErrorCode.VALIDATION_FAILED,
                "Cấp mục tiêu không được thấp hơn cấp đánh giá. Hãy kiểm tra lại lựa chọn.");
        String assessed = source == JpathEntrySource.ADD_PATH
                ? JpathPathRules.releasedLevel(catalog, "FROM_ZERO".equals(survey.getSelfReportedLevel())
                        || "UNKNOWN".equals(survey.getSelfReportedLevel())
                        ? "N5" : survey.getSelfReportedLevel())
                : JpathPathRules.openLevelFor(withResult ? snapshot : null);
        String openLevel = decision == null
                ? JpathPathRules.releasedLevel(catalog, source == JpathEntrySource.ADD_PATH ? assessed : "N5")
                : catalog.capToReleased(decision.studyStartLevel());
        if (LEVELS.indexOf(targetLevel) < LEVELS.indexOf(openLevel)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Cấp mục tiêu không được thấp hơn cấp mở "
                    + openLevel + ".");
        }
        java.util.List<JpathUserPath> existing = paths.findByUserIdAndStatusIn(userId,
                java.util.List.of(JpathPathStatus.ACTIVE, JpathPathStatus.PAUSED));
        if (existing != null) {
            int start = LEVELS.indexOf(openLevel), end = LEVELS.indexOf(targetLevel);
            for (JpathUserPath other : existing) {
                int otherStart = LEVELS.indexOf(other.getOpenLevel());
                int otherEnd = LEVELS.indexOf(other.getTargetLevel());
                if (start <= otherEnd && otherStart <= end) {
                    throw new ApiException(ErrorCode.VALIDATION_FAILED,
                            "Bạn đã có lộ trình JLPT chứa cấp này. Hãy học tiếp hoặc chọn cấp khác.");
                }
            }
        }
        int activeCount = commPaths == null ? 0 : commPaths.activeCount(userId);
        if (activeCount >= com.jlas.cpath.CpathService.MAX_ACTIVE) {
            throw new ApiException(ErrorCode.MY_PATHS_FULL);
        }
        // owner 29/11: a path that starts at N4–N1 needs Premium; the Confirm page says so before this
        if (premiumGate != null) premiumGate.requireLevel(userId, openLevel);
        // F221: the same choices as the Confirm page (survey rule + the survey's own target)
        JpathPathRules.requireTargetOption(catalog, catalog.capToReleased(assessed), survey.getTargetLevel(),
                targetLevel);
        JpathSliderValues sliders = request.sliders();
        JpathSliderBounds.requireInRange(openLevel, sliders);

        LocalDate today = clock.today(userId);
        LocalDate exam = request.examDate();
        if (exam != null && (!exam.isAfter(today) || exam.isAfter(today.plusYears(EXAM_MAX_YEARS)))) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Ngày thi phải sau hôm nay và trong vòng 3 năm.");
        }

        boolean kanaTab = JpathPathRules.kanaTab(preference, source);
        JpathModeSuggestion suggestion = withResult
                ? JpathModeRule.suggest(minutes, snapshot.modeVocab(), snapshot.modeKanji(),
                        snapshot.modeGrammar(), true)
                : JpathModeRule.suggest(minutes, null, null, null, false);
        int kanaRowsLeft = kanaTab ? kanaRowsLeft(userId) : 0;
        JpathPaceView pace = paceService.pace(userId, new JpathPaceService.Query(today, openLevel, targetLevel, exam,
                minutes, skillDays, restDays,
                consent != null && Boolean.TRUE.equals(consent.getExtraSkillDay())
                        ? com.jlas.jlptpath.service.JpathCalendarService.autoThirdDay(skillDays, restDays) : null,
                sliders, kanaRowsLeft, request.mode(), null, true, null,
                consent != null && Boolean.TRUE.equals(consent.getExtraSkillDay())));
        if (pace.blocked()) {
            throw new ApiException(ErrorCode.JPATH_TARGET_TOO_SOON, pace.messageVi());
        }
        // F230: store the words the learner chose with the Kanji/grammar that finish together with them
        if (pace.balanced() != null) {
            sliders = pace.balanced();
        }

        // ---- writes ----
        JpathUserPath path = JpathUserPath.builder()
                .userId(userId)
                .status(JpathPathStatus.ACTIVE)
                .openLevel(openLevel)
                .targetLevel(targetLevel)
                .examDate(exam)
                .dailyMinutes(minutes)
                .skillDays(JpathDays.format(skillDays))
                .restDays(JpathDays.format(restDays))
                .studyMode(request.mode())
                .suggestedMode(suggestion.mode())
                .suggestionReason(suggestion.reason())
                .kanaTab(kanaTab)
                // Every kana row already learned (e.g. on an earlier path): the kana phase is over from the start.
                .kanaCompletedAt(kanaTab && kanaRowsLeft == 0 ? clock.now() : null)
                .entrySource(source)
                .assessmentAttemptId(snapshot == null ? null : snapshot.attemptId())
                .smartVocabScore(withResult ? score(snapshot.vocabScore()) : null)
                .smartKanjiScore(withResult ? score(snapshot.kanjiScore()) : null)
                .smartGrammarScore(withResult ? score(snapshot.grammarScore()) : null)
                .smartAbilityBand(withResult ? snapshot.abilityBand() : null)
                .extraSkillDay(consent != null && Boolean.TRUE.equals(consent.getExtraSkillDay()))
                .studyDurationMonths(survey.getStudyDurationMonths())
                .build();
        try {
            // A disjoint ACTIVE path may already exist. The unique key still rejects a parallel insert
            // of the same level range after the overlap check.
            path = paths.saveAndFlush(path);
        } catch (DataIntegrityViolationException e) {
            if (isActivePathKey(e)) {
                throw new ApiException(ErrorCode.JPATH_ACTIVE_PATH_EXISTS);
            }
            throw e;
        }
        pauseComm(userId);
        // owner 28/11: one warm-up per weak base skill when the path studies one level above the Smart Test result
        if (warmups != null && decision != null && !decision.warmupSkills().isEmpty()
                && openLevel.equals(decision.nextLevel())) {
            warmups.start(path.getId(), decision.assessedLevel(), decision.warmupSkills(), today);
        }
        userLevels.save(JpathUserLevel.builder()
                .pathId(path.getId())
                .level(openLevel)
                .stage(JpathStage.STUDY)
                .sliderVocab(sliders.vocab())
                .sliderKanji(sliders.kanji())
                .sliderGrammar(sliders.grammar())
                .adjustmentsUsed(0)
                .firstDragUsed(false)
                .priorityMode(pace.skippedLowPriority() > 0)
                .openedAt(clock.now())
                .build());
        JpathSliderValues recommended = JpathPacingEngine.recommend(openLevel, minutes);
        // the suggestion the Confirm page showed: Kanji/grammar balanced with its words (mentor log #3)
        JpathSliderValues shown = paceService.balanced(userId, openLevel, recommended.vocab());
        recommended = shown == null ? recommended : shown;
        adjustments.save(JpathPathRules.adjustment(path.getId(), openLevel, JpathSliderKind.INITIAL, false, null,
                recommended, minutes));
        if (!recommended.equals(sliders)) {
            adjustments.save(JpathPathRules.adjustment(path.getId(), openLevel, JpathSliderKind.CONFIRM, false,
                    recommended, sliders, minutes));
        }
        if (!settings.existsById(userId)) {
            settings.save(JpathUserSettings.builder().userId(userId)
                    .reminderTime(props.reminder().defaultLocalTime()).build());
        }
        if (withResult) {
            JpathSmartTestImporter wrongItems = importer.getIfAvailable();
            if (wrongItems != null) {
                wrongItems.importWrongItems(userId, snapshot.attemptId(), openLevel);
            }
        } else if (source == JpathEntrySource.ABANDONED_TEST && snapshot != null
                && IN_PROGRESS.equals(snapshot.status()) && smartTests.hasSession(snapshot.attemptId())) {
            assessment.finishSmartTest(userId, snapshot.attemptId());
        }
        adjustments.flush();
        return path;
    }

    /** Whether the most specific cause names the one-ACTIVE-path-per-learner key. */
    static boolean isActivePathKey(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains(ACTIVE_PATH_KEY);
    }

    /**
     * The Smart Test behind a create request. SMART_TEST: the given attempt (else the newest), which must be submitted
     * (IN_PROGRESS → JPATH_SMART_TEST_IN_PROGRESS). ABANDONED_TEST: the given attempt, if any. FROM_ZERO: none, and
     * only for a learner who never studied (survey FROM_ZERO or entry answer "not studied"). A non-JLPT attempt →
     * VALIDATION_FAILED.
     */
    private JpathSmartTestSnapshot snapshot(Long userId, JpathEntrySource source, Long attemptId,
            UserLearningSurvey survey, Optional<JpathEntryPreference> preference) {
        JpathSmartTestSnapshot snapshot = switch (source) {
            case SMART_TEST -> {
                JpathSmartTestSnapshot s = attemptId != null ? smartTests.read(userId, attemptId)
                        : smartTests.latest(userId).orElseThrow(() -> new ApiException(
                                ErrorCode.VALIDATION_FAILED, "Bạn chưa có bài Smart Test."));
                if (IN_PROGRESS.equals(s.status())) {
                    throw new ApiException(ErrorCode.JPATH_SMART_TEST_IN_PROGRESS);
                }
                if (!SUBMITTED.equals(s.status())) {
                    throw new ApiException(ErrorCode.VALIDATION_FAILED, "Bài Smart Test này chưa được nộp.");
                }
                yield s;
            }
            case ABANDONED_TEST -> attemptId != null ? smartTests.read(userId, attemptId) : null;
            case ADD_PATH -> {
                if (attemptId != null) throw new ApiException(ErrorCode.VALIDATION_FAILED,
                        "Lộ trình thêm mới không dùng kết quả Smart Test.");
                yield null;
            }
            case FROM_ZERO -> {
                // owner 07/11: "studied but does not remember kana" also starts without Smart Test
                boolean neverStudied = FROM_ZERO.equals(survey.getSelfReportedLevel())
                        || preference.map(p -> !p.isStudiedBefore()).orElse(false)
                        || (preference.map(p -> p.getKanaChoice() == JpathKanaChoice.REVIEW).orElse(false)
                            && smartTests.latest(userId).isEmpty());
                if (!neverStudied) {
                    throw new ApiException(ErrorCode.VALIDATION_FAILED,
                            "Bạn đã từng học tiếng Nhật, hãy bắt đầu bằng Smart Test.");
                }
                yield null;
            }
        };
        JpathPathRules.requireJlptAttempt(snapshot);
        return snapshot;
    }

    private int kanaRowsLeft(Long userId) {
        JpathTabCount kana = tabCounts.kana(userId);
        return (int) Math.max(0, kana.total() - kana.counted());
    }

    private static BigDecimal score(Integer value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(2);
    }

    private JpathCommPathPauser commPauser;

    /** I3: optional so unit tests that build this class by hand need no communication tables. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setCommPauser(JpathCommPathPauser commPauser) {
        this.commPauser = commPauser;
    }

    private void pauseComm(Long userId) {
        if (commPauser != null) commPauser.pauseCommPaths(userId);
    }
}
