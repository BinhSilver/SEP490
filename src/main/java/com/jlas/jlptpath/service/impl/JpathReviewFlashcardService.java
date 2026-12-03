package com.jlas.jlptpath.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.dto.FlashcardDtos.CardInput;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.service.FlashcardService;
import com.jlas.jlptpath.dto.JpathStudyEventBatch;
import com.jlas.jlptpath.dto.JpathStudyEventInput;
import com.jlas.jlptpath.entity.JpathStudySession;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathRating;
import com.jlas.jlptpath.enums.JpathStepKind;
import com.jlas.jlptpath.enums.JpathStudyAction;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathStudySessionRepository;
import com.jlas.jlptpath.service.JpathStudyService;
import com.jlas.jlptpath.util.JpathQueueStep;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [JLAS-W0108] Owner 03/12: the due cards are reviewed with the team's flashcard (Ghi nhớ), like new words and kanji.
 *
 * <p>Each learner has ONE private set "Ôn hôm nay" (mapping row with tab {@value #TAB}, which
 * {@link JpathFlashcardProgressSync} never reads, so a grade is not counted twice). Its cards are the review cards in a
 * row from the session's current step; they are replaced only when that run changes ({@code codes_hash} = run key).
 *
 * <p>When Recall is completed the grades go through the session's normal events: a card marked "Chưa nhớ" at least once
 * is FORGOT, the others GOOD.
 */
@Service
@RequiredArgsConstructor
public class JpathReviewFlashcardService {

    static final String EVENT_PREFIX = "fcr-";
    static final String TAB = "REVIEW";
    /** One event batch takes at most 100 events. */
    private static final int MAX_RUN = 100;

    /** One row of the list on the study page. */
    public record Row(String itemType, String code, String expression, String reading, String meaning, String hanViet) {
    }

    public record ReviewSet(int total, List<Row> items, String url, boolean complete) {
    }

    public record Finished(int reviewed, int forgotten) {
    }

    private record Run(String key, List<JpathQueueStep> steps, Map<JpathQueueStep, CardInput> cards) {
    }

    /** One card of the set with its progress (null = not graded) and whether it was ever marked "Chưa nhớ". */
    private record Graded(Integer quality, boolean forgotten) {
    }

    private final JdbcTemplate db;
    private final FlashcardService flashcards;
    private final JpathFlashcardService pathSets;
    private final JpathContentReader content;
    private final JpathStudySessionRepository sessions;
    private final JpathStudyService study;

    @Transactional
    public ReviewSet get(Long userId, Long sessionId) {
        Run run = run(userId, sessionId);
        Long setId = run.cards().isEmpty() ? null : setOf(userId, run.key());
        return view(run, setId, setId != null && complete(userId, setId));
    }

    @Transactional
    public ReviewSet open(Long userId, Long sessionId) {
        Run run = run(userId, sessionId);
        if (run.cards().isEmpty()) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Không có thẻ cần ôn.");
        pathSets.ready();
        Long setId = setOf(userId, run.key());
        if (setId == null) setId = fill(userId, run);
        return view(run, setId, complete(userId, setId));
    }

    /** Not transactional: {@link JpathStudyService#applyEvents} owns its writer transaction and locks. */
    public Finished finish(Long userId, Long sessionId) {
        Run run = run(userId, sessionId);
        Long setId = run.cards().isEmpty() ? null : setOf(userId, run.key());
        // a second call (two tabs, a double request) finds the next step and has nothing to do
        if (setId == null) return new Finished(0, 0);
        if (!complete(userId, setId)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy hoàn tất bộ thẻ ở chế độ Ghi nhớ trước.");
        }
        List<Graded> graded = graded(userId, setId);
        Set<String> forgotten = new HashSet<>();
        int at = 0;
        for (Map.Entry<JpathQueueStep, CardInput> e : run.cards().entrySet()) {
            if (at < graded.size() && graded.get(at).forgotten()) forgotten.add(id(sessionId, e.getKey()));
            at++;
        }
        List<JpathStudyEventInput> events = new ArrayList<>();
        for (JpathQueueStep s : run.steps()) {
            String id = id(sessionId, s);
            events.add(new JpathStudyEventInput(id, s.itemType(), s.itemCode(), JpathStudyAction.REVIEW_RATE,
                    forgotten.contains(id) ? JpathRating.FORGOT : JpathRating.GOOD, null, null, s.step()));
        }
        long applied = study.applyEvents(userId, sessionId, new JpathStudyEventBatch(events)).outcomes().stream()
                .filter(o -> JpathStudyEventApplier.APPLIED.equals(o.status())).count();
        return applied == 0 ? new Finished(0, 0) : new Finished((int) applied, forgotten.size());
    }

    private static String id(Long sessionId, JpathQueueStep s) {
        return EVENT_PREFIX + sessionId + "-" + s.step();
    }

    // ---- the run -------------------------------------------------------------------------------------------

    /** The review cards in a row from the current step; repeats keep the card on the page. */
    static List<JpathQueueStep> reviewRun(List<JpathQueueStep> queue, int position) {
        List<JpathQueueStep> out = new ArrayList<>();
        for (int i = Math.max(0, position); i < queue.size() && out.size() < MAX_RUN; i++) {
            JpathQueueStep s = queue.get(i);
            boolean review = s.kind() == JpathStepKind.REVIEW || s.kind() == JpathStepKind.RETYPE;
            if (!review || s.repeat() || s.itemType() == null || s.itemCode() == null) break;
            out.add(s);
        }
        return out;
    }

    private Run run(Long userId, Long sessionId) {
        JpathStudySession s = sessions.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.JPATH_SESSION_NOT_FOUND));
        List<JpathQueueStep> steps = "OPEN".equals(s.getStatus())
                ? reviewRun(JpathStudyServiceImpl.parse(s.getQueueJson()), s.getPosition()) : List.of();
        Map<JpathItemType, Map<String, CardInput>> faces = new LinkedHashMap<>();
        steps.stream().collect(Collectors.groupingBy(JpathQueueStep::itemType, LinkedHashMap::new,
                Collectors.mapping(JpathQueueStep::itemCode, Collectors.toList())))
                .forEach((type, codes) -> faces.put(type, pathSets.faces(JpathTab.valueOf(type.name()), null, items(type, codes))));
        Map<JpathQueueStep, CardInput> cards = new LinkedHashMap<>();
        for (JpathQueueStep st : steps) {
            CardInput card = faces.get(st.itemType()).get(st.itemCode());
            if (card == null) continue;
            card.setPosition(cards.size());
            cards.put(st, card);
        }
        return new Run(key(sessionId, steps), steps, cards);
    }

    private List<JpathPartsService.Item> items(JpathItemType type, List<String> codes) {
        if (type == JpathItemType.KANA) {
            return content.kanaItems(codes).stream()
                    .map(k -> new JpathPartsService.Item(k.getCode(), k.getKana(), k.getRomaji(), null)).toList();
        }
        return codes.stream().map(c -> new JpathPartsService.Item(c, null, null, null)).toList();
    }

    private static String key(Long sessionId, List<JpathQueueStep> steps) {
        String text = TAB + ":" + sessionId + ":" + steps.stream()
                .map(s -> s.step() + "/" + s.itemType() + "/" + s.itemCode()).collect(Collectors.joining(","));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- the set -------------------------------------------------------------------------------------------

    /** The learner's review set when it holds exactly this run. */
    private Long setOf(Long userId, String key) {
        pathSets.ready();
        List<Long> ids = db.queryForList("SELECT m.set_id FROM learning_path_flashcard_set m JOIN flashcard_set s ON s.id = m.set_id"
                + " WHERE m.user_id = ? AND m.path_kind = 'JLPT' AND m.codes_hash = ? AND s.deleted_at IS NULL",
                Long.class, userId, key);
        return ids.isEmpty() ? null : ids.get(0);
    }

    /** Replaces the cards of "Ôn hôm nay" (new cards, so old grades are gone); makes the set the first time. */
    private Long fill(Long userId, Run run) {
        SetRequest req = new SetRequest();
        req.setTitle("Ôn hôm nay");
        req.setDescription("Các thẻ đến hạn ôn của lộ trình JLPT, tự thay theo từng buổi.");
        req.setVisibility("PRIVATE");
        req.setFolderId(pathSets.folder(userId, "Lộ trình JLPT · Ôn tập"));
        req.setCards(new ArrayList<>(run.cards().values()));
        List<Long> old = db.queryForList("SELECT m.set_id FROM learning_path_flashcard_set m JOIN flashcard_set s ON s.id = m.set_id"
                + " WHERE m.user_id = ? AND m.path_kind = 'JLPT' AND m.tab = ? AND s.deleted_at IS NULL ORDER BY m.id DESC LIMIT 1",
                Long.class, userId, TAB);
        Long setId = old.isEmpty() ? flashcards.create(req, userId).getId() : flashcards.update(old.get(0), req, userId).getId();
        db.update("DELETE FROM learning_path_flashcard_set WHERE user_id = ? AND path_kind = 'JLPT' AND tab = ?", userId, TAB);
        db.update("INSERT INTO learning_path_flashcard_set (user_id, path_kind, tab, level, codes_hash, set_id) VALUES (?,?,?,?,?,?)",
                userId, "JLPT", TAB, null, run.key(), setId);
        return setId;
    }

    /**
     * Every card remembered and a Recall session finished on these cards: the set is reused, so a session finished
     * before the first grade of the current cards is of an older day.
     */
    private boolean complete(Long userId, Long setId) {
        List<Graded> graded = graded(userId, setId);
        if (graded.isEmpty() || graded.stream().anyMatch(g -> g.quality() == null || g.quality() < 3)) return false;
        Integer n = db.queryForObject("SELECT COUNT(*) FROM flashcard_study_session WHERE user_id = ? AND set_id = ?"
                + " AND session_type = 'FLASHCARD' AND mode = 'RECALL' AND status = 'COMPLETED' AND finished_at >="
                + " (SELECT MIN(p.last_reviewed_at) FROM flashcard_card_progress p JOIN flashcard_card c ON c.id = p.card_id"
                + " WHERE p.user_id = ? AND c.set_id = ?)", Integer.class, userId, setId, userId, setId);
        return n != null && n > 0;
    }

    private List<Graded> graded(Long userId, Long setId) {
        return db.query("SELECT p.last_quality, (SELECT COUNT(*) FROM flashcard_review_log l WHERE l.user_id = ?"
                        + " AND l.card_id = c.id AND l.quality < 3) AS missed"
                        + " FROM flashcard_card c LEFT JOIN flashcard_card_progress p ON p.card_id = c.id AND p.user_id = ?"
                        + " WHERE c.set_id = ? ORDER BY c.position, c.id",
                (rs, n) -> {
                    int q = rs.getInt(1);
                    Integer quality = rs.wasNull() ? null : q;
                    return new Graded(quality, rs.getInt(2) > 0);
                }, userId, userId, setId);
    }

    private static ReviewSet view(Run run, Long setId, boolean complete) {
        List<Row> rows = new ArrayList<>();
        run.cards().forEach((s, c) -> rows.add(new Row(s.itemType().name(), s.itemCode(), c.getFront(), c.getReading(),
                c.getMeaning(), c.getHanViet())));
        return new ReviewSet(rows.size(), rows, setId == null ? null
                : "/flashcard/study.html?setId=" + setId + "&from=jlpt&studyMode=RECALL&learningPath=1", complete);
    }
}
