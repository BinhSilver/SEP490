package com.jlas.jlptpath.service.impl;

import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.jlptpath.dto.JpathDisplaySettings;
import com.jlas.jlptpath.dto.JpathLevelCell;
import com.jlas.jlptpath.dto.JpathLevelPreviewView;
import com.jlas.jlptpath.dto.JpathPaceView;
import com.jlas.jlptpath.dto.JpathPathView;
import com.jlas.jlptpath.dto.JpathPreviewItem;
import com.jlas.jlptpath.dto.JpathSliderValues;
import com.jlas.jlptpath.dto.JpathSliderView;
import com.jlas.jlptpath.dto.JpathTabCount;
import com.jlas.jlptpath.dto.JpathTabInfo;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserLevelId;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.entity.JpathUserSettings;
import com.jlas.jlptpath.enums.JpathLevelCellState;
import com.jlas.jlptpath.enums.JpathStage;
import com.jlas.jlptpath.enums.JpathStudyMode;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathDailyTabRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserSettingsRepository;
import com.jlas.jlptpath.service.JpathCalendarService;
import com.jlas.jlptpath.service.JpathCatalogService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathLevelInfo;
import com.jlas.jlptpath.util.JpathDays;
import com.jlas.jlptpath.util.JpathPacingEngine;
import com.jlas.learning.dto.MockTestDestination;
import com.jlas.learning.service.MockTestDestinationProvider;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static com.jlas.jlptpath.service.impl.JpathPathRules.LEVELS;
import static com.jlas.jlptpath.service.impl.JpathPathRules.MAX_ADJUSTMENTS;
import static com.jlas.jlptpath.service.impl.JpathPathRules.SLIDER_TABS;

/** [JLAS-W0108] Builds the path view, its slider panel and level previews; reads only. */
@Component
public class JpathPathViewAssembler {

    private static final int PREVIEW_ITEMS = 5;

    private final JpathUserLevelRepository userLevels;
    private final JpathUserSettingsRepository settings;
    private final JpathDailyTabRepository dailyTabs;
    private final UserRepository users;
    private final JpathCatalogService catalog;
    private final JpathTabCountsReader tabCounts;
    private final JpathPaceService paceService;
    private final JpathCalendarService calendar;
    private final JpathContentReader content;
    private final JpathClock clock;
    private final MockTestDestinationProvider mockTests;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private JpathWarmupService warmups;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.jlptpath.service.JpathPremiumGate premiumGate;

    public JpathPathViewAssembler(JpathUserLevelRepository userLevels, JpathUserSettingsRepository settings,
            JpathDailyTabRepository dailyTabs, UserRepository users, JpathCatalogService catalog,
            JpathTabCountsReader tabCounts, JpathPaceService paceService, JpathCalendarService calendar,
            JpathContentReader content, JpathClock clock, MockTestDestinationProvider mockTests) {
        this.userLevels = userLevels;
        this.settings = settings;
        this.dailyTabs = dailyTabs;
        this.users = users;
        this.catalog = catalog;
        this.tabCounts = tabCounts;
        this.paceService = paceService;
        this.calendar = calendar;
        this.content = content;
        this.clock = clock;
        this.mockTests = mockTests;
    }

    /**
     * What the path view, the slider panel and the slider/mode endpoints share: the open level's counts (read once),
     * the kana phase and the pace with the learner's own sliders (target not enforced, lateness is a warning).
     */
    public record Pacing(LocalDate today, Map<JpathTab, JpathTabCount> counts, JpathTabCount kana,
            boolean kanaCompleted, boolean kanaPhase, JpathStudyMode mode, EnumSet<DayOfWeek> skillDays,
            EnumSet<DayOfWeek> restDays, JpathSliderValues sliders, JpathPaceView pace) {
    }

    /**
     * The schedule a pace is computed from: the path's target, exam, minutes, days, mode and the open level's sliders,
     * either as stored ({@link #of}) or as a learner wants to change them (settings).
     */
    public record Schedule(String targetLevel, LocalDate examDate, int minutes, EnumSet<DayOfWeek> skillDays,
            EnumSet<DayOfWeek> restDays, DayOfWeek thirdSkillDay, JpathStudyMode mode, JpathSliderValues sliders) {

        /** The stored schedule of {@code path} with the sliders of {@code level}. */
        public static Schedule of(JpathUserPath path, JpathUserLevel level) {
            return new Schedule(path.getTargetLevel(), path.getExamDate(), path.getDailyMinutes(),
                    JpathDays.parse(path.getSkillDays()), JpathDays.parse(path.getRestDays()), storedThirdDay(path),
                    path.getStudyMode() == null ? JpathStudyMode.COMBINED : path.getStudyMode(),
                    new JpathSliderValues(level.getSliderVocab(), level.getSliderKanji(), level.getSliderGrammar()));
        }
    }

    /** Pace of {@code path} with the sliders of {@code level} (its open level row, possibly just changed). */
    @Transactional(readOnly = true)
    public Pacing pacing(JpathUserPath path, JpathUserLevel level) {
        return pacing(path, level, Schedule.of(path, level), false);
    }

    /**
     * Pace of {@code path} with {@code schedule} instead of the stored values (the open level, its counts, kana phase
     * and skill practice day stay the path's); {@code enforceTarget} = a target that cannot be reached is blocked.
     */
    @Transactional(readOnly = true)
    public Pacing pacing(JpathUserPath path, JpathUserLevel level, Schedule schedule, boolean enforceTarget) {
        return pacing(path, path.getOpenLevel(), level, schedule, enforceTarget);
    }

    /** The same for {@code open} with its row {@code level}: the level a settings save is about to open. */
    @Transactional(readOnly = true)
    public Pacing pacing(JpathUserPath path, String open, JpathUserLevel level, Schedule schedule,
            boolean enforceTarget) {
        Long userId = path.getUserId();
        LocalDate today = clock.today(userId);
        Map<JpathTab, JpathTabCount> counts = tabCounts.read(userId, open);
        JpathTabCount kana = path.isKanaTab() ? tabCounts.kana(userId) : null;
        int kanaRowsLeft = kana == null ? 0 : (int) Math.max(0, kana.total() - kana.counted());
        // No kana row left counts as completed even when kana_completed_at was never set.
        boolean kanaCompleted = path.getKanaCompletedAt() != null || kanaRowsLeft == 0;
        boolean kanaPhase = path.isKanaTab() && !kanaCompleted;
        LocalDate skillPracticeSince = level.getSkillPracticeAt() == null ? null
                : level.getSkillPracticeAt().toLocalDate();
        JpathPaceView pace = paceService.pace(userId, new JpathPaceService.Query(today, open, schedule.targetLevel(),
                schedule.examDate(), schedule.minutes(), schedule.skillDays(), schedule.restDays(),
                schedule.thirdSkillDay(), schedule.sliders(), kanaPhase ? kanaRowsLeft : 0, schedule.mode(),
                skillPracticeSince, enforceTarget, counts, path.isExtraSkillDay()));
        // owner 15/12: the target is passed: no finish date, no "late", no warnings anywhere that reads the pace
        if (level.getStage() == JpathStage.PASSED && open.equals(schedule.targetLevel())) {
            pace = new JpathPaceView(java.util.Map.of(), null, null, false, false, false, pace.estimatedMinutes(),
                    pace.dailyMinutes(), List.of(), 0, "Bạn đã đậu " + open + " · lộ trình đang ở chế độ ôn tập.",
                    List.of(), pace.balanced());
        }
        return new Pacing(today, counts, kana, kanaCompleted, kanaPhase, schedule.mode(), schedule.skillDays(),
                schedule.restDays(), schedule.sliders(), pace);
    }

    /** View of {@code path} (the learner's active path). */
    @Transactional(readOnly = true)
    public JpathPathView view(JpathUserPath path) {
        JpathUserLevel level = levelRow(path);
        return view(path, level, pacing(path, level), null);
    }

    /**
     * View of {@code path} from its open level row and the pacing already computed for it;
     * {@code appliesFromTomorrow} as in {@link #sliderView}.
     */
    @Transactional(readOnly = true)
    public JpathPathView view(JpathUserPath path, JpathUserLevel level, Pacing p, Set<JpathTab> appliesFromTomorrow) {
        Long userId = path.getUserId();
        String open = path.getOpenLevel();
        // Task 14: in skill practice with no new item left every non-rest day is a skill day.
        boolean noNewLeft = level.getStage() == JpathStage.SKILL_PRACTICE
                && JpathPathRules.noNewItemsLeft(content, userId, open, level.isPriorityMode());

        List<JpathTabInfo> tabs = new ArrayList<>();
        if (p.kana() != null) {
            tabs.add(new JpathTabInfo(JpathTab.KANA, true, false, p.kana().percent(), 0, 0, (int) p.kana().total()));
        }
        // Combined kana phase: vocabulary only, no new kanji or grammar yet (policy #26).
        boolean kanjiGrammarOpen = !(p.kanaPhase() && p.mode() == JpathStudyMode.COMBINED);
        for (JpathTab tab : SLIDER_TABS) {
            JpathTabCount c = p.counts().get(tab);
            tabs.add(new JpathTabInfo(tab, tab == JpathTab.VOCAB || kanjiGrammarOpen, false, c.percent(),
                    (int) c.known(), (int) c.notebook(), (int) c.total()));
        }
        tabs.add(new JpathTabInfo(JpathTab.SKILL, false, true, 0, 0, 0, 0));

        JpathPaceView pace = p.pace();
        JpathUserSettings userSettings = settings.findById(userId).orElse(null);
        return new JpathPathView(path.getId(), displayName(userId), open, path.getTargetLevel(),
                JpathPaceService.usableExamDate(path.getExamDate(), p.today()), !pace.late(), level.getStage(),
                levelCells(path.getId(), userId, open, p.counts(), level.getStage() == JpathStage.PASSED),
                List.copyOf(tabs), calendar.week(userId, p.today(), noNewLeft),
                pace.tabFinish(), pace.levelFinish(), pace.targetFinish(),
                sliderView(path, level, p, appliesFromTomorrow), p.mode(),
                path.getSuggestedMode(), path.getSuggestionReason(), path.isKanaTab(),
                path.isKanaTab() && p.kanaCompleted(), JpathDays.codes(p.skillDays()), JpathDays.codes(p.restDays()),
                userSettings != null && userSettings.getTourDoneAt() != null,
                JpathDisplaySettings.from(userSettings, open), pace.warnings(), mockExamUrl(path, level, p, noNewLeft));
    }

    private String mockExamUrl(JpathUserPath path, JpathUserLevel level, Pacing pacing, boolean noNewLeft) {
        if (level.getStage() == JpathStage.PASSED || pacing.kanaPhase()
                || !(noNewLeft || level.getStage() == JpathStage.EXAM
                    || JpathTabCount.levelPercent(pacing.counts()) == 100)
                || (warmups != null && warmups.mockLocked(path))
                || (premiumGate != null && !premiumGate.allows(path.getUserId(), path.getOpenLevel()))) {
            return null;
        }
        MockTestDestination destination = mockTests.resolveDestination(path.getOpenLevel());
        if (destination == null || !destination.available() || destination.url() == null) return null;
        String url = destination.url();
        return url.startsWith("/jlpt/exam?") ? url + "&pathId=" + path.getId() + "&restart=1" : url;
    }

    /**
     * Slider panel of the open level. {@code appliesFromTomorrow} = the tabs a change just made reaches only from
     * tomorrow; null = the tabs of today's plan already started (new, extra or review done > 0, policy #29).
     */
    @Transactional(readOnly = true)
    public JpathSliderView sliderView(JpathUserPath path, JpathUserLevel level, Pacing p,
            Set<JpathTab> appliesFromTomorrow) {
        Set<JpathTab> tabs = appliesFromTomorrow;
        if (tabs == null) {
            tabs = EnumSet.noneOf(JpathTab.class);
            tabs.addAll(dailyTabs.findStartedTabs(path.getUserId(), path.getId(), p.today()));
        }
        List<JpathTab> fromTomorrow = Arrays.stream(SLIDER_TABS).filter(tabs::contains).toList();
        JpathSliderValues s = p.sliders();
        // owner 15/12: the minutes of the counts today's plan asks for (as Settings says), not the balanced walk's
        int minutes = p.kanaPhase() ? p.pace().estimatedMinutes()
                : JpathPacingEngine.dayMinutes(s, false, path.getStudyMode(), path.getDailyMinutes());
        return new JpathSliderView(s.vocab(), s.kanji(), s.grammar(), JpathPathRules.bounds(path.getOpenLevel()),
                minutes, path.getDailyMinutes(), minutes > path.getDailyMinutes(),
                Math.max(0, MAX_ADJUSTMENTS - level.getAdjustmentsUsed()), level.isFirstDragUsed(), fromTomorrow);
    }

    /** Preview of {@code level} (already N1..N5) seen from the path's open level (N5 without a path). */
    @Transactional(readOnly = true)
    public JpathLevelPreviewView preview(Long userId, Optional<JpathUserPath> path, String level) {
        String open = path.map(JpathUserPath::getOpenLevel).orElse("N5");
        JpathLevelCellState state = cellState(level, open);
        JpathLevelInfo info = catalog.info(level);
        Map<JpathTab, Integer> counts = new EnumMap<>(JpathTab.class);
        counts.put(JpathTab.VOCAB, info.vocabCount());
        counts.put(JpathTab.KANJI, info.kanjiCount());
        counts.put(JpathTab.GRAMMAR, info.grammarCount());
        List<JpathPreviewItem> items = !catalog.isReleased(level) ? List.of() : content.visibleVocabulary(level)
                .stream().limit(PREVIEW_ITEMS)
                .map(v -> new JpathPreviewItem(v.getExpression(), v.getReading(), v.getMeaningVi()))
                .toList();
        boolean openPassed = path.isPresent()
                && userLevels.existsByPathIdAndLevelAndStage(path.get().getId(), open, JpathStage.PASSED);
        String condition = switch (state) {
            case PASSED -> "Bạn đã vượt qua " + level + ".";
            case OPEN -> "Bạn đang học " + level + ".";
            // owner 15/12: a passed level is never asked for again; the next one opens by raising the goal
            case LOCKED -> openPassed && open.equals(previous(level))
                    ? "Bạn đã đậu " + open + ". Đặt mục tiêu " + level + " trong Cài đặt là học được ngay."
                    : "Đậu Thi thử JLPT " + previous(level) + " để mở " + level;
            case COMING_SOON -> "Cấp " + level + " sắp có.";
        };
        int currentPercent = path.isPresent() ? JpathTabCount.levelPercent(tabCounts.read(userId, open)) : 0;
        MockTestDestination destination = mockTests.resolveDestination(open);
        String mockUrl = !openPassed && destination != null && destination.available() ? destination.url() : null;
        return new JpathLevelPreviewView(level, state, Collections.unmodifiableMap(counts), items, condition,
                currentPercent, mockUrl);
    }

    /** Level bar N5→N1 (policy #16, preflight C36: percent = level %, learned/total = vocabulary). */
    private List<JpathLevelCell> levelCells(Long pathId, Long userId, String open,
                                            Map<JpathTab, JpathTabCount> openCounts, boolean openPassed) {
        List<JpathLevelCell> cells = new ArrayList<>(LEVELS.size());
        for (String level : LEVELS) {
            JpathLevelCellState state = cellState(level, open);
            switch (state) {
                case OPEN -> cells.add(cell(level, state, openCounts,
                        openPassed ? (JpathTabCount.levelPercent(openCounts) < 100
                                ? "Đã đậu thi thử · đang học tiếp" : "Đã đậu thi thử") : "Đang học"));
                case PASSED -> {
                    // passed by its exam reads "Đã đậu" as everywhere else; a level skipped at the start does not
                    String said = userLevels.existsByPathIdAndLevelAndStage(pathId, level, JpathStage.PASSED)
                            ? "Đã đậu" : "Đã vượt qua";
                    cells.add(catalog.isReleased(level)
                            ? cell(level, state, tabCounts.read(userId, level), said)
                            : new JpathLevelCell(level, state, 0, catalog.info(level).vocabCount(), 0, said));
                }
                case LOCKED -> cells.add(new JpathLevelCell(level, state, 0, catalog.info(level).vocabCount(), 0,
                        // QA 27/11 L1: the target level is already passed; its mock opens nothing more
                        openPassed && open.equals(previous(level))
                                ? "Xem trước · Đổi mục tiêu trong Cài đặt để học tiếp"
                                : "Xem trước · Thi thử " + previous(level) + " để mở"));
                case COMING_SOON -> cells.add(new JpathLevelCell(level, state, 0, catalog.info(level).vocabCount(),
                        0, "Sắp có"));
            }
        }
        return List.copyOf(cells);
    }

    private static JpathLevelCell cell(String level, JpathLevelCellState state, Map<JpathTab, JpathTabCount> counts,
            String note) {
        JpathTabCount vocab = counts.get(JpathTab.VOCAB);
        return new JpathLevelCell(level, state, (int) vocab.counted(), (int) vocab.total(),
                JpathTabCount.levelPercent(counts),
                note);
    }

    /** E2E-006: a locked level opens after the mock test of the level right before it (N3 ← N4, N2 ← N3). */
    private static String previous(String level) {
        int index = LEVELS.indexOf(level);
        return index > 0 ? LEVELS.get(index - 1) : level;
    }

    /** Below the open level PASSED, the open level OPEN, above it LOCKED when released, else COMING_SOON. */
    private JpathLevelCellState cellState(String level, String open) {
        int diff = LEVELS.indexOf(level) - LEVELS.indexOf(open);
        if (diff < 0) {
            return JpathLevelCellState.PASSED;
        }
        if (diff == 0) {
            return JpathLevelCellState.OPEN;
        }
        return catalog.isReleased(level) ? JpathLevelCellState.LOCKED : JpathLevelCellState.COMING_SOON;
    }

    /** The open level row; a missing row (should not happen) reads as STUDY with the recommended sliders. */
    private JpathUserLevel levelRow(JpathUserPath path) {
        return userLevels.findById(new JpathUserLevelId(path.getId(), path.getOpenLevel())).orElseGet(() -> {
            JpathSliderValues r = JpathPacingEngine.recommend(path.getOpenLevel(), path.getDailyMinutes());
            return JpathUserLevel.builder().pathId(path.getId()).level(path.getOpenLevel())
                    .sliderVocab(r.vocab()).sliderKanji(r.kanji()).sliderGrammar(r.grammar()).build();
        });
    }

    /** The stored third skill day when it is one valid code, else null (automatic choice). */
    static DayOfWeek storedThirdDay(JpathUserPath path) {
        try {
            Set<DayOfWeek> days = JpathDays.parse(path.getThirdSkillDay());
            return days.size() == 1 ? days.iterator().next() : null;
        } catch (ApiException e) {
            return null;
        }
    }

    private String displayName(Long userId) {
        return users.findById(userId).map(u -> {
            if (u.getFullName() != null && !u.getFullName().isBlank()) {
                return u.getFullName().trim();
            }
            return u.getUsername() != null && !u.getUsername().isBlank() ? u.getUsername().trim() : null;
        }).orElse(null);
    }

    /** F230: the balanced Kanji/grammar for {@code vocabPerDay} words on the learner's open level. */
    JpathSliderValues balanced(Long userId, String level, int vocabPerDay) {
        return paceService.balanced(userId, level, vocabPerDay);
    }
}
