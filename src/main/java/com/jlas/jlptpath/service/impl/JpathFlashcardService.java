package com.jlas.jlptpath.service.impl;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.dto.FlashcardDtos.CardInput;
import com.jlas.flashcard.dto.FlashcardDtos.FolderDto;
import com.jlas.flashcard.dto.FlashcardDtos.FolderRequest;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.dto.FlashcardDtos.StudySummaryDto;
import com.jlas.flashcard.service.FlashcardService;
import com.jlas.flashcard.repository.FlashcardStudySessionRepository;
import com.jlas.jlptpath.entity.JpathExample;
import com.jlas.jlptpath.entity.JpathGrammar;
import com.jlas.jlptpath.entity.JpathKanji;
import com.jlas.jlptpath.entity.JpathVocabulary;
import com.jlas.jlptpath.enums.JpathItemType;
import com.jlas.jlptpath.enums.JpathTab;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [JLAS-W0108] Owner 18/11: path words are studied with the team's flashcard feature.
 *
 * <p>JLPT parts are per learner, so each learner gets one PRIVATE set per part, in the folder
 * "Lộ trình JLPT · N5". A part is found again by the hash of its item codes, so a part studied ahead
 * (button) keeps the same set when it becomes today's part. Today's set is made without a button
 * when the path or the flashcard page opens.
 *
 * <p>Owner 24/11 Q1: the flashcard grades count in the path ({@link JpathFlashcardProgressSync}): every read of the
 * sets first applies the cards graded since the last read, so a part studied with flashcards counts as studied; the
 * part's quick check is still the path's own. F241 câu 3: grammar parts have sets too (front the pattern, back the
 * meaning and one example).
 */
@Service
public class JpathFlashcardService {

    public record PartSet(int index, String status, Long setId, int remembered, int total, boolean recallComplete, String url,
            String firstItemCode, List<String> itemCodes) {
        public PartSet(int index, String status, Long setId, int remembered, int total, boolean recallComplete, String url) {
            this(index, status, setId, remembered, total, recallComplete, url, null, List.of());
        }
    }

    public record PartSets(String tab, String level, List<PartSet> parts) {
    }

    static final String TABLE_DDL = "CREATE TABLE IF NOT EXISTS learning_path_flashcard_set ("
            + " id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, path_kind VARCHAR(8) NOT NULL,"
            + " tab VARCHAR(16) NOT NULL, level VARCHAR(8) NULL, codes_hash CHAR(64) NOT NULL,"
            + " set_id BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,"
            + " CONSTRAINT uq_lp_fc_set UNIQUE (user_id, path_kind, codes_hash))";

    private final JdbcTemplate db;
    private final FlashcardService flashcards;
    private final JpathPartsService parts;
    private final JpathContentReader content;
    private final FlashcardStudySessionRepository studySessions;
    private volatile boolean tableReady;
    private JpathFlashcardProgressSync sync;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setSync(JpathFlashcardProgressSync sync) {
        this.sync = sync;
    }

    public JpathFlashcardService(JdbcTemplate db, FlashcardService flashcards, JpathPartsService parts,
            JpathContentReader content, FlashcardStudySessionRepository studySessions) {
        this.db = db;
        this.flashcards = flashcards;
        this.parts = parts;
        this.content = content;
        this.studySessions = studySessions;
    }

    /**
     * Sets that already exist for the parts of one tab, with their flashcard progress. I4: this backs a GET, so it
     * never makes a set; "Học bằng flashcard" (POST {@link #open}) makes the part's set when the learner asks for it.
     */
    @Transactional
    public PartSets sets(Long userId, JpathTab tab) {
        JpathPartsService.Parts p = synced(userId, requireTab(tab));
        List<PartSet> out = new ArrayList<>();
        for (JpathPartsService.Part part : p.parts()) {
            if (part.items().isEmpty()) continue;
            Long setId = existing(userId, hash(part));
            out.add(view(userId, part, setId));
        }
        return new PartSets(tab.name(), p.level(), out);
    }

    /** "Học bằng flashcard" on one part (learned or upcoming): its set, made now if needed. */
    @Transactional
    public PartSet open(Long userId, JpathTab tab, int index) {
        JpathPartsService.Parts p = synced(userId, requireTab(tab));
        JpathPartsService.Part part = p.parts().stream().filter(x -> x.index() == index).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Không tìm thấy phần học này."));
        if (part.items().isEmpty()) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Phần này chưa có từ.");
        return view(userId, part, ensure(userId, tab, p.level(), part));
    }

    private static JpathTab requireTab(JpathTab tab) {
        if (tab != JpathTab.VOCAB && tab != JpathTab.KANJI && tab != JpathTab.KANA && tab != JpathTab.GRAMMAR)
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Chỉ chữ cái, từ vựng, Kanji và ngữ pháp có flashcard.");
        return tab;
    }

    /** Q1: the tab's parts after the new flashcard grades are in the path (read again when a grade changed them). */
    private JpathPartsService.Parts synced(Long userId, JpathTab tab) {
        JpathPartsService.Parts p = partsOf(userId, tab);
        if (sync == null || p.parts().isEmpty()) return p;
        int changed = sync.apply(userId, tab.name(), JpathItemType.valueOf(tab.name()), p.level(), codeByFront(tab, p));
        return changed > 0 ? partsOf(userId, tab) : p;
    }

    /** Card front → item code over every part of the tab, the same faces {@link #cards} puts on the front. */
    private Map<String, String> codeByFront(JpathTab tab, JpathPartsService.Parts p) {
        Map<String, String> out = new java.util.HashMap<>();
        List<String> codes = new ArrayList<>();
        for (JpathPartsService.Part part : p.parts()) {
            for (JpathPartsService.Item it : part.items()) {
                codes.add(it.code());
                if (tab == JpathTab.KANA && it.label() != null) out.putIfAbsent(it.label(), it.code());
            }
        }
        if (tab == JpathTab.KANJI) content.kanjis(codes).forEach(k -> { if (k.getCharacter() != null) out.putIfAbsent(k.getCharacter(), k.getCode()); });
        else if (tab == JpathTab.GRAMMAR) content.grammars(codes).forEach(g -> { if (g.getPattern() != null) out.putIfAbsent(cut(g.getPattern(), 500), g.getCode()); });
        else if (tab == JpathTab.VOCAB) content.vocabs(codes).forEach(v -> { if (v.getExpression() != null) out.putIfAbsent(v.getExpression(), v.getCode()); });
        return out;
    }

    /** Owner 18/11: kana parts are the kana stage's day parts (one private set each), the other tabs their own parts. */
    private JpathPartsService.Parts partsOf(Long userId, JpathTab tab) {
        if (tab != JpathTab.KANA) return parts.parts(userId, tab);
        JpathPartsService.KanaStage stage = parts.kanaStage(userId);
        if (!stage.on()) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Lộ trình của bạn không có chặng chữ cái.");
        List<JpathPartsService.Part> list = stage.parts().stream()
                .map(k -> new JpathPartsService.Part(k.index(), k.status(), null, k.items())).toList();
        String level = levelOf(userId);
        return new JpathPartsService.Parts(tab.name(), level, stage.rowsPerDay(), 0, 0, list);
    }

    private String levelOf(Long userId) {
        List<String> l = db.queryForList("SELECT open_level FROM jpath_user_path WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1",
                String.class, userId);
        return l.isEmpty() ? null : l.get(0);
    }

    private PartSet view(Long userId, JpathPartsService.Part part, Long setId) {
        List<String> codes = part.items().stream().map(JpathPartsService.Item::code).filter(c -> c != null).toList();
        String firstCode = codes.isEmpty() ? null : codes.get(0);
        if (setId == null) return new PartSet(part.index(), part.status(), null, 0, part.items().size(), false, null, firstCode, codes);
        boolean recallComplete = studySessions.existsByUserIdAndSetIdAndSessionTypeAndModeAndStatus(
                userId, setId, "FLASHCARD", "RECALL", "COMPLETED");
        StudySummaryDto s = flashcards.summary(setId, userId);
        return new PartSet(part.index(), part.status(), setId, s.getRemembered(), s.getTotal(), recallComplete,
                "/flashcard/study.html?setId=" + setId + "&from=jlpt&studyMode=RECALL&learningPath=1",
                firstCode, codes);
    }

    private Long ensure(Long userId, JpathTab tab, String level, JpathPartsService.Part part) {
        String h = hash(part);
        Long id = existing(userId, h);
        if (id != null) return id;
        SetRequest req = new SetRequest();
        req.setTitle(title(tab, level, part));
        req.setDescription("Bộ thẻ của lộ trình JLPT, tạo tự động theo phần học.");
        req.setVisibility("PRIVATE");
        req.setFolderId(folder(userId, "Lộ trình JLPT · " + (level == null ? "" : level)));
        req.setCards(cards(tab, level, part));
        Long setId = flashcards.create(req, userId).getId();
        db.update("DELETE FROM learning_path_flashcard_set WHERE user_id = ? AND path_kind = 'JLPT' AND codes_hash = ?", userId, h);
        db.update("INSERT INTO learning_path_flashcard_set (user_id, path_kind, tab, level, codes_hash, set_id) VALUES (?,?,?,?,?,?)",
                userId, "JLPT", tab.name(), level, h, setId);
        return setId;
    }

    /** The set made for these codes, unless the learner deleted it in the flashcard library. */
    private Long existing(Long userId, String h) {
        ready();
        List<Long> ids = db.queryForList("SELECT m.set_id FROM learning_path_flashcard_set m JOIN flashcard_set s ON s.id = m.set_id"
                + " WHERE m.user_id = ? AND m.path_kind = 'JLPT' AND m.codes_hash = ? AND s.deleted_at IS NULL", Long.class, userId, h);
        return ids.isEmpty() ? null : ids.get(0);
    }

    Long folder(Long userId, String name) {
        for (FolderDto f : flashcards.folders(userId)) {
            if (name.equals(f.getName())) return f.getId();
        }
        return flashcards.createFolder(new FolderRequest(name), userId).getId();
    }

    static String title(JpathTab tab, String level, JpathPartsService.Part part) {
        String what = switch (tab) {
            case KANJI -> "Kanji";
            case KANA -> "Chữ cái";
            case GRAMMAR -> "Ngữ pháp";
            default -> "Từ vựng";
        };
        String when = part.day() != null ? " · " + String.format("%02d/%02d", part.day().getDayOfMonth(), part.day().getMonthValue()) : "";
        return what + " " + (level == null ? "" : level) + " · Phần " + part.index() + when;
    }

    /** Card faces by type (owner 18/11): word → reading, meaning, Hán Việt; kanji → Hán Việt, on/kun, meaning. */
    private List<CardInput> cards(JpathTab tab, String level, JpathPartsService.Part part) {
        List<CardInput> out = new ArrayList<>(faces(tab, level, part.items()).values());
        if (out.isEmpty()) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Phần này chưa có từ để làm thẻ.");
        return out;
    }

    /** Item code → its card, in the order of {@code items}; an item with no content has no card. */
    Map<String, CardInput> faces(JpathTab tab, String level, List<JpathPartsService.Item> items) {
        List<String> codes = items.stream().map(JpathPartsService.Item::code).toList();
        Map<String, CardInput> out = new LinkedHashMap<>();
        int pos = 0;
        if (tab == JpathTab.KANA) {
            // owner 18/11: front the kana, back its romaji
            for (JpathPartsService.Item it : items) {
                if (it.label() == null || it.label().isBlank()) continue;
                CardInput card = new CardInput();
                card.setFront(it.label());
                card.setMeaning(cut(it.reading() == null || it.reading().isBlank() ? it.label() : it.reading(), 500));
                card.setPosition(pos++);
                out.put(it.code(), card);
            }
        } else if (tab == JpathTab.GRAMMAR) {
            // F241 câu 3: front the pattern (～です), back its meaning and one example
            Map<String, JpathGrammar> byCode = new LinkedHashMap<>();
            content.grammars(codes).forEach(g -> byCode.put(g.getCode(), g));
            for (String c : codes) {
                JpathGrammar g = byCode.get(c);
                if (g == null || g.getPattern() == null || g.getPattern().isBlank()) continue;
                CardInput card = new CardInput();
                card.setFront(cut(g.getPattern(), 500));
                card.setMeaning(cut(nonBlank(g.getMeaningVi(), g.getPattern()), 500));
                List<JpathExample> ex = content.examples("GRAMMAR", c);
                if (!ex.isEmpty()) {
                    card.setExampleJa(ex.get(0).getJa());
                    card.setExampleVi(ex.get(0).getVi());
                }
                card.setJlptLevel(level);
                card.setPosition(pos++);
                out.put(c, card);
            }
        } else if (tab == JpathTab.KANJI) {
            Map<String, JpathKanji> byCode = new LinkedHashMap<>();
            content.kanjis(codes).forEach(k -> byCode.put(k.getCode(), k));
            for (String c : codes) {
                JpathKanji k = byCode.get(c);
                if (k == null || k.getCharacter() == null) continue;
                CardInput card = new CardInput();
                card.setFront(k.getCharacter());
                String on = list(k.getReadingsOnJson()), kun = list(k.getReadingsKunJson());
                card.setReading(cut((on.isEmpty() ? "" : "Âm On: " + on) + (on.isEmpty() || kun.isEmpty() ? "" : " · ")
                        + (kun.isEmpty() ? "" : "Âm Kun: " + kun), 255));
                card.setMeaning(cut(nonBlank(k.getMeaningsVi(), k.getHanViet(), k.getCharacter()), 500));
                card.setHanViet(k.getHanViet() == null ? null : cut(k.getHanViet().toUpperCase(java.util.Locale.ROOT), 255));
                card.setJlptLevel(level);
                card.setPosition(pos++);
                out.put(c, card);
            }
        } else {
            Map<String, JpathVocabulary> byCode = new LinkedHashMap<>();
            content.vocabs(codes).forEach(v -> byCode.put(v.getCode(), v));
            for (String c : codes) {
                JpathVocabulary v = byCode.get(c);
                if (v == null || v.getExpression() == null) continue;
                CardInput card = new CardInput();
                card.setFront(v.getExpression());
                card.setReading(v.getReading() == null || v.getReading().equals(v.getExpression()) ? null : cut(v.getReading(), 255));
                card.setMeaning(cut(nonBlank(v.getMeaningVi(), v.getExpression()), 500));
                card.setWordType(v.getWordTypeLabel());
                card.setJlptLevel(level);
                card.setPosition(pos++);
                out.put(c, card);
            }
        }
        return out;
    }

    static String hash(JpathPartsService.Part part) {
        TreeSet<String> sorted = new TreeSet<>();
        part.items().forEach(i -> sorted.add(i.code()));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(String.join(",", sorted).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** ["ニチ","ジツ"] → ニチ、ジツ */
    static String list(String json) {
        if (json == null) return "";
        return json.replaceAll("[\\[\\]\"]", "").replace(",", "、").trim();
    }

    private static String nonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return "";
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    void ready() {
        if (!tableReady) {
            db.execute(TABLE_DDL);
            tableReady = true;
        }
    }
}
