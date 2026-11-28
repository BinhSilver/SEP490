package com.jlas.jlptpath.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.entity.JpathWarmup;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.repository.JpathWarmupRepository;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.impl.JpathWarmupRules.State;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [JLAS-W0108] Owner 28/11 warm-up library (spec 2026-11-28-smart-test-warmup-library-design). A path that studies one
 * level above its Smart Test result has one row per weak base skill; each attempt is a free quiz (source WARMUP) of 20
 * questions of the level below, at most one a day per skill, passed at 16/20. While a row is pending the target level is
 * studied lighter and its mock test stays locked. 5 failed attempts or the end of the first week suggest the lower
 * level; a learner who declines picks 2 more attempts (failed again: the lower level) or promises to cope (waived).
 */
@Service
public class JpathWarmupService {
    public static final Map<String, String> LABELS = Map.of("VOCAB", "Từ vựng", "KANJI", "Kanji", "GRAMMAR", "Ngữ pháp");
    private static final List<String> ORDER = List.of("VOCAB", "KANJI", "GRAMMAR");
    private static final ObjectMapper JSON = new ObjectMapper();

    public enum Action { LOWER, DECLINE, MORE, SELF }

    public record SkillView(String skill, String label, String state, int attempts, Integer bestPct, Integer extraLeft) { }

    /**
     * {@code decision}: the question waiting for the learner (OFFER_LOWER, ASK_MORE, FORCE_LOWER) or null;
     * {@code pacePct}: share of the usual new items per day; {@code mockLocked}: a skill is still pending.
     */
    public record View(boolean active, String level, String targetLevel, String mode, LocalDate weekEnd,
            List<SkillView> skills, String decision, boolean mockLocked, int pacePct) {
        static View none() {
            return new View(false, null, null, null, null, List.of(), null, false, 100);
        }
    }

    public record Attempt(String level, List<String> codes) { }

    private final JpathWarmupRepository warmups;
    private final JpathUserPathRepository paths;
    private final JpathClock clock;
    private final JpathCheckPicker picker;
    private final ObjectProvider<JpathPathChanger> changer;

    public JpathWarmupService(JpathWarmupRepository warmups, JpathUserPathRepository paths, JpathClock clock,
            JpathCheckPicker picker, ObjectProvider<JpathPathChanger> changer) {
        this.warmups = warmups;
        this.paths = paths;
        this.clock = clock;
        this.picker = picker;
        this.changer = changer;
    }

    /** Rows for the weak skills of a new path studying one level above {@code level}. */
    @Transactional
    public void start(Long pathId, String level, List<String> skills, LocalDate today) {
        for (String skill : ORDER) {
            if (!skills.contains(skill)) continue;
            JpathWarmup w = new JpathWarmup();
            w.setPathId(pathId);
            w.setSkill(skill);
            w.setLevel(level);
            w.setStartedOn(today);
            warmups.save(w);
        }
    }

    @Transactional(readOnly = true)
    public View view(Long userId) {
        JpathUserPath path = active(userId);
        if (path == null) return View.none();
        List<JpathWarmup> rows = rows(path);
        if (rows.isEmpty()) return View.none();
        LocalDate today = clock.today(userId);
        List<SkillView> skills = new ArrayList<>();
        String decision = null;
        for (JpathWarmup w : rows) {
            State s = JpathWarmupRules.state(w, today);
            skills.add(new SkillView(w.getSkill(), LABELS.get(w.getSkill()), s.name(), w.getAttempts(), w.getBestPct(),
                    w.getExtraLeft()));
            if (s == State.FORCE_LOWER) decision = s.name();
            else if (decision == null && (s == State.OFFER_LOWER || s == State.ASK_MORE)) decision = s.name();
        }
        int pending = pending(rows);
        return new View(pending > 0, rows.get(0).getLevel(), path.getOpenLevel(),
                path.getStudyMode() == null ? null : path.getStudyMode().name(),
                JpathWarmupRules.weekEnd(rows.get(0).getStartedOn()), List.copyOf(skills), decision, pending > 0,
                JpathWarmupRules.pacePct(pending));
    }

    /** Share (%) of the usual new items per day for {@code path}: 100 without pending warm-ups. */
    @Transactional(readOnly = true)
    public int pacePct(JpathUserPath path) {
        return path == null ? 100 : JpathWarmupRules.pacePct(pending(rows(path)));
    }

    /** True while a warm-up of {@code path} is pending (its mock test stays locked). */
    @Transactional(readOnly = true)
    public boolean mockLocked(JpathUserPath path) {
        return path != null && pending(rows(path)) > 0;
    }

    /**
     * The item codes the next attempt of {@code tab} draws from: the library minus what this round already asked; a
     * new round (all of it) once fewer than 20 are left. Refuses an attempt the rules do not allow today.
     */
    @Transactional(readOnly = true)
    public Attempt nextAttempt(Long userId, JpathTab tab) {
        JpathUserPath path = active(userId);
        JpathWarmup w = path == null || tab == null ? null
                : warmups.findById(new JpathWarmup.Key(path.getId(), tab.name())).orElse(null);
        if (w == null || !path.getOpenLevel().equals(targetOf(w))) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Bạn không có bài Khởi động kỹ năng này.");
        }
        State s = JpathWarmupRules.state(w, clock.today(userId));
        if (s == State.DONE_TODAY) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hôm nay bạn đã làm bài Khởi động "
                    + LABELS.get(w.getSkill()) + ". Mai làm lại với 20 câu khác nhé.");
        }
        if (s != State.READY) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Bài Khởi động " + LABELS.get(w.getSkill())
                    + " đang chờ bạn chọn hướng học tiếp.");
        }
        List<String> library = picker.warmupLibrary(JpathItemType.valueOf(tab.name()), w.getLevel());
        Set<String> used = used(w);
        List<String> left = library.stream().filter(c -> !used.contains(c)).toList();
        return new Attempt(w.getLevel(), left.size() < JpathWarmupRules.QUESTIONS ? library : left);
    }

    /** A submitted attempt of {@code tab}: counted, remembered, passed at 16/20. */
    @Transactional
    public void record(Long userId, JpathTab tab, int correct, int total, List<String> codes) {
        JpathUserPath path = active(userId);
        if (path == null || tab == null) return;
        JpathWarmup w = warmups.findById(new JpathWarmup.Key(path.getId(), tab.name())).orElse(null);
        if (w == null || !JpathWarmup.PENDING.equals(w.getStatus())) return;
        w.setAttempts(w.getAttempts() + 1);
        w.setLastDay(clock.today(userId));
        int pct = total == 0 ? 0 : Math.round(100f * correct / total);
        w.setBestPct(w.getBestPct() == null ? pct : Math.max(w.getBestPct(), pct));
        if (w.getExtraLeft() != null) w.setExtraLeft(Math.max(0, w.getExtraLeft() - 1));
        Set<String> used = used(w);
        List<String> library = picker.warmupLibrary(JpathItemType.valueOf(tab.name()), w.getLevel());
        if (library.stream().filter(c -> !used.contains(c)).count() < JpathWarmupRules.QUESTIONS) used.clear();
        if (codes != null) used.addAll(codes);
        w.setUsedCodes(write(used));
        if (JpathWarmupRules.passed(correct, total)) {
            w.setStatus(JpathWarmup.PASSED);
            w.setPassedAt(clock.now());
        }
        warmups.save(w);
    }

    /**
     * The learner's answer to the waiting question: LOWER (study the level below), DECLINE (keep the target, then asked
     * about more attempts), MORE (2 more attempts), SELF (promise to cope: the skill is waived).
     */
    @Transactional
    public View decide(Long userId, Action action) {
        JpathUserPath path = active(userId);
        List<JpathWarmup> rows = path == null ? List.of() : rows(path);
        LocalDate today = clock.today(userId);
        boolean forced = rows.stream().anyMatch(w -> JpathWarmupRules.state(w, today) == State.FORCE_LOWER);
        if (forced && action != Action.LOWER) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Bạn cần học cấp dưới trước.");
        }
        List<JpathWarmup> waiting = new ArrayList<>();
        for (JpathWarmup w : rows) {
            State s = JpathWarmupRules.state(w, today);
            boolean fits = switch (action) {
                case LOWER -> s == State.OFFER_LOWER || s == State.FORCE_LOWER;
                case DECLINE -> s == State.OFFER_LOWER;
                case MORE, SELF -> s == State.ASK_MORE;
            };
            if (fits) waiting.add(w);
        }
        if (waiting.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Không có lựa chọn nào đang chờ bạn.");
        }
        switch (action) {
            case LOWER -> {
                String lower = waiting.get(0).getLevel();
                warmups.deleteAll(warmups.findByPathIdOrderBySkill(path.getId()));
                warmups.flush();
                changer.getObject().lowerLevel(userId, lower);
                return View.none();
            }
            case DECLINE -> waiting.forEach(w -> w.setDeclinedLower(true));
            case MORE -> waiting.forEach(w -> w.setExtraLeft(JpathWarmupRules.EXTRA_ATTEMPTS));
            case SELF -> waiting.forEach(w -> w.setStatus(JpathWarmup.WAIVED));
        }
        warmups.saveAll(waiting);
        warmups.flush();
        return view(userId);
    }

    // ---- helpers ----

    private JpathUserPath active(Long userId) {
        return paths.findFirstByUserIdAndStatusOrderByIdDesc(userId, JpathPathStatus.ACTIVE).orElse(null);
    }

    /** Rows of the path while it studies the level they warm up for. */
    private List<JpathWarmup> rows(JpathUserPath path) {
        return warmups.findByPathIdOrderBySkill(path.getId()).stream()
                .filter(w -> path.getOpenLevel().equals(targetOf(w)))
                .sorted(Comparator.comparingInt(w -> ORDER.indexOf(w.getSkill())))
                .toList();
    }

    /** The level a warm-up row prepares for: the one above its library level. */
    private static String targetOf(JpathWarmup w) {
        int i = JpathPathRules.LEVELS.indexOf(w.getLevel());
        return i >= 0 && i + 1 < JpathPathRules.LEVELS.size() ? JpathPathRules.LEVELS.get(i + 1) : null;
    }

    private static int pending(List<JpathWarmup> rows) {
        return (int) rows.stream().filter(w -> JpathWarmup.PENDING.equals(w.getStatus())).count();
    }

    private static Set<String> used(JpathWarmup w) {
        if (w.getUsedCodes() == null || w.getUsedCodes().isBlank()) return new LinkedHashSet<>();
        try {
            return new LinkedHashSet<>(JSON.readValue(w.getUsedCodes(), new TypeReference<List<String>>() { }));
        } catch (Exception e) {
            return new LinkedHashSet<>();
        }
    }

    private static String write(Set<String> codes) {
        try {
            return JSON.writeValueAsString(List.copyOf(codes));
        } catch (Exception e) {
            return "[]";
        }
    }
}
