package com.jlas.cpath;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Questions are rebuilt on submission so neither answers nor scores come from the browser. */
@Service
public class CpathRoleplayService {
    private final JdbcTemplate db;
    private final CpathService path;

    public CpathRoleplayService(JdbcTemplate db, CpathService path) {
        this.db = db;
        this.path = path;
    }

    record Question(String id, String promptJa, String promptVi, String promptAudio,
                    String replyJa, List<String> options, int answer, boolean speaking,
                    String promptFurigana, List<String> optionsFurigana) {
        Map<String, Object> publicView() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", id);
            out.put("promptJa", promptJa);
            out.put("promptFurigana", promptFurigana == null ? "" : promptFurigana); // F195 (L11): furigana on quick practice
            out.put("promptVi", promptVi);
            out.put("promptAudioUrl", promptAudio);
            out.put("speaking", speaking);
            if (speaking) out.put("replyJa", replyJa);
            else {
                out.put("options", options);
                out.put("optionsFurigana", optionsFurigana);
            }
            return out;
        }
    }

    /** practice = the learner's own paused or finished path: open for review, nothing is saved (owner 28/11). */
    private record Context(long pathId, String goal, String scope, String code, boolean practice) {}

    private Context context(Long userId, String scope, String code) {
        if (!List.of("goal", "topic", "situation").contains(scope))
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Loại bài nhập vai không hợp lệ.");
        if (!"goal".equals(scope) && (code == null || code.isBlank()))
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Thiếu mã chủ đề hoặc tình huống.");
        List<Map<String, Object>> paths;
        if ("situation".equals(scope)) {
            paths = db.queryForList("SELECT p.id, p.goal_code FROM cpath_user_path p "
                    + "JOIN cpath_topic t ON t.goal_code = p.goal_code "
                    + "JOIN cpath_situation s ON s.topic_code = t.code AND s.code = ? "
                    + "WHERE p.user_id = ? AND p.status = 'ACTIVE' ORDER BY p.role = 'MAIN' DESC, p.id DESC LIMIT 1", code, userId);
        } else if ("topic".equals(scope)) {
            paths = db.queryForList("SELECT p.id, p.goal_code FROM cpath_user_path p "
                    + "JOIN cpath_topic t ON t.goal_code = p.goal_code AND t.code = ? "
                    + "WHERE p.user_id = ? AND p.status = 'ACTIVE' ORDER BY p.role = 'MAIN' DESC, p.id DESC LIMIT 1", code, userId);
        } else {
            paths = db.queryForList("SELECT id, goal_code FROM cpath_user_path WHERE user_id = ? AND role = 'MAIN' AND status = 'ACTIVE' ORDER BY id DESC LIMIT 1", userId);
        }
        boolean practice = false;
        if (paths.isEmpty() && !"goal".equals(scope)) {
            // [JLAS-W0108] owner 28/11: a paused or finished path of the learner opens in review mode
            String join = "situation".equals(scope)
                    ? "JOIN cpath_topic t ON t.goal_code = p.goal_code JOIN cpath_situation s ON s.topic_code = t.code AND s.code = ? "
                    : "JOIN cpath_topic t ON t.goal_code = p.goal_code AND t.code = ? ";
            paths = db.queryForList("SELECT p.id, p.goal_code FROM cpath_user_path p " + join
                    + "WHERE p.user_id = ? AND p.status IN ('PAUSED','DONE') ORDER BY p.id DESC LIMIT 1", code, userId);
            practice = !paths.isEmpty();
        }
        if (paths.isEmpty()) {
            // F95 (13/11): a learner who has a path but opens an unknown / other-goal code gets the content message,
            // not "no path"
            Integer active = "goal".equals(scope) ? Integer.valueOf(0)
                    : db.queryForObject("SELECT COUNT(*) FROM cpath_user_path WHERE user_id = ? AND status = 'ACTIVE'", Integer.class, userId);
            throw new ApiException(ErrorCode.NOT_FOUND, active != null && active > 0
                    ? "Nội dung không thuộc lộ trình hiện tại." : "Bạn chưa có lộ trình giao tiếp.");
        }
        long id = ((Number) paths.get(0).get("id")).longValue();
        String goal = String.valueOf(paths.get(0).get("goal_code"));
        if (!"goal".equals(scope)) {
            String sql = "topic".equals(scope)
                    ? "SELECT COUNT(*) FROM cpath_topic WHERE code = ? AND goal_code = ?"
                    : "SELECT COUNT(*) FROM cpath_situation s JOIN cpath_topic t ON t.code = s.topic_code WHERE s.code = ? AND t.goal_code = ?";
            Integer count = db.queryForObject(sql, Integer.class, code, goal);
            if (count == null || count == 0) throw new ApiException(ErrorCode.NOT_FOUND, "Nội dung không thuộc lộ trình hiện tại.");
        }
        // a finished path is review only even while it still holds a study place (owner 28/11)
        if (!"goal".equals(scope) && path.isFinished(id)) practice = true;
        return new Context(id, goal, scope, code, practice);
    }

    private static String audio(Object value) {
        if (value == null || String.valueOf(value).isBlank()) return null;
        String s = String.valueOf(value);
        return s.startsWith("/") ? s : "/uploads/content-audio/" + s;
    }

    private static boolean learner(Map<String, Object> row) {
        Object value = row.get("learner");
        return value instanceof Boolean b ? b : value instanceof Number n && n.intValue() != 0;
    }

    private List<Question> questions(Context ctx) {
        List<Map<String, Object>> rows = db.queryForList("SELECT l.situation_code, l.line_order, l.learner, l.ja, l.furigana, l.vi, l.audio_path, s.topic_code "
                + "FROM cpath_line l JOIN cpath_situation s ON s.code = l.situation_code "
                + "JOIN cpath_topic t ON t.code = s.topic_code WHERE t.goal_code = ? "
                + "ORDER BY s.sort_order, l.situation_code, l.line_order", ctx.goal());
        // F204: a WORK learner gets lines (and wrong answers) only from the fields they chose, like the situation list
        Set<String> allowed = path.allowedTopics(db.queryForMap("SELECT * FROM cpath_user_path WHERE id = ?", ctx.pathId()));
        if (allowed != null) rows = rows.stream().filter(r -> allowed.contains(String.valueOf(r.get("topic_code")))).toList();
        Set<String> replies = new LinkedHashSet<>();
        Map<String, String> furiByJa = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) if (learner(row)) {
            replies.add(String.valueOf(row.get("ja")));
            if (row.get("furigana") != null) furiByJa.putIfAbsent(String.valueOf(row.get("ja")), String.valueOf(row.get("furigana")));
        }
        if (replies.size() < 4) throw new ApiException(ErrorCode.CONFLICT, "Mục tiêu chưa đủ câu đáp để tạo bài nhập vai.");
        List<Map<String, Object>> candidates = new ArrayList<>();
        Map<String, Object> previous = null;
        for (Map<String, Object> row : rows) {
            if (learner(row) && previous != null && previous.get("situation_code").equals(row.get("situation_code"))
                    && !learner(previous)) {
                boolean inScope = "goal".equals(ctx.scope()) || ("topic".equals(ctx.scope()) && ctx.code().equals(row.get("topic_code")))
                        || ("situation".equals(ctx.scope()) && ctx.code().equals(row.get("situation_code")));
                if (inScope) {
                    Map<String, Object> pair = new LinkedHashMap<>();
                    pair.put("situation_code", row.get("situation_code"));
                    pair.put("line_order", row.get("line_order"));
                    pair.put("ja", row.get("ja"));
                    pair.put("prompt", previous);
                    candidates.add(pair);
                }
            }
            previous = row;
        }
        Collections.shuffle(candidates, new Random(ctx.pathId() * 31 + ctx.scope().hashCode() * 17L + (ctx.code() == null ? 0 : ctx.code().hashCode())));
        int limit = "goal".equals(ctx.scope()) ? 15 : "topic".equals(ctx.scope()) ? 10 : 5;
        List<Map<String, Object>> chosen = candidates.subList(0, Math.min(limit, candidates.size()));
        if (chosen.isEmpty()) throw new ApiException(ErrorCode.CONFLICT, "Chưa có câu thoại để luyện nhập vai.");
        int speakingCount = "situation".equals(ctx.scope()) ? 0 : Math.min(5, Math.max(3, chosen.size() / 3));
        speakingCount = Math.min(speakingCount, Math.max(0, chosen.size() - 1));
        List<String> allReplies = new ArrayList<>(replies);
        List<Question> out = new ArrayList<>();
        for (int i = 0; i < chosen.size(); i++) {
            Map<String, Object> row = chosen.get(i);
            @SuppressWarnings("unchecked") Map<String, Object> prompt = (Map<String, Object>) row.get("prompt");
            String right = String.valueOf(row.get("ja"));
            String id = row.get("situation_code") + "-L" + row.get("line_order");
            boolean speaking = i >= chosen.size() - speakingCount;
            List<String> options = new ArrayList<>();
            int answer = -1;
            if (!speaking) {
                options.add(right);
                List<String> distractors = new ArrayList<>(allReplies);
                Collections.shuffle(distractors, new Random(id.hashCode()));
                for (String other : distractors) if (!other.equals(right) && !options.contains(other) && options.size() < 4) options.add(other);
                if (options.size() != 4) throw new ApiException(ErrorCode.CONFLICT, "Bài nhập vai chưa đủ phương án trả lời.");
                Collections.shuffle(options, new Random(ctx.pathId() + id.hashCode()));
                answer = options.indexOf(right);
            }
            List<String> optFuri = options.stream().map(o -> furiByJa.getOrDefault(o, "")).toList();
            out.add(new Question(id, String.valueOf(prompt.get("ja")), String.valueOf(prompt.getOrDefault("vi", "")),
                    audio(prompt.get("audio_path")), right, List.copyOf(options), answer, speaking,
                    prompt.get("furigana") == null ? "" : String.valueOf(prompt.get("furigana")), optFuri));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(Long userId, String scope, String code) {
        Context ctx = context(userId, scope, code);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scope", scope);
        out.put("goal", ctx.goal());
        out.put("code", code);
        out.put("passScore", "topic".equals(scope) ? 80 : 70);
        out.put("open", !"goal".equals(scope) || path.goalRetryOpen(userId));
        out.put("questions", questions(ctx).stream().map(Question::publicView).toList());
        out.put("practice", ctx.practice());
        out.put("display", CpathService.displayOf(db.queryForMap("SELECT * FROM cpath_user_path WHERE id = ?", ctx.pathId())));
        return out;
    }

    List<Question> gradingQuestions(Long userId, String scope, String code) {
        return questions(context(userId, scope, code));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> quickPick(Long userId, String code, String questionId, int optionIndex) {
        Question q = questions(context(userId, "situation", code)).stream()
                .filter(candidate -> candidate.id().equals(questionId) && !candidate.speaking())
                .findFirst().orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED,
                        "Câu luyện nhanh không hợp lệ."));
        if (optionIndex < 0 || optionIndex >= q.options().size()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Lựa chọn không hợp lệ.");
        }
        boolean correct = optionIndex == q.answer();
        Map<String, Object> verdict = new LinkedHashMap<>();
        verdict.put("correct", correct);
        if (!correct) {
            verdict.put("correctOptionIndex", q.answer());
            verdict.put("correctAnswer", q.options().get(q.answer()));
        }
        return verdict;
    }

    @Transactional
    public Map<String, Object> submit(Long userId, String scope, String code, Map<String, Integer> answers,
                                      Map<String, Integer> speakingScores) {
        Context ctx = context(userId, scope, code);
        List<Question> qs = questions(ctx);
        int correct = 0, choiceTotal = 0, speakSum = 0;
        List<Map<String, Object>> review = new ArrayList<>();
        for (Question q : qs) {
            if (q.speaking()) {
                Integer score = speakingScores.get(q.id());
                if (score != null) speakSum += Math.max(0, Math.min(100, score));
            } else {
                choiceTotal++;
                Integer answer = answers.get(q.id());
                if (answer == null || answer < 0 || answer >= 4) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Hãy trả lời đủ câu chọn đáp án.");
                boolean ok = answer == q.answer();
                if (ok) correct++;
                review.add(Map.of("id", q.id(), "ja", q.promptJa(), "correct", ok, "answer", q.replyJa()));
            }
        }
        int choiceScore = Math.round(100f * correct / choiceTotal);
        int speakCount = (int) qs.stream().filter(q -> q.speaking() && speakingScores.get(q.id()) != null).count();
        int speakScore = speakCount == 0 ? 0 : Math.round((float) speakSum / speakCount);
        int score = speakCount == 0 ? choiceScore : Math.round((choiceScore + speakScore) / 2f);
        boolean passed = score >= ("topic".equals(scope) ? 80 : 70);
        int cp = 0;
        if (ctx.practice()) {
            // review of a paused or finished path: no score, topic pass or CP is saved
        } else if ("goal".equals(scope)) cp = path.recordFallbackGoal(userId, score);
        else if ("topic".equals(scope)) {
            cp = path.recordTopicRoleplay(userId, ctx.code(), score);
            passed = path.topicPassed(userId, ctx.code());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("score", score);
        out.put("choiceScore", choiceScore);
        out.put("speakingScore", speakCount == 0 ? null : speakScore);
        out.put("speakingSkipped", speakCount == 0 && qs.stream().anyMatch(Question::speaking));
        out.put("correct", correct);
        out.put("total", choiceTotal);
        out.put("passed", passed);
        if ("topic".equals(scope)) {
            out.put("roleplayPassed", score >= 80);
            out.put("missingSpeak", score >= 80 && !passed);
        }
        out.put("cp", cp);
        out.put("practice", ctx.practice());
        out.put("review", review);
        return out;
    }
}
