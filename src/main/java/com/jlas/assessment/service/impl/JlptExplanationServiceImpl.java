package com.jlas.assessment.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.allowance.service.AiAllowanceService;
import com.jlas.allowance.service.AiAllowanceService.Reference;
import com.jlas.allowance.service.AllowanceFeature;
import com.jlas.assessment.dto.JlptExplanationRequest;
import com.jlas.assessment.dto.JlptExplanationResponse;
import com.jlas.assessment.service.JlptAiUsageService;
import com.jlas.assessment.service.JlptExplanationService;
import com.jlas.common.security.ContentReviewAccess;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JlptExplanationServiceImpl implements JlptExplanationService {
    private static final Logger log = LoggerFactory.getLogger(JlptExplanationServiceImpl.class);
    private static final AllowanceFeature FEATURE = AllowanceFeature.JLPT_EXPLAIN;
    private static final int LOCK_STRIPES = 512;

    // PROMPT - Đề thi JLPT: giải thích đáp án câu hỏi
    private static final String SYSTEM_PROMPT = """
            Bạn là giáo viên JLPT đang chữa bài trực tiếp cho học viên Việt Nam.
            Hãy giải thích chính xác, tận tình, dễ ôn lại và chỉ dựa trên dữ liệu được cung cấp.
            Không bịa cách đọc, nghĩa, bằng chứng hoặc nội dung audio. Nếu dữ liệu chưa đủ, phải nói rõ.

            Trước khi trả lời, tự xác định dạng câu và dạng đáp án nhiễu:
            - Gần âm/gần chữ: so sánh mora, trường âm, âm đục, âm ngắt, âm ghép hoặc bộ Kanji.
            - Gần nghĩa: phân biệt sắc thái, chủ thể, đối tượng, mức độ, văn phong và collocation.
            - Khác nghĩa: nêu nghĩa ngắn và cách dùng điển hình của từng lựa chọn, tập trung từ khóa quyết định.
            - Ngữ pháp: nêu cấu trúc, cách chia, nghĩa bản chất và quan hệ logic trước/sau.
            - Đọc/nghe: trích đúng evidence có trong passage/transcript và chỉ ra bẫy của đáp án sai.
            - Khi nhiều từ tạo thành cụm từ, collocation hoặc cấu trúc cố định, hãy giải thích nghĩa của cả cụm
              và vai trò trong câu, không chỉ dịch rời từng từ.
            - Không phiên âm Romaji, không ghi cách đọc tiếng Nhật bằng hiragana trong ngoặc.
            - Nếu từ/cụm từ cần giải thích có Kanji và dữ liệu cung cấp âm Hán Việt tra từ điển nội bộ,
              hãy ghi âm Hán Việt theo từng chữ ngay trong mục Từ vựng / Ngữ pháp, ví dụ:
              "勉強 (勉: MIỄN, 強: CƯỜNG)". Chỉ dùng âm được cung cấp; không tự suy đoán.

            Phản hồi bằng tiếng Việt với ĐÚNG 4 mục, đúng thứ tự, không thêm lời chào hoặc mục khác:
            Đáp án đúng: chỉ ghi số đáp án và nội dung đáp án đúng; không nhận xét học viên đã chọn hay chưa chọn.
            Từ vựng / Ngữ pháp: giải thích trực tiếp nghĩa, cấu trúc, cách dùng hoặc sắc thái; ghi âm Hán Việt
            cho Kanji liên quan nếu có dữ liệu; không ghi cách đọc tiếng Nhật hay Romaji.
            Dịch câu: bản dịch tự nhiên của câu hoặc phần passage/transcript quyết định đáp án.
            Tham khảo: phân tích đủ từng lựa chọn, bắt buộc mỗi lựa chọn ở một dòng riêng theo đúng dạng
            "1. ...", "2. ...", "3. ...", "4. ...". Mẹo ghi nhớ/giải nhanh phải ở dòng riêng bắt đầu bằng "Mẹo:".

            Tối đa 380 từ. Không dùng Markdown table. Không nhắc đến AI.
            """;

    private final JdbcTemplate jdbc;
    private final JlptAiUsageService legacyUsage;
    private final AiAllowanceService allowance;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final Object[] questionLocks = initLocks();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.jlas.common.ai.AiUsageRecorder usageLog;

    @Value("${openrouter.api.key:}")
    private String apiKey;

    @Value("${openrouter.api.url:https://openrouter.ai/api/v1}")
    private String apiBaseUrl;

    @Value("${openrouter.site.url:http://localhost:8080}")
    private String siteUrl;

    @Value("${openrouter.model:openai/gpt-4o-mini}")
    private String model;

    @org.springframework.beans.factory.annotation.Autowired
    public JlptExplanationServiceImpl(JdbcTemplate jdbc, JlptAiUsageService legacyUsage, AiAllowanceService allowance) {
        this.jdbc = jdbc;
        this.legacyUsage = legacyUsage;
        this.allowance = allowance;
    }

    JlptExplanationServiceImpl(JdbcTemplate jdbc, JlptAiUsageService legacyUsage, AiAllowanceService allowance,
                               String apiKey, String model) {
        this(jdbc, legacyUsage, allowance);
        this.apiKey = apiKey;
        this.model = model;
    }

    private static Object[] initLocks() {
        Object[] locks = new Object[LOCK_STRIPES];
        for (int i = 0; i < LOCK_STRIPES; i++) {
            locks[i] = new Object();
        }
        return locks;
    }

    private Object lockFor(long questionId) {
        return questionLocks[(int) (Math.abs(questionId) % LOCK_STRIPES)];
    }

    @Override
    public JlptExplanationResponse explain(JlptExplanationRequest request, Long userId) {
        long questionId = request.questionId();
        synchronized (lockFor(questionId)) {
            CachedExplanation cached = findCached(questionId);
            if (cached != null) {
                int charged = chargeForQuestion(userId, questionId, request);
                boolean correct = request.selectedChoice() != null && request.selectedChoice() == cached.correctChoice();
                return new JlptExplanationResponse(cached.text(), cached.correctChoice(), correct, true, charged);
            }
            return createExplanation(request, userId);
        }
    }

    private record CachedExplanation(String text, int correctChoice) { }

    private CachedExplanation findCached(long questionId) {
        try {
            List<CachedExplanation> rows = jdbc.query("""
                    SELECT explanation_text, correct_choice
                    FROM jlpt_ai_explanation_cache
                    WHERE question_id = ?
                    """, (rs, index) -> new CachedExplanation(rs.getString("explanation_text"), rs.getInt("correct_choice")),
                    questionId);
            return rows.isEmpty() ? null : rows.getFirst();
        } catch (DataAccessException exception) {
            log.warn("Không đọc được jlpt_ai_explanation_cache (bỏ qua cache): {}", exception.getMessage());
            return null;
        }
    }

    private void saveCache(long questionId, String explanationText, int correctChoice) {
        String usedModel = model == null || model.isBlank() ? null : model;
        try {
            jdbc.update("""
                    INSERT IGNORE INTO jlpt_ai_explanation_cache
                    (question_id, explanation_text, correct_choice, model, created_at)
                    VALUES (?, ?, ?, ?, ?)
                    """, questionId, explanationText, correctChoice, usedModel, LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
        } catch (DataAccessException exception) {
            log.warn("Không lưu được jlpt_ai_explanation_cache cho câu {}: {}", questionId, exception.getMessage());
        }
    }

    private int chargeForQuestion(long userId, long questionId, JlptExplanationRequest request) {
        if (!allowance.enabled()) {
            return 0;
        }
        Reference reference = Reference.of("JLPT_QUESTION", questionId);
        var charge = allowance.chargeAllowingRetryAfterRefund(userId, FEATURE, 1, reference, request.maxCp(), request.autoPay());
        return charge != null && !charge.duplicate() ? charge.cpPaid() : 0;
    }

    private JlptExplanationResponse createExplanation(JlptExplanationRequest request, long userId) {
        long questionId = request.questionId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT q.id,q.question_number,q.question_text,q.correct_option,
                       m.id AS mondai_id,COALESCE(qt.type_code,m.format_code) AS format_code,p.part_code,
                       ps.passage_ja
                FROM jlpt_question q
                JOIN jlpt_mondai m ON m.id=q.mondai_id
                JOIN jlpt_part p ON p.id=m.part_id
                LEFT JOIN jlpt_passage ps ON ps.id=q.passage_id
                LEFT JOIN jlpt_question_type qt ON qt.id=q.question_type_id
                WHERE q.id=?
                """, questionId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi JLPT.");
        }
        Map<String, Object> question = rows.getFirst();
        Integer correctChoice = nullableInt(question.get("correct_option"));
        if (correctChoice == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Câu này chưa có đáp án chuẩn.");
        }
        boolean correct = request.selectedChoice() != null && request.selectedChoice() == correctChoice;
        List<Map<String, Object>> options = jdbc.queryForList("""
                SELECT option_number,option_text FROM jlpt_option
                WHERE question_id=? ORDER BY order_index
                """, questionId);
        if (apiKey == null || apiKey.isBlank()) {
            return new JlptExplanationResponse(fallback(options, correctChoice), correctChoice, correct, false, 0);
        }
        List<Map<String, Object>> transcript = jdbc.queryForList("""
                SELECT t.text_ja,t.text_vi FROM jlpt_transcript_segment t
                LEFT JOIN jlpt_audio_clip c ON c.id=t.audio_clip_id
                WHERE t.mondai_id=? AND (t.audio_clip_id IS NULL OR c.question_id=?)
                ORDER BY t.order_index
                """, question.get("mondai_id"), questionId);

        Reference reference = Reference.of("JLPT_QUESTION", questionId);
        var charge = allowance.chargeAllowingRetryAfterRefund(userId, FEATURE, 1, reference, request.maxCp(), request.autoPay());
        var reservation = charge == null && !(allowance.enabled() && ContentReviewAccess.allowed(userId))
                ? legacyUsage.reserve(userId) : null;

        String explanation = "";
        try {
            explanation = callAi(questionContext(question, options, transcript, correctChoice));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // Keep practice usable when the configured AI provider is temporarily unavailable.
        } finally {
            if (explanation.isBlank()) {
                if (charge != null && !charge.duplicate()) allowance.refund(userId, FEATURE, reference);
                if (reservation != null) legacyUsage.release(reservation);
            }
        }
        if (explanation.isBlank()) {
            return new JlptExplanationResponse(fallback(options, correctChoice), correctChoice, correct, false, 0);
        }
        saveCache(questionId, explanation, correctChoice);
        int charged = charge != null && !charge.duplicate() ? charge.cpPaid() : 0;
        return new JlptExplanationResponse(explanation, correctChoice, correct, true, charged);
    }

    private String questionContext(
            Map<String, Object> question,
            List<Map<String, Object>> options,
            List<Map<String, Object>> transcript,
            int correctChoice) {
        StringBuilder context = new StringBuilder()
                .append("Phần thi: ").append(text(question.get("part_code")))
                .append("\nDạng câu: ").append(text(question.get("format_code")))
                .append("\nCâu hỏi: ").append(text(question.get("question_text")))
                .append("\nCác lựa chọn:");
        options.forEach(option -> context.append("\n")
                .append(number(option.get("option_number")).intValue()).append(". ")
                .append(text(option.get("option_text"))));
        context.append("\nĐáp án chuẩn: ").append(correctChoice);
        String passage = text(question.get("passage_ja"));
        if (!passage.isBlank()) context.append("\nPassage:\n").append(limit(passage, 9000));
        if (!transcript.isEmpty()) {
            context.append("\nTranscript:");
            for (Map<String, Object> segment : transcript) {
                context.append("\nJA: ").append(text(segment.get("text_ja")));
                String vi = text(segment.get("text_vi"));
                if (!vi.isBlank()) context.append("\nVI: ").append(vi);
                if (context.length() > 14000) break;
            }
        }
        String hanViet = hanVietReference(question, options, passage, transcript);
        if (!hanViet.isBlank()) {
            context.append("\nÂm Hán Việt tra từ điển nội bộ (Kanji: âm Hán Việt): ").append(hanViet);
        }
        return context.toString();
    }

    private String hanVietReference(
            Map<String, Object> question,
            List<Map<String, Object>> options,
            String passage,
            List<Map<String, Object>> transcript) {
        StringBuilder source = new StringBuilder(text(question.get("question_text"))).append(' ').append(passage);
        options.forEach(option -> source.append(' ').append(text(option.get("option_text"))));
        transcript.forEach(segment -> source.append(' ').append(text(segment.get("text_ja"))));

        Set<String> characters = new LinkedHashSet<>();
        source.toString().codePoints()
                .filter(codePoint -> Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN)
                .distinct()
                .limit(80)
                .mapToObj(codePoint -> new String(Character.toChars(codePoint)))
                .forEach(characters::add);
        if (characters.isEmpty()) return "";

        List<String> parameters = new ArrayList<>(characters);
        String placeholders = String.join(",", java.util.Collections.nCopies(parameters.size(), "?"));
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT `character` AS kanji_character,han_viet FROM kanji "
                        + "WHERE `character` IN (" + placeholders + ") "
                        + "AND han_viet IS NOT NULL AND TRIM(han_viet)<>''",
                parameters.toArray());
        return rows.stream()
                .map(row -> text(row.get("kanji_character")) + ": " + text(row.get("han_viet")))
                .reduce((left, right) -> left + "; " + right)
                .orElse("");
    }

    String callAi(String context) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("temperature", 0.2);
        payload.put("max_tokens", 900);
        payload.put("messages", new Object[]{
                Map.of("role", "system", "content", SYSTEM_PROMPT),
                Map.of("role", "user", "content", context)
        });
        String endpoint = apiBaseUrl == null || apiBaseUrl.isBlank()
                ? "https://openrouter.ai/api/v1/chat/completions"
                : apiBaseUrl.replaceAll("/+$", "") + "/chat/completions";
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(35))
                .header("Authorization", "Bearer " + com.jlas.common.ai.AiFeature.JLPT_EXPLAIN.apiKey(apiKey))
                .header("Content-Type", "application/json")
                .header("HTTP-Referer", siteUrl)
                .header("X-Title", "JLAS JLPT Practice")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) return "";
        if (usageLog != null) usageLog.recordOpenRouter(com.jlas.common.ai.AiFeature.JLPT_EXPLAIN, String.valueOf(payload.get("model")), response.body());
        return objectMapper.readTree(response.body()).path("choices").path(0)
                .path("message").path("content").asText("").trim();
    }

    private String fallback(List<Map<String, Object>> options, int correctChoice) {
        String correctText = options.stream()
                .filter(option -> number(option.get("option_number")).intValue() == correctChoice)
                .map(option -> text(option.get("option_text"))).findFirst().orElse("");
        return "Đáp án đúng: " + correctChoice + " - " + correctText + "."
                + "\nTừ vựng / Ngữ pháp: Chưa có giải thích chi tiết vì dịch vụ AI chưa được cấu hình hoặc đang gián đoạn."
                + "\nDịch câu: —"
                + "\nTham khảo: Hãy đối chiếu từ khóa của câu với nghĩa và cách dùng của từng lựa chọn.";
    }

    private static Number number(Object value) {
        return (Number) value;
    }

    private static Integer nullableInt(Object value) {
        return value == null ? null : number(value).intValue();
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static String limit(String value, int length) {
        return value.length() <= length ? value : value.substring(0, length) + "…";
    }
}
