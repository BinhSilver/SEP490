package com.jlas.jlptpath.service.impl;

import com.jlas.jlptpath.enums.JpathStage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.util.SrsUtil;
import com.jlas.jlptpath.dto.JpathCardView;
import com.jlas.jlptpath.dto.JpathCombinedStep;
import com.jlas.jlptpath.dto.JpathEventBatchResult;
import com.jlas.jlptpath.dto.JpathExampleView;
import com.jlas.jlptpath.dto.JpathItemDetailView;
import com.jlas.jlptpath.dto.JpathSessionStartRequest;
import com.jlas.jlptpath.dto.JpathSessionView;
import com.jlas.jlptpath.dto.JpathStudyEventBatch;
import com.jlas.jlptpath.entity.JpathDailyPlan;
import com.jlas.jlptpath.entity.JpathDailyTab;
import com.jlas.jlptpath.entity.JpathGrammar;
import com.jlas.jlptpath.entity.JpathKana;
import com.jlas.jlptpath.entity.JpathKanaRow;
import com.jlas.jlptpath.entity.JpathStudySession;
import com.jlas.jlptpath.entity.JpathUserItem;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.entity.JpathVocabulary;
import com.jlas.jlptpath.enums.JpathCheckKind;
import com.jlas.jlptpath.enums.JpathDayKind;
import com.jlas.jlptpath.enums.JpathItemState;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathRating;
import com.jlas.jlptpath.enums.JpathSessionMode;
import com.jlas.jlptpath.enums.JpathSessionTab;
import com.jlas.jlptpath.enums.JpathStepKind;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathDailyPlanRepository;
import com.jlas.jlptpath.repository.JpathDailyTabRepository;
import com.jlas.jlptpath.repository.JpathKanaRowRepository;
import com.jlas.jlptpath.repository.JpathStudySessionRepository;
import com.jlas.jlptpath.repository.JpathUserItemRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.service.JpathCatalogService;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathDailyPlanService;
import com.jlas.jlptpath.service.JpathItemService;
import com.jlas.jlptpath.service.JpathStudyService;
import com.jlas.jlptpath.util.JpathQueueBuilder;
import com.jlas.jlptpath.util.JpathQueueInput;
import com.jlas.jlptpath.util.JpathQueueInput.DueCard;
import com.jlas.jlptpath.util.JpathQueueInput.KanaRowPlan;
import com.jlas.jlptpath.util.JpathQueueStep;
import com.jlas.jlptpath.util.JpathSrsPolicy;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * [JLAS-W0108] Starting, resuming and reading study sessions (queue order: {@link JpathQueueBuilder}).
 *
 * <p>Lock order (Task 31): {@link #start} is not transactional itself. TODAY and EXTRA first run
 * {@link JpathDailyPlanService#ensurePlanExists} (the insert's own transaction); the session is then built in one
 * transaction that takes path {@code findActiveForUpdate} → {@link JpathDailyPlanService#lockToday} (level, then plan)
 * → tabs, the same order as the slider writers.
 */
@Service
public class JpathStudyServiceImpl implements JpathStudyService {

    static final int UPCOMING = 20;
    static final int EXTRA_COUNT = 5;
    static final int LIST_COUNT = 10;
    static final int EXTRA_BROWSE_DAILY_LIMIT = 20;
    static final int KANA_ROWS_DEFAULT = 1;
    /** Due cards read per tab; hard cards go past the review cap, so more than the cap is read. */
    static final int DUE_PAGE = 500;
    static final int MAX_COUNT = 200;

    // policy #1 minutes per unit, and a quick review
    static final double MIN_VOCAB = 0.6;
    static final double MIN_KANJI = 1.25;
    static final double MIN_GRAMMAR = 4.0;
    static final double MIN_KANA_ROW = 6.0;
    static final double MIN_REVIEW = 0.15;

    private static final String OPEN = "OPEN";
    private static final String COMPLETED = "COMPLETED";
    private static final String ORDER_BANK = "ORDER";
    private static final String FILL_BANK = "FILL";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<JpathTab> CARD_TABS = List.of(JpathTab.VOCAB, JpathTab.KANJI, JpathTab.GRAMMAR,
            JpathTab.KANA);
    private static final List<JpathTab> SLIDER_TABS = List.of(JpathTab.VOCAB, JpathTab.KANJI, JpathTab.GRAMMAR);

    private final JpathDailyPlanService dailyPlans;
    private final JpathDailyPlanRepository plans;
    private final JpathDailyTabRepository dailyTabs;
    private final JpathStudySessionRepository sessions;
    private final JpathUserPathRepository paths;
    private final JpathUserLevelRepository levels;
    private final JpathUserItemRepository userItems;
    private final JpathKanaRowRepository kanaRows;
    private final JpathContentReader content;
    private final JpathItemService itemService;
    private final JpathItemStateMachine states;
    private final JpathCatalogService catalog;
    private final JpathClock clock;
    private final JpathStudyEventApplier eventApplier;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    public JpathStudyServiceImpl(JpathDailyPlanService dailyPlans, JpathDailyPlanRepository plans,
            JpathDailyTabRepository dailyTabs, JpathStudySessionRepository sessions, JpathUserPathRepository paths,
            JpathUserLevelRepository levels, JpathUserItemRepository userItems, JpathKanaRowRepository kanaRows,
            JpathContentReader content, JpathItemService itemService, JpathItemStateMachine states,
            JpathCatalogService catalog, JpathClock clock, JpathStudyEventApplier eventApplier,
            PlatformTransactionManager transactionManager) {
        this.dailyPlans = dailyPlans;
        this.plans = plans;
        this.dailyTabs = dailyTabs;
        this.sessions = sessions;
        this.paths = paths;
        this.levels = levels;
        this.userItems = userItems;
        this.kanaRows = kanaRows;
        this.content = content;
        this.itemService = itemService;
        this.states = states;
        this.catalog = catalog;
        this.clock = clock;
        this.eventApplier = eventApplier;
        this.tx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    // ---- start ---------------------------------------------------------------------------------------------

    @Override
    public JpathSessionView start(Long userId, JpathSessionStartRequest r) {
        if (r == null || r.tab() == null || r.mode() == null
                || r.count() != null && (r.count() < 1 || r.count() > MAX_COUNT)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        if (r.mode() == JpathSessionMode.TODAY || r.mode() == JpathSessionMode.EXTRA) {
            // the insert's own transaction, before the writer transaction below (never under the path lock)
            dailyPlans.ensurePlanExists(userId);
        }
        JpathStudySession s = tx.execute(status -> startLocked(userId, r));
        // the card view reads ~10 statements per card: built after the writer transaction committed
        return readTx.execute(status -> view(userId, s));
    }

    private JpathStudySession startLocked(Long userId, JpathSessionStartRequest r) {
        // The path lock must be the first statement of this transaction: a plain SELECT before it would fix the
        // MySQL REPEATABLE READ snapshot early, and later plain reads would miss rows committed meanwhile.
        JpathUserPath path = paths.findActiveForUpdate(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_NO_ACTIVE_PATH));
        boolean needsPlan = r.mode() == JpathSessionMode.TODAY || r.mode() == JpathSessionMode.EXTRA;
        // lockToday takes the level lock, then the plan lock (path → level → plan → tabs)
        JpathDailyPlan plan = needsPlan ? dailyPlans.lockToday(path) : null;
        JpathUserLevel open = levels.findForUpdate(path.getId(), path.getOpenLevel())
                .orElseThrow(() -> new ApiException(ErrorCode.INTERNAL_ERROR));
        JpathStudySession s = switch (r.mode()) {
            case TODAY -> today(userId, plan, open, r);
            case EXTRA -> extra(userId, plan, open, r);
            case LOWER_LEVEL -> lowerLevel(userId, open, r);
            case BROWSE -> browse(userId, open, r);
            case NOTEBOOK -> notebook(userId, r);
        };
        return s;
    }

    private JpathStudySession today(Long userId, JpathDailyPlan plan, JpathUserLevel open,
            JpathSessionStartRequest r) {
        Map<JpathTab, JpathDailyTab> tabs = tabsOf(plan);
        Optional<JpathStudySession> existing = openTodaySessions(userId, plan).stream()
                .filter(s -> s.getTab().equals(r.tab().name())).findFirst();
        if (existing.isPresent()) {
            JpathStudySession cur = existing.get();
            if (staleTodaySession(userId, tabs, cur)) {
                cur.setStatus(COMPLETED);
                cur.setCompletedAt(clock.now());
                sessions.save(cur);
            } else {
                return moveUp(cur, r.startItemCode());
            }
        }
        LocalDateTime localNow = clock.localNow(userId);
        JpathSessionTab st = r.tab();

        Map<JpathTab, List<DueCard>> due = new EnumMap<>(JpathTab.class);
        Map<JpathTab, Integer> room = new EnumMap<>(JpathTab.class);
        List<String> grammarDue = List.of();
        for (JpathTab t : reviewTabs(st)) {
            JpathDailyTab row = tabs.get(t);
            if (row == null) {
                continue;
            }
            int left = Math.max(0, row.getReviewCap() - row.getReviewDone());
            room.put(t, left);
            // an item hidden since it was learned (level caps move it to Mở rộng) is not reviewed: no empty card
            List<JpathUserItem> dueRows = userItems.due(userId, JpathItemType.valueOf(t.name()), localNow,
                    PageRequest.of(0, DUE_PAGE)).stream().filter(this::stillVisible).toList();
            if (t == JpathTab.GRAMMAR) {
                grammarDue = dueRows.stream().limit(left).map(JpathUserItem::getItemCode).toList();
            } else {
                due.put(t, dueRows.stream().map(this::dueCard).toList());
            }
        }

        boolean skillDay = plan.getDayKind() == JpathDayKind.SKILL;
        Map<JpathTab, List<String>> newCodes = new EnumMap<>(JpathTab.class);
        List<KanaRowPlan> rows = List.of();
        JpathDailyTab kanaTab = tabs.get(JpathTab.KANA);
        int kanaRemaining = st == JpathSessionTab.COMBINED && plan.isKanaPhase() && kanaTab != null
                ? Math.max(0, dailyPlans.effectiveTarget(plan, kanaTab) - kanaTab.getNewDone())
                : 0;
        for (JpathTab t : newTabs(st, plan.isKanaPhase())) {
            JpathDailyTab row = tabs.get(t);
            int target = row == null || row.getDoneAt() != null ? 0 : dailyPlans.effectiveTarget(plan, row);
            int remaining = row == null || row.getDoneAt() != null ? 0 : Math.max(0, target - row.getNewDone());
            if (t == JpathTab.KANA) {
                rows = nextKanaRows(userId, remaining);
            } else {
                int carryCap = row != null && row.getDoneAt() == null && row.getCheckPassedAt() == null ? target
                        : remaining;
                List<String> carried = unfinished(userId, plan, t, carryCap);
                int freshLimit = Math.min(remaining, Math.max(0, carryCap - carried.size()));
                newCodes.put(t, mergeUnfinished(carried, carryCap, newCodes(userId, plan.getLevel(), t,
                        plan.isKanaPhase(), open.isPriorityMode(), freshLimit, kanaRemaining)));
            }
        }
        // Q8: an unfinished item brought back as a new card is not also asked as a review card
        for (Map.Entry<JpathTab, List<String>> e : newCodes.entrySet()) {
            Set<String> again = new HashSet<>(e.getValue());
            if (again.isEmpty()) continue;
            if (e.getKey() == JpathTab.GRAMMAR) {
                grammarDue = grammarDue.stream().filter(c -> !again.contains(c)).toList();
            } else if (due.containsKey(e.getKey())) {
                due.put(e.getKey(), due.get(e.getKey()).stream().filter(d -> !again.contains(d.code())).toList());
            }
        }
        // Plan 3 Task 16: Reading and Listening are skill sessions. QA 20/11: the day completion still waits for the
        // skill-day quiz (#25, bug 95) whenever the path has a quiz source, so the review round must offer it, else the
        // day can never be finished ("Ôn và quiz" opened an empty round)
        JpathDailyTab skillTab = tabs.get(JpathTab.SKILL);
        boolean skillQuizNeeded = skillDay && skillTab != null && skillTab.getCheckPassedAt() == null
                && (st == JpathSessionTab.COMBINED || st == JpathSessionTab.SKILL)
                && JpathPathRules.skillQuizSource(userItems, kanaRows, userId, plan.getLevel(), plan.isKanaPhase())
                        .isPresent();
        List<JpathQueueStep> q = JpathQueueBuilder.build(new JpathQueueInput(st, JpathSessionMode.TODAY,
                plan.getDayKind(), plan.isKanaPhase(), due, room, grammarDue, newCodes,
                practiceCodes(newCodes.getOrDefault(JpathTab.GRAMMAR, List.of())), rows, skillQuizNeeded));
        int cardsDone = reviewTabs(st).stream().filter(t -> t != JpathTab.GRAMMAR).map(tabs::get)
                .filter(java.util.Objects::nonNull).mapToInt(JpathDailyTab::getReviewDone).sum();
        q = JpathQueueBuilder.limitReviews(q, JpathDayRules.reviewLimit(plan.getDayKind()) - cardsDone);
        if (skillDay && skillQuizNeeded) {
            q = kanaRowFallback(userId, plan, q);
        }
        q = heroFirst(q, r.startItemCode());
        if (q.isEmpty()) {
            settleUnreachableTargets(userId, plan, tabs, st, newCodes);
            // nothing left today on this tab: answer with the last finished session instead of a new empty one
            Optional<JpathStudySession> done = sessions.findByUserIdAndStatusAndModeOrderByIdDesc(userId, COMPLETED,
                    JpathSessionMode.TODAY.name()).stream()
                    .filter(s -> plan.getId().equals(s.getPlanId()) && s.getTab().equals(st.name())).findFirst();
            if (done.isPresent()) {
                return done.get();
            }
        }
        return save(userId, plan.getId(), st, JpathSessionMode.TODAY, q);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private JpathDayCompletion dayCompletion;

    /**
     * Walkthrough 25/11: a day planned for 20 words where only 17 could still be queued (the rest learned or known
     * meanwhile) stayed "17/20" for ever and "Học hôm nay" opened nothing. When the queue is empty, a tab with new
     * items still owed and none to give is lowered to what was done, and the day is evaluated again.
     */
    private void settleUnreachableTargets(Long userId, JpathDailyPlan plan, Map<JpathTab, JpathDailyTab> tabs,
            JpathSessionTab st, Map<JpathTab, List<String>> newCodes) {
        if (plan.getAllDoneAt() != null || plan.getDayKind() != JpathDayKind.STUDY) return;
        JpathTab lowered = null;
        for (JpathTab t : newTabs(st, plan.isKanaPhase())) {
            JpathDailyTab row = tabs.get(t);
            if (t == JpathTab.KANA || row == null || row.getDoneAt() != null) continue;
            if (row.getNewDone() < row.getNewTarget() && newCodes.getOrDefault(t, List.of()).isEmpty()) {
                row.setNewTarget(row.getNewDone());
                dailyTabs.save(row);
                lowered = t;
            }
        }
        if (lowered != null && dayCompletion != null) {
            dailyTabs.flush();
            dayCompletion.evaluate(userId, plan, new ArrayList<>(tabs.values()), lowered, true);
        }
    }

    /** F65 (owner 11/11): extra sessions a tab allows before a passed weekly check (≈ one week ahead). */
    static final int EXTRA_BEFORE_CHECK = 7;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.jlptpath.repository.JpathCheckSetRepository checkSets;

    /** F135: questions a weekly check asks (jpath-parts.js / jpath-done.js send count 10). */
    static final int WEEKLY_CHECK_COUNT = 10;
    private static final com.fasterxml.jackson.databind.ObjectMapper ISSUE_JSON =
            new com.fasterxml.jackson.databind.ObjectMapper();

    /**
     * Learning far ahead needs proof: after {@link #EXTRA_BEFORE_CHECK} extra sessions, a weekly check at 80%+.
     * F135: only the weekly check counts (a free quiz of source WEEK asking {@link #WEEKLY_CHECK_COUNT}+ questions),
     * not a short quiz, a notebook quiz, a redo or a quiz of an easier level.
     */
    private void requireCheckBeforeMoreExtra(Long userId, JpathTab t) {
        if (jdbc == null || t == JpathTab.KANA) return;
        java.time.LocalDateTime since = lastWeeklyCheckPassed(userId, t);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM jpath_study_session s WHERE s.user_id = ? AND s.tab = ? "
                + "AND s.mode = 'EXTRA' AND s.started_at > ?", Integer.class, userId, t.name(),
                since == null ? java.time.LocalDateTime.of(1970, 1, 1, 0, 0) : since);
        if (n != null && n >= EXTRA_BEFORE_CHECK) throw new ApiException(ErrorCode.JPATH_EXTRA_CHECK_REQUIRED);
    }

    /** Submit time of the latest weekly check of {@code t} passed at 80%+; null when none. */
    private java.time.LocalDateTime lastWeeklyCheckPassed(Long userId, JpathTab t) {
        if (checkSets == null) return null;
        for (com.jlas.jlptpath.entity.JpathCheckSet c : checkSets
                .findTop50ByUserIdAndTabAndKindAndStatusAndScorePctGreaterThanEqualOrderBySubmittedAtDescIdDesc(userId,
                        t, com.jlas.jlptpath.enums.JpathCheckKind.FREE_QUIZ, "SUBMITTED",
                        java.math.BigDecimal.valueOf(80))) {
            if (c.getSubmittedAt() != null && weekly(c.getIssueJson())) {
                return c.getSubmittedAt();
            }
        }
        return null;
    }

    static boolean weekly(String issueJson) {
        if (issueJson == null) return false;
        try {
            com.fasterxml.jackson.databind.JsonNode issue = ISSUE_JSON.readTree(issueJson);
            return "WEEK".equals(issue.path("source").asText(null)) && !issue.hasNonNull("redoOf")
                    && issue.path("count").asInt(0) >= WEEKLY_CHECK_COUNT;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return false;
        }
    }

    private JpathStudySession extra(Long userId, JpathDailyPlan plan, JpathUserLevel open,
            JpathSessionStartRequest r) {
        JpathTab t = cardTab(r.tab());
        JpathDailyTab row = tabsOf(plan).get(t);
        if (row == null || row.getDoneAt() == null) {
            throw new ApiException(ErrorCode.JPATH_EXTRA_NOT_READY);
        }
        requireCheckBeforeMoreExtra(userId, t);
        Map<JpathTab, List<String>> newCodes = new EnumMap<>(JpathTab.class);
        List<KanaRowPlan> rows = List.of();
        if (t == JpathTab.KANA) {
            rows = limitKanaRows(userId, nextKanaRows(userId, r.count() == null ? KANA_ROWS_DEFAULT : r.count()));
        } else {
            int count = limitedExtraBrowseCount(userId, r.count() == null ? EXTRA_COUNT : r.count());
            newCodes.put(t, newCodes(userId, plan.getLevel(), t, plan.isKanaPhase(), open.isPriorityMode(),
                    count, 0));
        }
        return save(userId, plan.getId(), r.tab(), JpathSessionMode.EXTRA, newsQueue(r, newCodes, rows));
    }

    private JpathStudySession lowerLevel(Long userId, JpathUserLevel open, JpathSessionStartRequest r) {
        JpathTab t = sliderTab(r.tab());
        String level = level(r.level());
        if (level == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        int cmp = Integer.compare(levelNo(level), levelNo(open.getLevel()));
        if (cmp < 0) {
            throw new ApiException(ErrorCode.JPATH_LEVEL_LOCKED);
        }
        if (cmp == 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        requireReleased(level);
        Map<JpathTab, List<String>> newCodes = new EnumMap<>(JpathTab.class);
        newCodes.put(t, content.nextNewCodes(userId, level, JpathItemType.valueOf(t.name()),
                r.count() == null ? LIST_COUNT : r.count(), false, null));
        return save(userId, null, r.tab(), JpathSessionMode.LOWER_LEVEL, newsQueue(r, newCodes, List.of()));
    }

    private JpathStudySession browse(Long userId, JpathUserLevel open, JpathSessionStartRequest r) {
        JpathTab t = cardTab(r.tab());
        int count = r.count() == null ? LIST_COUNT : r.count();
        Map<JpathTab, List<String>> newCodes = new EnumMap<>(JpathTab.class);
        List<KanaRowPlan> rows = List.of();
        if (t == JpathTab.KANA) {
            List<KanaRowPlan> selected = r.startItemCode() == null
                    ? nextKanaRows(userId, r.count() == null ? KANA_ROWS_DEFAULT : r.count())
                    : List.of(kanaRowPlan(userId, kanaRowCode(r.startItemCode())));
            rows = limitKanaRows(userId, selected);
        } else {
            boolean relearn = isRelearnRequest(userId, t, r);
            String level = r.level() == null ? open.getLevel() : level(r.level());
            if (level == null) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED);
            }
            if (levelNo(level) < levelNo(open.getLevel())) {
                throw new ApiException(ErrorCode.JPATH_LEVEL_LOCKED);
            }
            requireReleased(level);
            List<String> codes = browseCodes(userId, level, t, r, count);
            // owner 15/12: today's own words (the direct check) are not studying ahead, so they take no allowance
            // a passed path is in review: no daily allowance there
            if (!relearn && open.getStage() != JpathStage.PASSED && (codes.isEmpty() || !todayLessonKeys(userId).containsAll(codes.stream()
                    .map(c -> extraBrowseKey(JpathItemType.valueOf(t.name()), c)).toList()))) {
                int allowed = limitedExtraBrowseCount(userId, count);
                codes = codes.subList(0, Math.min(allowed, codes.size()));
            }
            newCodes.put(t, codes);
        }
        return save(userId, null, r.tab(), JpathSessionMode.BROWSE, newsQueue(r, newCodes, rows));
    }

    /**
     * F136: BROWSE and EXTRA share a daily allowance. Already learned items in an open round do not reserve another
     * slot; unfinished NEW cards reserve one so opening another tab/session cannot exceed the account-wide limit.
     */
    private int limitedExtraBrowseCount(Long userId, int requested) {
        int available = Math.max(0, EXTRA_BROWSE_DAILY_LIMIT - extraBrowseItemsInUse(userId));
        if (available == 0) {
            throw new ApiException(ErrorCode.JPATH_EXTRA_DAILY_LIMIT_REACHED);
        }
        return Math.min(requested, available);
    }

    private List<KanaRowPlan> limitKanaRows(Long userId, List<KanaRowPlan> requested) {
        if (requested.isEmpty()) {
            return requested;
        }
        int available = Math.max(0, EXTRA_BROWSE_DAILY_LIMIT - extraBrowseItemsInUse(userId));
        List<KanaRowPlan> allowed = new ArrayList<>();
        for (KanaRowPlan row : requested) {
            int size = row.kanaCodes().size();
            if (size > available) {
                if (allowed.isEmpty()) {
                    throw new ApiException(ErrorCode.JPATH_EXTRA_DAILY_LIMIT_REACHED);
                }
                break;
            }
            allowed.add(row);
            available -= size;
        }
        return allowed;
    }

    private int extraBrowseItemsInUse(Long userId) {
        Set<String> used = new HashSet<>();
        java.time.LocalDate studyDay = clock.today(userId);
        if (jdbc != null) {
            List<Map<String, Object>> started = jdbc.queryForList("""
                    SELECT DISTINCT e.item_type, e.item_code
                    FROM jpath_study_event e
                    JOIN jpath_study_session s ON s.id = e.session_id
                    WHERE e.user_id = ? AND e.study_day = ? AND e.action = 'FIRST_RATE'
                      AND s.mode IN ('EXTRA', 'BROWSE')
                      AND e.id = (
                        SELECT MIN(first_event.id) FROM jpath_study_event first_event
                        WHERE first_event.user_id = e.user_id AND first_event.item_type = e.item_type
                          AND first_event.item_code = e.item_code AND first_event.study_day = e.study_day
                          AND first_event.action = 'FIRST_RATE'
                      )
                    """, userId, studyDay);
            for (Map<String, Object> row : started) {
                JpathItemType type = JpathItemType.valueOf(String.valueOf(row.get("item_type")));
                String code = String.valueOf(row.get("item_code"));
                userItems.findByUserIdAndItemTypeAndItemCode(userId, type, code).ifPresent(item -> {
                    if (item.getFirstLearnedAt() != null && studyDay.equals(item.getFirstLearnedAt().toLocalDate())) {
                        used.add(extraBrowseKey(type, code));
                    }
                });
            }
        }
        for (String mode : List.of(JpathSessionMode.EXTRA.name(), JpathSessionMode.BROWSE.name())) {
            for (JpathStudySession session : sessions.findByUserIdAndStatusAndModeOrderByIdDesc(userId, OPEN, mode)) {
                if (session.getStartedAt() == null || !studyDay.equals(session.getStartedAt()
                        .atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                        .withZoneSameInstant(clock.zone(userId)).toLocalDate())) {
                    continue;
                }
                List<JpathQueueStep> queue = parse(session.getQueueJson());
                int from = Math.max(0, session.getPosition() == null ? 0 : session.getPosition());
                for (int i = from; i < queue.size(); i++) {
                    JpathQueueStep step = queue.get(i);
                    if (step.kind() != JpathStepKind.NEW || step.repeat() || step.itemType() == null
                            || step.itemCode() == null) {
                        continue;
                    }
                    Optional<JpathUserItem> row = userItems.findByUserIdAndItemTypeAndItemCode(userId,
                            step.itemType(), step.itemCode());
                    if (row.isEmpty() || row.get().getFirstLearnedAt() == null
                            && row.get().getState() != JpathItemState.KNOWN) {
                        used.add(extraBrowseKey(step.itemType(), step.itemCode()));
                    }
                }
            }
        }
        used.removeAll(todayLessonKeys(userId));
        return used.size();
    }

    /** New items the learner's own lesson of today asks for. */
    private Set<String> todayLessonKeys(Long userId) {
        Set<String> keys = new HashSet<>();
        java.time.LocalDate studyDay = clock.today(userId);
        for (String status : List.of(OPEN, COMPLETED)) {
            for (JpathStudySession session : sessions.findByUserIdAndStatusAndModeOrderByIdDesc(userId, status,
                    JpathSessionMode.TODAY.name())) {
                if (session.getStartedAt() == null || !studyDay.equals(session.getStartedAt()
                        .atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                        .withZoneSameInstant(clock.zone(userId)).toLocalDate())) {
                    continue;
                }
                for (JpathQueueStep step : parse(session.getQueueJson())) {
                    if (step.kind() == JpathStepKind.NEW && step.itemType() != null && step.itemCode() != null) {
                        keys.add(extraBrowseKey(step.itemType(), step.itemCode()));
                    }
                }
            }
        }
        return keys;
    }

    private static String extraBrowseKey(JpathItemType type, String code) {
        return type.name() + '\u001f' + code;
    }

    private JpathStudySession notebook(Long userId, JpathSessionStartRequest r) {
        List<JpathTab> tabs = switch (r.tab()) {
            case VOCAB -> List.of(JpathTab.VOCAB);
            case KANJI -> List.of(JpathTab.KANJI);
            case COMBINED -> List.of(JpathTab.VOCAB, JpathTab.KANJI);
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED);
        };
        Map<JpathTab, List<DueCard>> due = new EnumMap<>(JpathTab.class);
        for (JpathTab t : tabs) {
            due.put(t, userItems.findByUserIdAndItemType(userId, JpathItemType.valueOf(t.name())).stream()
                    .filter(i -> i.getState() == JpathItemState.NOTEBOOK).filter(this::stillVisible)
                    .map(this::dueCard).toList());
        }
        List<JpathQueueStep> q = JpathQueueBuilder.build(new JpathQueueInput(r.tab(), JpathSessionMode.NOTEBOOK,
                null, false, due, null, null, null, null, null, false));
        return save(userId, null, r.tab(), JpathSessionMode.NOTEBOOK, q);
    }

    // ---- start helpers -------------------------------------------------------------------------------------

    private Map<JpathTab, JpathDailyTab> tabsOf(JpathDailyPlan plan) {
        Map<JpathTab, JpathDailyTab> out = new EnumMap<>(JpathTab.class);
        dailyTabs.findForUpdateByPlanId(plan.getId()).forEach(t -> out.put(t.getTab(), t));
        return out;
    }

    /** Open TODAY sessions of {@code plan}, newest first. */
    private List<JpathStudySession> openTodaySessions(Long userId, JpathDailyPlan plan) {
        return sessions.findByUserIdAndStatusAndModeOrderByIdDesc(userId, OPEN, JpathSessionMode.TODAY.name())
                .stream().filter(s -> plan.getId().equals(s.getPlanId())).toList();
    }

    /** Resume: a start item still after the position becomes the current step. */
    private JpathStudySession moveUp(JpathStudySession s, String code) {
        if (code == null) {
            return s;
        }
        List<JpathQueueStep> q = parse(s.getQueueJson());
        int first = indexOf(q, code);
        if (first > s.getPosition()) {
            s.setQueueJson(write(JpathQueueBuilder.moveToPosition(q, code, s.getPosition())));
        }
        return s;
    }

    /** TODAY: the start item (a hero card) moves to the front of its tab's new items. */
    private static List<JpathQueueStep> heroFirst(List<JpathQueueStep> q, String code) {
        if (code == null) {
            return q;
        }
        int at = indexOf(q, code);
        if (at < 0 || q.get(at).kind() != JpathStepKind.NEW) {
            return q;
        }
        JpathTab tab = q.get(at).tab();
        for (int i = 0; i < at; i++) {
            if (q.get(i).kind() == JpathStepKind.NEW && q.get(i).tab() == tab) {
                return JpathQueueBuilder.moveToPosition(q, code, i);
            }
        }
        return q;
    }

    private static int indexOf(List<JpathQueueStep> q, String code) {
        for (int i = 0; i < q.size(); i++) {
            if (Objects.equals(q.get(i).itemCode(), code)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Policy #25 on a skill day ({@link JpathPathRules#skillQuizSource}): source KANA_ROW → the quiz step is a
     * KANA_ROW check over the passed rows (item code null, tab SKILL); a V/K/G source keeps the FREE_QUIZ step.
     */
    private List<JpathQueueStep> kanaRowFallback(Long userId, JpathDailyPlan plan, List<JpathQueueStep> q) {
        if (JpathPathRules.skillQuizSource(userItems, kanaRows, userId, plan.getLevel(), plan.isKanaPhase())
                .filter(src -> src == JpathPathRules.SkillQuizSource.KANA_ROW).isEmpty()) {
            return q;
        }
        List<JpathQueueStep> out = new ArrayList<>(q.size());
        for (JpathQueueStep s : q) {
            out.add(s.checkKind() == JpathCheckKind.FREE_QUIZ
                    ? new JpathQueueStep(s.step(), JpathStepKind.MICRO_CHECK, JpathTab.SKILL, null, null,
                            JpathCheckKind.KANA_ROW, null, false)
                    : s);
        }
        return out;
    }

    private JpathQueueInput.DueCard dueCard(JpathUserItem i) {
        return new DueCard(i.getItemType(), i.getItemCode(), i.getState() == JpathItemState.NOTEBOOK, states.hard(i),
                states.retypeDue(i), i.getNextReviewAt());
    }

    private static List<JpathTab> reviewTabs(JpathSessionTab tab) {
        return switch (tab) {
            case COMBINED, SKILL -> CARD_TABS;
            default -> List.of(JpathTab.valueOf(tab.name()));
        };
    }

    private static List<JpathTab> newTabs(JpathSessionTab tab, boolean kanaPhase) {
        return switch (tab) {
            case COMBINED -> kanaPhase ? List.of(JpathTab.KANA, JpathTab.VOCAB) : SLIDER_TABS;
            case SKILL -> List.of();
            default -> List.of(JpathTab.valueOf(tab.name()));
        };
    }

    /**
     * [JLAS-W0108] F148: Next new codes of a V/K/G tab (codes with a learner row are never picked). Kana-phase
     * vocabulary in COMBINED mode includes words written with today's remaining planned kana rows (studied first in the
     * queue), whereas SPLIT VOCAB-only uses {@link JpathContentReader#learnedKana} until those rows are completed.
     */
    private List<String> newCodes(Long userId, String level, JpathTab tab, boolean kanaPhase, boolean priorityMode,
            int limit, int plannedKanaRows) {
        if (limit <= 0) {
            return List.of();
        }
        if (tab == JpathTab.VOCAB && kanaPhase) {
            Set<String> kana = plannedKanaRows > 0
                    ? content.learnedOrPlannedKana(userId, plannedKanaRows)
                    : content.learnedKana(userId);
            return content.nextKanaOnlyVocab(userId, level, limit, kana);
        }
        return content.nextNewCodes(userId, level, JpathItemType.valueOf(tab.name()), limit, priorityMode, null);
    }

    /**
     * Q8 (owner 24/11): a study day counts only once its check is passed. Items of an earlier day that were learned
     * but never passed their check come first today and take places of today's new items, so the day's minutes stay
     * the same and nothing new comes before the unfinished part. Not in the kana stage (its own row order).
     */
    private List<String> unfinished(Long userId, JpathDailyPlan plan, JpathTab t, int limit) {
        if (limit <= 0 || plan.isKanaPhase() || plan.getDayKind() != JpathDayKind.STUDY) {
            return List.of();
        }
        // Include items started earlier today (e.g. via Flashcard Recall) whose MICRO_CHECK is still pending.
        LocalDateTime cutoff = clock.localNow(userId).plusSeconds(1);
        return userItems.unfinishedBefore(userId, JpathItemType.valueOf(t.name()), plan.getLevel(), cutoff,
                PageRequest.of(0, limit));
    }

    /** True when another session or check has already finished a tab or moved remaining NEW/check steps in {@code s}. */
    private boolean staleTodaySession(Long userId, Map<JpathTab, JpathDailyTab> tabs, JpathStudySession s) {
        List<JpathQueueStep> q = parse(s.getQueueJson());
        int pos = Math.max(0, s.getPosition() == null ? 0 : s.getPosition());
        if (pos >= q.size()) {
            return true;
        }
        Map<JpathTab, Integer> passedInSession = new EnumMap<>(JpathTab.class);
        for (int i = 0; i < pos; i++) {
            JpathQueueStep doneStep = q.get(i);
            if (doneStep.kind() == JpathStepKind.NEW && !doneStep.repeat() && doneStep.tab() != null) {
                passedInSession.merge(doneStep.tab(), 1, Integer::sum);
            }
        }
        List<JpathQueueStep> rest = q.subList(pos, q.size());
        Map<String, JpathUserItem> rows = rowsOf(userId, rest);
        for (JpathQueueStep step : rest) {
            JpathDailyTab tab = step.tab() == null ? null : tabs.get(step.tab());
            if (tab != null && tab.getDoneAt() != null && (step.kind() == JpathStepKind.NEW || step.kind() == JpathStepKind.MICRO_CHECK)) {
                return true;
            }
            if (tab != null && tab.getCheckPassedAt() != null && step.kind() == JpathStepKind.MICRO_CHECK) {
                return true;
            }
            if (tab != null && step.tab() != JpathTab.KANA && step.kind() == JpathStepKind.NEW && !step.repeat()
                    && tab.getNewDone() > passedInSession.getOrDefault(step.tab(), 0)) {
                return true;
            }
            if (step.kind() == JpathStepKind.NEW && !step.repeat() && step.itemType() != null && step.itemCode() != null) {
                JpathUserItem row = rows.get(key(step.itemType(), step.itemCode()));
                if (row != null && (row.getCountedAt() != null || row.getState() == JpathItemState.KNOWN)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> mergeUnfinished(List<String> carried, int limit, List<String> fresh) {
        if (carried.isEmpty()) {
            return fresh;
        }
        List<String> out = new ArrayList<>(carried);
        for (String c : fresh) {
            if (out.size() >= limit) break;
            if (!out.contains(c)) out.add(c);
        }
        return out;
    }

    /** Patterns with a visible ORDER and a visible FILL exercise get the GRAMMAR_PRACTICE step. */
    private Set<String> practiceCodes(List<String> grammarCodes) {
        Set<String> out = new HashSet<>();
        for (String code : grammarCodes) {
            if (!content.questions(code, ORDER_BANK).isEmpty() && !content.questions(code, FILL_BANK).isEmpty()) {
                out.add(code);
            }
        }
        return out;
    }

    /** The next {@code n} kana rows not passed yet (teaching order) with their kana that have no learner row. */
    private List<KanaRowPlan> nextKanaRows(Long userId, int n) {
        if (n <= 0) {
            return List.of();
        }
        Map<String, List<JpathKana>> byRow = kanaByRow();
        Map<String, JpathUserItem> started = kanaRowsOf(userId);
        List<KanaRowPlan> out = new ArrayList<>(n);
        for (JpathKanaRow row : kanaRows.findAll(Sort.by("sortOrder"))) {
            List<JpathKana> kana = byRow.getOrDefault(row.getCode(), List.of());
            boolean passed = !kana.isEmpty() && kana.stream().allMatch(k -> started.containsKey(k.getCode())
                    && started.get(k.getCode()).getCountedAt() != null);
            if (kana.isEmpty() || passed) {
                continue;
            }
            out.add(new KanaRowPlan(row.getCode(), unstarted(kana, started)));
            if (out.size() == n) {
                break;
            }
        }
        return out;
    }

    private KanaRowPlan kanaRowPlan(Long userId, String rowCode) {
        List<JpathKana> kana = kanaByRow().getOrDefault(rowCode, List.of());
        if (kana.isEmpty()) {
            throw new ApiException(ErrorCode.JPATH_ITEM_NOT_FOUND);
        }
        return new KanaRowPlan(rowCode, unstarted(kana, kanaRowsOf(userId)));
    }

    /** {@code HR-…}/{@code KR-…} as given; a kana code ({@code H-ka}) → its row. */
    private String kanaRowCode(String code) {
        if (code.startsWith("HR-") || code.startsWith("KR-")) {
            return kanaRows.findById(code).map(JpathKanaRow::getCode)
                    .orElseThrow(() -> new ApiException(ErrorCode.JPATH_ITEM_NOT_FOUND));
        }
        return content.kanaItem(code).map(JpathKana::getRowCode)
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_ITEM_NOT_FOUND));
    }

    private Map<String, List<JpathKana>> kanaByRow() {
        Map<String, List<JpathKana>> out = new LinkedHashMap<>();
        content.kana(null).forEach(k -> out.computeIfAbsent(k.getRowCode(), x -> new ArrayList<>()).add(k));
        return out;
    }

    private Map<String, JpathUserItem> kanaRowsOf(Long userId) {
        return userItems.findByUserIdAndItemType(userId, JpathItemType.KANA).stream()
                .collect(Collectors.toMap(JpathUserItem::getItemCode, Function.identity(), (a, b) -> a));
    }

    private static List<String> unstarted(List<JpathKana> kana, Map<String, JpathUserItem> started) {
        return kana.stream().map(JpathKana::getCode).filter(c -> !started.containsKey(c)).toList();
    }

    private boolean isRelearnRequest(Long userId, JpathTab t, JpathSessionStartRequest r) {
        if (r.startItemCode() == null || r.topicKey() != null || r.unitNo() != null) {
            return false;
        }
        return userItems.findByUserIdAndItemTypeAndItemCode(userId, JpathItemType.valueOf(t.name()), r.startItemCode())
                .filter(i -> i.getFirstLearnedAt() != null || i.getState() == JpathItemState.KNOWN)
                .isPresent();
    }

    /**
     * BROWSE codes: new items of the topic (words) or unit (grammar) by sort order, or a relearn slice starting from
     * an already-learned item in that day/group; unstarted single items return only themselves.
     */
    private List<String> browseCodes(Long userId, String level, JpathTab t, JpathSessionStartRequest r, int count) {
        JpathItemType type = JpathItemType.valueOf(t.name());
        String start = r.startItemCode();
        if (start != null) {
            requireLearnable(type, start);
        }
        Set<String> rows = new HashSet<>(userItems.findCodesByUserIdAndItemType(userId, type));
        if (start != null && r.topicKey() == null && r.unitNo() == null && rows.contains(start)) {
            return relearnBrowseCodes(userId, level, type, start, count);
        }
        List<String> codes;
        if (t == JpathTab.VOCAB && r.topicKey() != null) {
            codes = content.visibleVocabulary(level).stream()
                    .filter(v -> r.topicKey().equals(v.getTopicKey()) && content.learnable(v))
                    .map(JpathVocabulary::getCode).toList();
        } else if (t == JpathTab.GRAMMAR && r.unitNo() != null) {
            Map<String, Integer> checks = content.visibleCheckCounts(level);
            codes = content.visibleGrammar(level).stream()
                    .filter(g -> r.unitNo().equals(g.getUnitNo())
                            && content.learnable(g, checks.getOrDefault(g.getCode(), 0)))
                    .map(JpathGrammar::getCode).toList();
        } else if (start != null) {
            // owner 27/11: "Học trước phần này" on the map sends the part's first item; take the part's items in
            // map order from there (JpathPartsService uses the same learnable order), not that single item
            List<String> ordered = content.waitingFirst(userId, type,
                    content.learnableOrderedCodes(level, type, false));
            int at = ordered.indexOf(start);
            codes = at < 0 ? List.of(start) : ordered.subList(at, Math.min(ordered.size(), at + count + rows.size()));
        } else {
            return content.nextNewCodes(userId, level, type, count, false, null);
        }
        List<String> out = new ArrayList<>();
        if (start != null && !rows.contains(start)) {
            out.add(start);
        }
        for (String c : codes) {
            if (out.size() >= count) {
                break;
            }
            if (!rows.contains(c) && !c.equals(start)) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * Relearns up to {@code count} already-learned items of the part containing {@code start}, ordered identically to
     * {@link JpathPartsService}: items learned on the same study day (or undated KNOWN items), starting at {@code start}.
     */
    private List<String> relearnBrowseCodes(Long userId, String level, JpathItemType type, String start, int count) {
        Optional<JpathUserItem> startRow = userItems.findByUserIdAndItemTypeAndItemCode(userId, type, start);
        if (startRow.isEmpty()) {
            return List.of(start);
        }
        LocalDateTime startLearned = startRow.get().getFirstLearnedAt() != null
                ? startRow.get().getFirstLearnedAt() : startRow.get().getCountedAt();
        LocalDate partDay = startLearned != null ? startLearned.toLocalDate() : null;
        List<JpathUserItem> sameGroup = userItems.findByUserIdAndItemType(userId, type).stream()
                .filter(u -> (u.getLevel() == null || level.equals(u.getLevel())) && stillVisible(u))
                .filter(u -> {
                    LocalDateTime at = u.getFirstLearnedAt() != null ? u.getFirstLearnedAt() : u.getCountedAt();
                    if (partDay != null) {
                        return at != null && at.toLocalDate().equals(partDay);
                    }
                    return at == null && u.getState() == JpathItemState.KNOWN;
                })
                .sorted(Comparator.comparing((JpathUserItem u) -> u.getFirstLearnedAt() != null
                                ? u.getFirstLearnedAt() : u.getCountedAt(),
                        Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(u -> u.getId() == null ? 0L : u.getId()))
                .toList();
        List<String> codes = sameGroup.stream().map(JpathUserItem::getItemCode).toList();
        int idx = codes.indexOf(start);
        if (idx < 0) {
            return List.of(start);
        }
        return codes.subList(idx, Math.min(codes.size(), idx + count));
    }

    private boolean stillVisible(JpathUserItem i) {
        String code = i.getItemCode();
        return code != null && switch (i.getItemType()) {
            case VOCAB -> content.vocab(code).isPresent();
            case KANJI -> content.kanji(code).isPresent();
            case GRAMMAR -> content.grammar(code).isPresent();
            case KANA -> content.kanaItem(code).isPresent();
        };
    }

    private void requireLearnable(JpathItemType type, String code) {
        boolean learnable = switch (type) {
            case VOCAB -> content.learnable(content.vocab(code).orElseThrow(JpathStudyServiceImpl::itemNotFound));
            case KANJI -> content.learnable(content.kanji(code).orElseThrow(JpathStudyServiceImpl::itemNotFound));
            case GRAMMAR -> content.learnable(content.grammar(code).orElseThrow(JpathStudyServiceImpl::itemNotFound),
                    content.questions(code, JpathContentReader.CHECK_BANK).size());
            case KANA -> content.kanaItem(code).isPresent();
        };
        if (!learnable) {
            throw new ApiException(ErrorCode.JPATH_CONTENT_NOT_LEARNABLE);
        }
    }

    private List<JpathQueueStep> newsQueue(JpathSessionStartRequest r, Map<JpathTab, List<String>> newCodes,
            List<KanaRowPlan> rows) {
        Set<String> practice = practiceCodes(newCodes.getOrDefault(JpathTab.GRAMMAR, List.of()));
        return JpathQueueBuilder.build(new JpathQueueInput(r.tab(), r.mode(), null, false, null, null, null, newCodes,
                practice, rows, false));
    }

    /** An empty queue is stored COMPLETED at once. */
    private JpathStudySession save(Long userId, Long planId, JpathSessionTab tab, JpathSessionMode mode,
            List<JpathQueueStep> q) {
        boolean empty = q.isEmpty();
        return sessions.save(JpathStudySession.builder().userId(userId).planId(planId).tab(tab.name())
                .mode(mode.name()).status(empty ? COMPLETED : OPEN).queueJson(write(q)).position(0).total(q.size())
                .startedAt(clock.now()).completedAt(empty ? clock.now() : null).build());
    }

    private static JpathTab cardTab(JpathSessionTab tab) {
        return switch (tab) {
            case VOCAB, KANJI, GRAMMAR, KANA -> JpathTab.valueOf(tab.name());
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED);
        };
    }

    private static JpathTab sliderTab(JpathSessionTab tab) {
        return switch (tab) {
            case VOCAB, KANJI, GRAMMAR -> JpathTab.valueOf(tab.name());
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED);
        };
    }

    /** N1..N5 (any case) upper-cased, otherwise null. */
    private static String level(String level) {
        if (level == null) {
            return null;
        }
        String l = level.trim().toUpperCase(Locale.ROOT);
        return l.matches("N[1-5]") ? l : null;
    }

    /** 5 for N5 … 1 for N1: a larger number is a lower (easier) level. */
    private static int levelNo(String level) {
        return level.charAt(1) - '0';
    }

    private void requireReleased(String level) {
        if (!catalog.isReleased(level)) {
            throw new ApiException(ErrorCode.JPATH_LEVEL_NOT_RELEASED);
        }
    }

    private static ApiException itemNotFound() {
        return new ApiException(ErrorCode.JPATH_ITEM_NOT_FOUND);
    }

    // ---- reads ---------------------------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<JpathSessionView> current(Long userId, JpathTab tab) {
        Optional<JpathDailyPlan> plan = plans.findByUserIdAndStudyDay(userId, clock.today(userId));
        if (plan.isEmpty()) {
            return Optional.empty();
        }
        return openTodaySessions(userId, plan.get()).stream()
                .filter(s -> tab == null || s.getTab().equals(tab.name())
                        || s.getTab().equals(JpathSessionTab.COMBINED.name()))
                .findFirst()
                .map(s -> view(userId, s));
    }

    @Override
    @Transactional(readOnly = true)
    public JpathSessionView get(Long userId, Long sessionId) {
        JpathStudySession s = sessionId == null ? null : sessions.findByIdAndUserId(sessionId, userId).orElse(null);
        if (s == null) {
            throw new ApiException(ErrorCode.JPATH_SESSION_NOT_FOUND);
        }
        return view(userId, s);
    }

    // ---- events --------------------------------------------------------------------------------------------

    /**
     * Same lock contract as {@link #start}: the session's owner is checked first (another learner's id → not found,
     * nothing written), today's plan is made to exist outside the writer transaction, then
     * {@link JpathStudyEventApplier} takes path → level → plan → tabs → session in one transaction.
     */
    @Override
    public JpathEventBatchResult applyEvents(Long userId, Long sessionId, JpathStudyEventBatch batch) {
        if (sessionId == null || sessions.findByIdAndUserId(sessionId, userId).isEmpty()) {
            throw new ApiException(ErrorCode.JPATH_SESSION_NOT_FOUND);
        }
        if (batch == null || batch.events() == null || batch.events().isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        dailyPlans.ensurePlanExists(userId);
        JpathStudyEventApplier.Applied applied = tx.execute(status -> eventApplier.apply(userId, sessionId, batch));
        // like start(): the card view is built after the writer transaction committed
        return new JpathEventBatchResult(applied.outcomes(), readTx.execute(status -> view(userId,
                applied.session())));
    }

    // ---- view ----------------------------------------------------------------------------------------------

    JpathSessionView view(Long userId, JpathStudySession s) {
        List<JpathQueueStep> q = parse(s.getQueueJson());
        int position = Math.max(0, Math.min(s.getPosition(), q.size()));
        // a long review run is drawn from /flashcards/review: only the next card is built, in case it is done one by one
        int ahead = JpathReviewFlashcardService.reviewRun(q, position).size() <= 5 ? UPCOMING : 1;
        int end = Math.min(q.size(), position + 1 + ahead);
        List<JpathQueueStep> shown = q.subList(position, end);
        Map<String, JpathUserItem> rows = rowsOf(userId, shown);
        LocalDateTime localNow = clock.localNow(userId);
        JpathCardView current = position < q.size() ? card(userId, q.get(position), rows, localNow) : null;
        List<JpathCardView> upcoming = new ArrayList<>(Math.max(0, end - position - 1));
        for (int i = position + 1; i < end; i++) {
            upcoming.add(card(userId, q.get(i), rows, localNow));
        }
        return new JpathSessionView(s.getId(), JpathSessionTab.valueOf(s.getTab()),
                JpathSessionMode.valueOf(s.getMode()), s.getStatus(), position, q.size(), minutesLeft(q, position),
                segments(q, position), current, upcoming);
    }

    private Map<String, JpathUserItem> rowsOf(Long userId, List<JpathQueueStep> steps) {
        Map<JpathItemType, Set<String>> codes = new EnumMap<>(JpathItemType.class);
        for (JpathQueueStep st : steps) {
            if (st.itemType() != null && st.itemCode() != null && isCard(st)) {
                codes.computeIfAbsent(st.itemType(), x -> new HashSet<>()).add(st.itemCode());
            }
        }
        Map<String, JpathUserItem> out = new HashMap<>();
        codes.forEach((type, set) -> userItems.findByUserIdAndItemTypeAndItemCodeIn(userId, type, set)
                .forEach(i -> out.put(key(type, i.getItemCode()), i)));
        return out;
    }

    private static String key(JpathItemType type, String code) {
        return type.name() + ':' + code;
    }

    private static boolean isCard(JpathQueueStep st) {
        return st.kind() == JpathStepKind.NEW || st.kind() == JpathStepKind.REVIEW
                || st.kind() == JpathStepKind.RETYPE;
    }

    private JpathCardView card(Long userId, JpathQueueStep st, Map<String, JpathUserItem> rows,
            LocalDateTime localNow) {
        if (!isCard(st) || st.itemType() == null || st.itemCode() == null) {
            return new JpathCardView(st.itemType(), st.itemCode(), st.kind(), st.repeat(), false, false, null, null,
                    null, null, null, null, null, List.of(), null, false, List.of(), List.of(), List.of(), null, null,
                    null, null, null, st.checkKind(), st.checkToken());
        }
        JpathUserItem row = rows.get(key(st.itemType(), st.itemCode()));
        boolean hard = row != null && states.hard(row);
        boolean notebook = row != null && row.getState() == JpathItemState.NOTEBOOK;
        boolean retype = st.kind() == JpathStepKind.RETYPE;
        Map<JpathRating, Integer> intervals = st.itemType() == JpathItemType.GRAMMAR ? null
                : JpathSrsPolicy.previewDays(srsState(row), st.kind() == JpathStepKind.NEW, localNow);
        Optional<JpathItemDetailView> found = itemService.detailIfVisible(userId, st.itemType(), st.itemCode());
        if (found.isEmpty()) {
            // hidden after the queue was frozen (#22): the step stays, with no content (expression null)
            return new JpathCardView(st.itemType(), st.itemCode(), st.kind(), st.repeat(), notebook, hard, null,
                    null, null, null, null, null, null, List.of(), null, false, List.of(), List.of(), List.of(), null,
                    intervals, null, null, null, null, null);
        }
        JpathItemDetailView d = found.get();
        return new JpathCardView(st.itemType(), st.itemCode(), st.kind(), st.repeat(), notebook, hard, d.level(),
                d.expression(), retype ? null : d.reading(), retype ? null : d.romaji(), d.meaning(), d.wordType(),
                d.topic(), examples(d.examples(), hard, retype), retype ? null : d.mnemonic(),
                !retype && hard && d.mnemonic() != null,
                d.compounds(), d.kanjiInWord(), hard ? d.confusables() : List.of(), retype ? null : d.audioUrl(),
                intervals, d.kanji(), d.grammar(), d.kana(), null, null);
    }

    /** MAIN examples, plus the first EXTRA one for a hard card; RETYPE drops furigana and audio (the answer). */
    private static List<JpathExampleView> examples(List<JpathExampleView> all, boolean hard, boolean retype) {
        List<JpathExampleView> out = new ArrayList<>();
        boolean extraTaken = false;
        for (JpathExampleView e : all == null ? List.<JpathExampleView>of() : all) {
            boolean main = "MAIN".equals(e.role());
            if (!main && (!hard || extraTaken)) {
                continue;
            }
            extraTaken |= !main;
            out.add(retype ? new JpathExampleView(e.code(), e.role(), e.ja(), null, e.vi(), null) : e);
        }
        return out;
    }

    private static SrsUtil.State srsState(JpathUserItem row) {
        return row == null ? new SrsUtil.State(0, 0, null, null)
                : SrsUtil.State.of(row.getRepetitions(), row.getIntervalDays(), row.getEasiness(),
                        row.getNextReviewAt());
    }

    /**
     * Segments of the queue in order of first appearance: REVIEW (reviews, retypes, the grammar review),
     * SKILL_QUIZ (skill-day check), otherwise the step's tab; done = steps before {@code position}. Owner 23/11: KANA
     * counts kana rows (its KANA_ROW checks), the unit of the path page ("Chữ cái 1/4 hàng"), not the letters.
     */
    static List<JpathCombinedStep> segments(List<JpathQueueStep> q, int position) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (int i = 0; i < q.size(); i++) {
            String seg = segment(q.get(i));
            int[] c = counts.computeIfAbsent(seg, x -> new int[2]);
            if ("KANA".equals(seg) && q.get(i).checkKind() != JpathCheckKind.KANA_ROW) {
                continue;
            }
            c[1]++;
            if (i < position) {
                c[0]++;
            }
        }
        List<JpathCombinedStep> out = new ArrayList<>(counts.size());
        boolean activeGiven = false;
        for (Map.Entry<String, int[]> e : counts.entrySet()) {
            boolean complete = e.getValue()[0] >= e.getValue()[1];
            boolean active = !complete && !activeGiven;
            activeGiven |= active;
            out.add(new JpathCombinedStep(e.getKey(), e.getValue()[0], e.getValue()[1], complete, active));
        }
        return out;
    }

    private static String segment(JpathQueueStep st) {
        if (st.kind() == JpathStepKind.REVIEW || st.kind() == JpathStepKind.RETYPE
                || st.checkKind() == JpathCheckKind.GRAMMAR_REVIEW) {
            return "REVIEW";
        }
        if (st.tab() == JpathTab.SKILL || st.checkKind() == JpathCheckKind.FREE_QUIZ) {
            return "SKILL_QUIZ";
        }
        return st.tab().name();
    }

    /**
     * ceil(Σ steps from {@code position}): NEW word 0.6, kanji 1.25, pattern 4.0, kana 6.0 / row size (#1);
     * review, retype and repeated card 0.15; checks 0.
     */
    private int minutesLeft(List<JpathQueueStep> q, int position) {
        double total = 0;
        Map<String, Integer> rowSize = null;
        Map<String, String> rowOf = null;
        for (int i = position; i < q.size(); i++) {
            JpathQueueStep st = q.get(i);
            if (!isCard(st)) {
                continue;
            }
            if (st.kind() != JpathStepKind.NEW || st.repeat()) {
                total += MIN_REVIEW;
                continue;
            }
            switch (st.tab()) {
                case VOCAB -> total += MIN_VOCAB;
                case KANJI -> total += MIN_KANJI;
                case GRAMMAR -> total += MIN_GRAMMAR;
                case KANA -> {
                    if (rowSize == null) {
                        List<JpathKana> all = content.kana(null);
                        rowSize = all.stream().collect(Collectors.toMap(JpathKana::getRowCode, k -> 1, Integer::sum));
                        rowOf = all.stream().collect(Collectors.toMap(JpathKana::getCode, JpathKana::getRowCode,
                                (a, b) -> a));
                    }
                    int size = rowSize.getOrDefault(rowOf.get(st.itemCode()), 0);
                    total += size > 0 ? MIN_KANA_ROW / size : MIN_KANA_ROW;
                }
                default -> { }
            }
        }
        return (int) Math.ceil(total - 1e-9);
    }

    // ---- json ----------------------------------------------------------------------------------------------

    static List<JpathQueueStep> parse(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return List.of(JSON.readValue(json, JpathQueueStep[].class));
        } catch (JsonProcessingException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR);
        }
    }

    static String write(List<JpathQueueStep> q) {
        try {
            return JSON.writeValueAsString(q);
        } catch (JsonProcessingException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR);
        }
    }
}
