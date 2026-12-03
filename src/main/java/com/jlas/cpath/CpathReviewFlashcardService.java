package com.jlas.cpath;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.dto.FlashcardDtos.CardInput;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.service.FlashcardService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [JLAS-W0108] Owner 02/12: today's review of the communication path is done with the team flashcard (Ghi nhớ), like
 * the JLPT path. Each learner has one private set "Ôn hôm nay"; its cards are replaced when the review list changes.
 * When Recall is completed, a card marked "Chưa nhớ" at least once counts as a wrong answer of the review.
 */
@Service
@RequiredArgsConstructor
public class CpathReviewFlashcardService {

    private static final String TAB = "REVIEW";

    private final JdbcTemplate db;
    private final FlashcardService flashcards;
    private final CpathFlashcardService pathSets;
    private final CpathService paths;

    /** {total, items, url, complete, doneToday}; {@code create} fills the set when it does not hold today's list. */
    @Transactional
    public Map<String, Object> set(Long userId, boolean create) {
        List<CpathService.WeeklyQ> run = paths.reviewRun(userId);
        boolean doneToday = paths.reviewDoneToday(userId);
        Long setId = run.isEmpty() ? null : setOf(userId, key(userId, run));
        if (setId == null && create && !run.isEmpty() && !doneToday) setId = fill(userId, run);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", run.size());
        m.put("items", run.stream().map(CpathReviewFlashcardService::card).map(c -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("ja", c.getFront());
            x.put("reading", c.getReading());
            x.put("vi", c.getMeaning());
            return x;
        }).toList());
        m.put("url", setId == null ? null
                : "/flashcard/study.html?setId=" + setId + "&from=comm&studyMode=RECALL&learningPath=1");
        m.put("complete", setId != null && complete(userId, setId));
        m.put("doneToday", doneToday);
        return m;
    }

    @Transactional
    public Map<String, Object> finish(Long userId) {
        List<CpathService.WeeklyQ> run = paths.reviewRun(userId);
        Long setId = run.isEmpty() ? null : setOf(userId, key(userId, run));
        if (setId == null || paths.reviewDoneToday(userId) || !complete(userId, setId)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy hoàn tất bộ thẻ ở chế độ Ghi nhớ trước.");
        }
        List<Integer> missed = db.queryForList("SELECT (SELECT COUNT(*) FROM flashcard_review_log l WHERE l.user_id = ?"
                + " AND l.card_id = c.id AND l.quality < 3) FROM flashcard_card c WHERE c.set_id = ? ORDER BY c.position, c.id",
                Integer.class, userId, setId);
        Map<String, Object> answers = new LinkedHashMap<>();
        for (int i = 0; i < run.size(); i++) {
            boolean forgotten = i < missed.size() && missed.get(i) > 0;
            answers.put(run.get(i).id(), forgotten ? -1 : run.get(i).answer());
        }
        return paths.submitReview(userId, Map.of("answers", answers));
    }

    private Long setOf(Long userId, String key) {
        pathSets.ready();
        List<Long> ids = db.queryForList("SELECT m.set_id FROM learning_path_flashcard_set m JOIN flashcard_set s ON s.id = m.set_id"
                + " WHERE m.user_id = ? AND m.path_kind = 'COMM' AND m.codes_hash = ? AND s.deleted_at IS NULL",
                Long.class, userId, key);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Long fill(Long userId, List<CpathService.WeeklyQ> run) {
        List<CardInput> cards = new ArrayList<>();
        for (CpathService.WeeklyQ q : run) {
            CardInput c = card(q);
            c.setPosition(cards.size());
            cards.add(c);
        }
        SetRequest req = new SetRequest();
        req.setTitle("Ôn hôm nay");
        req.setDescription("Các từ và mẫu câu đến lượt ôn của lộ trình giao tiếp, tự thay theo từng ngày.");
        req.setVisibility("PRIVATE");
        req.setFolderId(pathSets.folder(userId, "Lộ trình giao tiếp · Ôn tập"));
        req.setCards(cards);
        List<Long> old = db.queryForList("SELECT m.set_id FROM learning_path_flashcard_set m JOIN flashcard_set s ON s.id = m.set_id"
                + " WHERE m.user_id = ? AND m.path_kind = 'COMM' AND m.tab = ? AND s.deleted_at IS NULL ORDER BY m.id DESC LIMIT 1",
                Long.class, userId, TAB);
        Long setId = old.isEmpty() ? flashcards.create(req, userId).getId() : flashcards.update(old.get(0), req, userId).getId();
        db.update("DELETE FROM learning_path_flashcard_set WHERE user_id = ? AND path_kind = 'COMM' AND tab = ?", userId, TAB);
        db.update("INSERT INTO learning_path_flashcard_set (user_id, path_kind, tab, level, codes_hash, set_id) VALUES (?,?,?,?,?,?)",
                userId, "COMM", TAB, null, key(userId, run), setId);
        return setId;
    }

    /** Recall asks every card until it was remembered at least twice; the cards are new in each run. */
    private boolean complete(Long userId, Long setId) {
        Integer open = db.queryForObject("SELECT COUNT(*) FROM flashcard_card c LEFT JOIN flashcard_card_progress p"
                + " ON p.card_id = c.id AND p.user_id = ? WHERE c.set_id = ?"
                + " AND (p.last_quality IS NULL OR p.last_quality < 5 OR p.review_count < 2)", Integer.class, userId, setId);
        Integer cards = db.queryForObject("SELECT COUNT(*) FROM flashcard_card WHERE set_id = ?", Integer.class, setId);
        return open != null && open == 0 && cards != null && cards > 0;
    }

    private static CardInput card(CpathService.WeeklyQ q) {
        String reading = q.reading() == null ? "" : q.reading().replaceAll("\\{([^|{}]+)\\|([^{}]+)\\}", "$2");
        CardInput c = new CardInput();
        c.setFront(CpathFlashcardService.cut(q.ja(), 500));
        c.setReading(reading.isBlank() || reading.equals(q.ja()) ? null : CpathFlashcardService.cut(reading, 255));
        c.setMeaning(CpathFlashcardService.cut(q.options().get(q.answer()), 500));
        return c;
    }

    /** One run = the learner's path, the day and the list (the day, so yesterday's grades never finish today's review). */
    private String key(Long userId, List<CpathService.WeeklyQ> run) {
        String text = TAB + ":" + paths.reviewDayKey(userId) + ":"
                + run.stream().map(CpathService.WeeklyQ::id).collect(Collectors.joining(","));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
