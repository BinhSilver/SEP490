package com.jlas.shadowing.service;

import com.jlas.shadowing.model.Subtitle;
import com.jlas.shadowing.model.practice.QuestionEvidencePlan;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Static, AI-free quality filters for newly generated shadowing listening questions. */
final class QuestionQuality {
    private static final Pattern REPEAT_4 = Pattern.compile("(.{1,4})\\1{3,}");
    private static final Pattern FILLER_ONLY = Pattern.compile("^(?:えー+|あー+|うん+|はい|ええ+|ああ+|あのー*|えっ+|笑+|w+|ｗ+|あ?は{3,})+$");
    private static final Pattern LEADING_PUNCT = Pattern.compile("^[\\s「『（(【\\[\"“'‘、,。.…・]+");
    private static final Pattern SENTENCE_END = Pattern.compile(".*[。.!！?？]$");
    private static final Pattern ENDS_WITH_HAN = Pattern.compile(".*\\p{IsHan}$");
    private static final Pattern KANA_THEN_NON_HIRAGANA = Pattern.compile("^[ぁ-ん][ァ-ヶー].*");
    private static final Pattern CONTENT_TERMS = Pattern.compile("[\\p{IsHan}\\p{IsKatakana}ー]+");
    private static final Pattern NEGATIVE_POLARITY = Pattern.compile(
            "(?:ない|なかっ|ません|ずに|ダメ|だめ|駄目|いけ|[うくぐすつぬぶむる]な[。！!？?\\s]*$)");
    private static final Pattern VIETNAMESE_DIACRITIC = Pattern.compile(
            "[ăâđêôơưĂÂĐÊÔƠƯáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ"
                    + "ÁÀẢÃẠẤẦẨẪẬẮẰẲẴẶÉÈẺẼẸẾỀỂỄỆÍÌỈĨỊÓÒỎÕỌỐỒỔỖỘỚỜỞỠỢÚÙỦŨỤỨỪỬỮỰÝỲỶỸỴ]");
    private static final Pattern HAS_CLAUSE_PARTICLE = Pattern.compile(".*[はがをにでへとからのでも、].*");
    private static final List<String> HARD_MID_SENTENCE_PREFIXES = List.of(
            "を", "ー",
            "ぁ", "ぃ", "ぅ", "ぇ", "ぉ", "ゃ", "ゅ", "ょ", "っ",
            "ァ", "ィ", "ゥ", "ェ", "ォ", "ャ", "ュ", "ョ", "ッ");
    private static final List<String> SOFT_MID_SENTENCE_PREFIXES = List.of(
            "が", "に", "へ", "って", "けど", "ので");
    private static final List<String> COMMON_SOFT_WORDS = List.of(
            "がんば", "がっこう", "がいこく", "がくせい", "がまん",
            "にほん", "にっぽん", "にんじん", "にわ", "にっき", "にちよう",
            "へや", "へん", "へえ", "へた", "へいわ",
            "ってこと", "ってか");
    private static final String COUNTER_UNITS = "時分秒日週月年歳人つ個枚本台回番円%％";
    private static final List<String> ALL_LEVELS = List.of("EASY", "MEDIUM", "HARD");
    private static final Map<String, String> LEVEL_LABELS = Map.of(
            "EASY", "Dễ",
            "MEDIUM", "Vừa",
            "HARD", "Khó");
    private static final Map<String, String> KIND_LABELS = Map.of(
            "GAP", "Điền nội dung",
            "ACTION_SEQUENCE", "Hành động và thứ tự",
            "DETAIL", "Thông tin cụ thể",
            "REASON_PURPOSE", "Lý do và mục đích",
            "MAIN_IDEA", "Ý chính và kết luận",
            "PROBLEM_SOLUTION", "Vấn đề và giải pháp",
            "ATTITUDE_DECISION", "Thái độ và quyết định");

    private QuestionQuality() {}

    static boolean noise(String spoken) {
        String text = QuestionTranscript.spoken(spoken);
        if (text.isEmpty()) return true;
        String core = normalize(text);
        if (core.isEmpty()) return true;
        // Strip elongation mark so valid words like すごーーーい and punctuation-only runs like ………… aren't misread as noise repeats.
        String repeatCheck = core.replace("ー", "");
        if (!repeatCheck.isEmpty() && REPEAT_4.matcher(repeatCheck).find()) return true;
        if (FILLER_ONLY.matcher(core).matches()) return true;
        int total = core.codePointCount(0, core.length());
        if (total >= 8) {
            long distinct = core.codePoints().distinct().count();
            if (distinct <= 5 && distinct * 100L < total * 35L) return true;
        }
        return false;
    }

    static boolean repetitive(String spoken) {
        String core = normalize(QuestionTranscript.spoken(spoken));
        if (core.length() < 9) return false;
        for (int start = 0; start <= core.length() - 3; start++) {
            String chunk = core.substring(start, start + 3);
            if (countNonOverlapping(core, chunk) >= 3) return true;
        }
        return false;
    }

    /** Particles/chars that can never start a standalone Japanese utterance (even in hiragana-only N5 text). */
    static boolean startsMidSentence(String spoken) {
        String text = stripLeadingPunct(spoken);
        if (text.isEmpty()) return false;
        // Colloquial openers like ってことは / ってか start with っ but are complete utterance starters.
        for (String word : COMMON_SOFT_WORDS) {
            if (text.startsWith(word)) return false;
        }
        for (String prefix : HARD_MID_SENTENCE_PREFIXES) {
            if (text.startsWith(prefix)) return true;
        }
        return false;
    }

    static boolean startsWithSoftParticle(String spoken) {
        String text = stripLeadingPunct(spoken);
        if (text.isEmpty()) return false;
        for (String word : COMMON_SOFT_WORDS) {
            if (text.startsWith(word)) return false;
        }
        for (String prefix : SOFT_MID_SENTENCE_PREFIXES) {
            if (text.startsWith(prefix)) return true;
        }
        return false;
    }

    static boolean usableGapLine(Subtitle line) {
        return usableGapLine(line, null);
    }

    static boolean usableGapLine(Subtitle line, Subtitle previous) {
        if (line == null) return false;
        String text = QuestionTranscript.spoken(line.getText());
        if (text.length() < 5 || noise(text) || repetitive(text) || startsMidSentence(text)) return false;
        return !isCutContinuation(text, text, previous);
    }

    static boolean usablePlan(QuestionEvidencePlan plan, List<Subtitle> source) {
        if (plan == null || plan.sourceIds() == null || plan.sourceIds().isEmpty()) return false;
        List<Subtitle> evidence = QuestionTranscript.evidence(plan, source);
        if (evidence.size() != plan.sourceIds().size()) return false;
        if ("GAP".equals(plan.kind())) {
            if (evidence.size() != 1) return false;
            Subtitle line = evidence.get(0);
            Subtitle prev = previousLine(line, source);
            return usableGapLine(line, prev) && !gapLevels(line).isEmpty();
        }
        String quote = plan.answerQuote() == null ? "" : plan.answerQuote().strip();
        if (quote.isEmpty() || noise(quote) || startsMidSentence(quote)) return false;
        return !isTailOfCutPreviousLine(quote, evidence, source);
    }

    static int easyGapMaxChars(int chars) {
        return Math.max(5, (int) Math.ceil(chars * 0.45));
    }

    static int mediumGapMinChars(int chars) {
        return Math.max(5, (int) Math.ceil(chars * 0.30));
    }

    static int mediumGapMaxChars(int chars) {
        return (int) Math.floor(chars * 0.65);
    }

    /** Exact feasible [minGapChars, maxGapChars] for a GAP line and level matching validated(), or null if infeasible. */
    static int[] gapCharRange(Subtitle line, String level) {
        if (line == null || level == null) return null;
        String sentence = QuestionTranscript.spoken(line.getText());
        int chars = sentence.codePointCount(0, sentence.length());
        if (chars < 5) return null;
        if ("HARD".equals(level)) {
            double duration = line.getEndTime() - line.getStartTime();
            return chars >= 12 && chars <= 90 && duration <= 18.0 ? new int[]{chars, chars} : null;
        }
        int minG;
        int maxG;
        if ("EASY".equals(level)) {
            minG = 1;
            maxG = Math.min(chars - 1, easyGapMaxChars(chars));
        } else if ("MEDIUM".equals(level)) {
            minG = mediumGapMinChars(chars);
            maxG = Math.min(chars - 1, mediumGapMaxChars(chars));
        } else {
            return null;
        }
        if (minG > maxG) return null;
        int totalJp = ShadowingQuestionPreparationService.japaneseCount(sentence);
        int[] offsets = codePointOffsets(sentence, chars);
        int feasibleMin = -1;
        int feasibleMax = -1;
        for (int g = minG; g <= maxG; g++) {
            if (hasValidGapSpan(sentence, offsets, chars, totalJp, g)) {
                if (feasibleMin < 0) feasibleMin = g;
                feasibleMax = g;
            }
        }
        return feasibleMin < 0 ? null : new int[]{feasibleMin, feasibleMax};
    }

    static List<String> gapLevels(Subtitle line) {
        if (line == null) return List.of();
        List<String> levels = new ArrayList<>();
        for (String level : ALL_LEVELS) {
            if (gapCharRange(line, level) != null) levels.add(level);
        }
        return levels;
    }

    static String gapPromptConstraint(Subtitle line, String level) {
        if (line == null || level == null) return null;
        String sentence = QuestionTranscript.spoken(line.getText());
        int chars = sentence.codePointCount(0, sentence.length());
        int[] range = gapCharRange(line, level);
        if (range == null) return null;
        if ("HARD".equals(level)) {
            return "level=HARD. Dòng dài " + chars + " ký tự. Chép nguyên cả dòng.";
        }
        if ("MEDIUM".equals(level)) {
            return "level=MEDIUM. Dòng dài " + chars + " ký tự. Che " + range[0] + "–" + range[1]
                    + " ký tự liên tiếp, phải là cụm trọn nghĩa, giữ lại ≥4 chữ Nhật.";
        }
        return "level=EASY. Dòng dài " + chars + " ký tự. Che đúng một từ, tối đa " + range[1]
                + " ký tự, giữ lại ≥4 chữ Nhật.";
    }

    private static int[] codePointOffsets(String text, int chars) {
        int[] offsets = new int[chars + 1];
        int idx = 0;
        for (int cp = 0; cp < chars; cp++) {
            offsets[cp] = idx;
            idx = text.offsetByCodePoints(idx, 1);
        }
        offsets[chars] = idx;
        return offsets;
    }

    private static boolean hasValidGapSpan(String sentence, int[] offsets, int chars, int totalJp, int gapLen) {
        for (int start = 0; start + gapLen <= chars; start++) {
            String sub = sentence.substring(offsets[start], offsets[start + gapLen]);
            if (sub.codePoints().noneMatch(Character::isLetter)) continue;
            if (totalJp - ShadowingQuestionPreparationService.japaneseCount(sub) >= 4) return true;
        }
        return false;
    }

    /** Levels for which this evidence plan satisfies the difficulty rubric (uses gapLevels for GAP when source is provided). */
    static List<String> compatibleLevels(QuestionEvidencePlan plan) {
        return compatibleLevels(plan, List.of());
    }

    static List<String> compatibleLevels(QuestionEvidencePlan plan, List<Subtitle> source) {
        if (plan == null) return List.of();
        if ("GAP".equals(plan.kind())) {
            if (source == null || source.isEmpty()) return ALL_LEVELS;
            List<Subtitle> ev = QuestionTranscript.evidence(plan, source);
            return ev.size() == 1 ? gapLevels(ev.get(0)) : List.of();
        }
        int lines = plan.sourceIds() == null ? 0 : plan.sourceIds().size();
        String quote = plan.answerQuote() == null ? "" : plan.answerQuote().strip();
        return ALL_LEVELS.stream()
                .filter(level -> difficultyRubricError(level, plan.kind(), quote, lines) == null)
                .toList();
    }

    /** True if the plan can satisfy at least one level selected by the user without wasting AI retries. */
    static boolean planFitsLevels(QuestionEvidencePlan plan, Collection<String> levels) {
        return planFitsLevels(plan, levels, List.of());
    }

    static boolean planFitsLevels(QuestionEvidencePlan plan, Collection<String> levels, List<Subtitle> source) {
        if (plan == null || levels == null || levels.isEmpty()) return true;
        if ("GAP".equals(plan.kind())) {
            if (source == null || source.isEmpty()) return true;
            List<Subtitle> ev = QuestionTranscript.evidence(plan, source);
            if (ev.size() != 1) return false;
            List<String> feasible = gapLevels(ev.get(0));
            return levels.stream().anyMatch(feasible::contains);
        }
        int lines = plan.sourceIds() == null ? 0 : plan.sourceIds().size();
        String quote = plan.answerQuote() == null ? "" : plan.answerQuote().strip();
        for (String level : levels) {
            if (difficultyRubricError(level, plan.kind(), quote, lines) == null) return true;
        }
        return false;
    }

    /** Clear Vietnamese reason when a plan is skipped before calling AI due to selected levels. */
    static String levelMismatchReason(QuestionEvidencePlan plan, Collection<String> levels) {
        return levelMismatchReason(plan, levels, List.of());
    }

    static String levelMismatchReason(QuestionEvidencePlan plan, Collection<String> levels, List<Subtitle> source) {
        if (plan == null || levels == null || levels.isEmpty() || planFitsLevels(plan, levels, source)) {
            return null;
        }
        if ("GAP".equals(plan.kind())) {
            List<Subtitle> ev = QuestionTranscript.evidence(plan, source);
            if (ev.size() == 1 && levels.size() == 1) {
                Subtitle line = ev.get(0);
                String sentence = QuestionTranscript.spoken(line.getText());
                int chars = sentence.codePointCount(0, sentence.length());
                double duration = line.getEndTime() - line.getStartTime();
                String only = levels.iterator().next();
                if ("HARD".equals(only)) {
                    if (chars < 12) return "Dòng quá ngắn cho mức Khó (cần ít nhất 12 ký tự).";
                    if (chars > 90 || duration > 18.0) return "Dòng quá dài cho mức Khó.";
                }
                if ("MEDIUM".equals(only)) {
                    return "Dòng quá ngắn hoặc không đủ độ dài chỗ trống cho mức Vừa.";
                }
                if ("EASY".equals(only)) {
                    return "Dòng quá ngắn để che chỗ trống mức Dễ mà vẫn còn đủ ngữ cảnh.";
                }
            }
            List<String> compatible = compatibleLevels(plan, source);
            if (!compatible.isEmpty()) {
                String names = compatible.stream()
                        .map(lvl -> LEVEL_LABELS.getOrDefault(lvl, lvl))
                        .collect(Collectors.joining(", "));
                return "Dòng phụ đề không đủ độ dài cho các mức đã chọn (chỉ phù hợp mức " + names + ").";
            }
            return "Dòng phụ đề không đủ độ dài để tạo câu Điền nội dung.";
        }
        int lines = plan.sourceIds() == null ? 0 : plan.sourceIds().size();
        if (levels.size() == 1) {
            String only = levels.iterator().next();
            if ("HARD".equals(only)) {
                return lines < 2
                        ? "Dẫn chứng không đủ dòng cho mức Khó."
                        : "Dẫn chứng chỉ là một từ ngắn nên chưa phù hợp mức Khó.";
            }
            if ("EASY".equals(only)) {
                return lines > 2
                        ? "Dẫn chứng có quá nhiều dòng (tối đa 2 dòng) cho mức Dễ."
                        : "Dạng " + KIND_LABELS.getOrDefault(plan.kind(), plan.kind()) + " không phù hợp mức Dễ.";
            }
        }
        List<String> compatible = compatibleLevels(plan, source);
        if (!compatible.isEmpty()) {
            String names = compatible.stream()
                    .map(lvl -> LEVEL_LABELS.getOrDefault(lvl, lvl))
                    .collect(Collectors.joining(", "));
            return "Dẫn chứng không phù hợp các mức đã chọn (chỉ phù hợp mức " + names + ").";
        }
        return "Dẫn chứng không phù hợp các mức đã chọn.";
    }

    static String rejectReason(ShadowingQuestionAiClient.AiQuestion candidate,
                               List<Subtitle> evidence, List<Subtitle> all) {
        if (candidate == null || evidence == null || evidence.isEmpty()) return null;

        String explanation = candidate.explanation() == null ? "" : candidate.explanation();
        if (mentionsSubtitleId(explanation, candidate, evidence, all)) {
            return "Giải thích không được nhắc ID phụ đề; hãy trích lời tiếng Nhật.";
        }

        if ("GAP".equals(candidate.kind())) {
            String line = QuestionTranscript.spoken(evidence.get(0).getText());
            Subtitle prev = previousLine(evidence.get(0), all);
            if (noise(line) || repetitive(line) || startsMidSentence(line) || isCutContinuation(line, line, prev)) {
                return "Dòng phụ đề là tiếng đệm/lặp hoặc bị cắt giữa câu.";
            }
            if ("EASY".equals(candidate.level()) || "MEDIUM".equals(candidate.level())) {
                String answer = candidate.answer() == null ? "" : candidate.answer().strip();
                int idx = answer.isEmpty() ? -1 : line.indexOf(answer);
                if (idx >= 0) {
                    String visible = line.substring(0, idx) + line.substring(idx + answer.length());
                    if (noise(visible)) {
                        return "Phần câu còn hiện ra sau khi che là tiếng đệm hoặc nhiễu.";
                    }
                }
            }
            return null;
        }

        if (!hasVietnameseDiacritic(explanation)) {
            return "Giải thích phải viết bằng tiếng Việt (có thể trích cụm tiếng Nhật ngắn trong 「」).";
        }

        String answer = candidate.answer() == null ? "" : candidate.answer().strip();
        if (noise(answer) || startsMidSentence(answer)) {
            return "Đáp án là tiếng đệm hoặc mảnh câu bị cắt đầu.";
        }

        String evidenceNormalized = evidence.stream()
                .map(line -> normalize(QuestionTranscript.spoken(line.getText())))
                .collect(Collectors.joining());
        if (candidate.choices() != null) {
            for (String rawChoice : candidate.choices()) {
                String choice = rawChoice == null ? "" : rawChoice.strip();
                if (noise(choice) || startsMidSentence(choice)) {
                    return "Lựa chọn chứa tiếng đệm hoặc mảnh câu bị cắt đầu.";
                }
                if (!choice.equals(answer)) {
                    String normChoice = normalize(choice);
                    if (normChoice.length() >= 4 && evidenceNormalized.contains(normChoice)) {
                        return "Lựa chọn sai cũng có trong lời nói nên có thể đúng; hãy đổi thông tin chính của đáp án.";
                    }
                    if (normChoice.length() >= 4 && allContentTermsInEvidence(choice, evidence)) {
                        return "Lựa chọn sai dùng toàn bộ từ chính đã có trong lời nói nên có thể cũng đúng; hãy đổi thông tin chính của lựa chọn.";
                    }
                }
            }
        }

        if (isTailOfCutPreviousLine(answer, evidence, all)) {
            return "Đáp án là phần đuôi của câu bị cắt sang dòng sau.";
        }

        return difficultyRubricError(candidate.level(), candidate.kind(), answer, evidence.size());
    }

    private static boolean mentionsSubtitleId(String explanation, ShadowingQuestionAiClient.AiQuestion candidate,
                                              List<Subtitle> evidence, List<Subtitle> all) {
        if (explanation.isBlank()) return false;
        Set<Long> forbidden = new HashSet<>();
        if (candidate.subtitleIds() != null) forbidden.addAll(candidate.subtitleIds());
        for (Subtitle s : evidence) if (s.getId() != null) forbidden.add(s.getId());
        if (all != null && !all.isEmpty()) {
            List<Long> evIds = evidence.stream().map(Subtitle::getId).filter(id -> id != null).toList();
            forbidden.addAll(QuestionTranscript.neighbors(evIds, all));
        }
        for (Long id : forbidden) {
            if (id == null) continue;
            // Small IDs on local DBs can collide with clock/counter phrases like 「3時」; exclude unit suffixes below 1000.
            String lookahead = id < 1000 ? "(?![\\d" + COUNTER_UNITS + "])" : "(?!\\d)";
            Pattern token = Pattern.compile("(?<!\\d)" + id + lookahead);
            if (token.matcher(explanation).find()) return true;
        }
        return false;
    }

    private static Subtitle previousLine(Subtitle target, List<Subtitle> all) {
        if (target == null || target.getId() == null || all == null || all.isEmpty()) return null;
        for (int i = 1; i < all.size(); i++) {
            if (target.getId().equals(all.get(i).getId())) return all.get(i - 1);
        }
        return null;
    }

    private static boolean isTailOfCutPreviousLine(String answer, List<Subtitle> evidence, List<Subtitle> all) {
        if (answer.isEmpty() || all == null || all.isEmpty()) return false;
        Map<Long, Integer> indexById = new HashMap<>();
        for (int i = 0; i < all.size(); i++) {
            Long id = all.get(i).getId();
            if (id != null) indexById.put(id, i);
        }
        for (Subtitle ev : evidence) {
            Integer idx = ev.getId() == null ? null : indexById.get(ev.getId());
            if (idx == null || idx <= 0) continue;
            String current = QuestionTranscript.spoken(ev.getText());
            if (isCutContinuation(answer, current, all.get(idx - 1))) return true;
        }
        return false;
    }

    /** Only flags genuine mid-word/particle continuations across an unpunctuated line break, not normal auto-caption lines. */
    private static boolean isCutContinuation(String answer, String current, Subtitle previous) {
        if (previous == null) return false;
        String prev = QuestionTranscript.spoken(previous.getText());
        if (prev.isEmpty() || SENTENCE_END.matcher(prev).matches()) return false;
        if (!current.startsWith(answer)) return false;
        if (startsWithSoftParticle(answer)) return true;
        return ENDS_WITH_HAN.matcher(prev).matches() && KANA_THEN_NON_HIRAGANA.matcher(answer).matches();
    }

    private static String difficultyRubricError(String level, String kind, String answer, int lines) {
        if ("EASY".equals(level)) {
            if (lines > 2) {
                return "Mức Dễ chưa đúng thang độ khó: tối đa 2 dòng dẫn chứng.";
            }
            if ("MAIN_IDEA".equals(kind) || "PROBLEM_SOLUTION".equals(kind)) {
                return "Mức Dễ chưa đúng thang độ khó: không dùng dạng " + kind + ".";
            }
        } else if ("HARD".equals(level)) {
            if (lines < 2) {
                return "Mức Khó chưa đúng thang độ khó: cần ít nhất 2 dòng dẫn chứng.";
            }
            if ("DETAIL".equals(kind) && normalize(answer).length() <= 10
                    && !HAS_CLAUSE_PARTICLE.matcher(answer).matches()) {
                return "Mức Khó chưa đúng thang độ khó: không dùng DETAIL chỉ hỏi một từ ngắn.";
            }
        }
        return null;
    }

    private static String stripLeadingPunct(String spoken) {
        return LEADING_PUNCT.matcher(QuestionTranscript.spoken(spoken)).replaceFirst("");
    }

    private static int countNonOverlapping(String text, String needle) {
        int count = 0;
        int offset = 0;
        while ((offset = text.indexOf(needle, offset)) >= 0) {
            count++;
            offset += needle.length();
        }
        return count;
    }

    private static boolean hasVietnameseDiacritic(String text) {
        if (text == null || text.isBlank()) return false;
        String nfc = Normalizer.normalize(text, Normalizer.Form.NFC);
        return VIETNAMESE_DIACRITIC.matcher(nfc).find();
    }

    private static boolean negative(String text) {
        return text != null && NEGATIVE_POLARITY.matcher(text).find();
    }

    private static boolean allContentTermsInEvidence(String choice, List<Subtitle> evidence) {
        List<String> terms = new ArrayList<>();
        Matcher matcher = CONTENT_TERMS.matcher(choice);
        while (matcher.find()) {
            String term = normalize(matcher.group());
            if (!term.isEmpty()) terms.add(term);
        }
        // Require at least 2 content terms so one shared kanji/katakana word does not false-positive.
        if (terms.size() < 2) return false;
        boolean choiceNegative = negative(choice);
        for (int i = 0; i < evidence.size(); i++) {
            String single = QuestionTranscript.spoken(evidence.get(i).getText());
            if (matchesWindow(terms, choiceNegative, single)) return true;
            if (i + 1 < evidence.size()) {
                String pair = single + QuestionTranscript.spoken(evidence.get(i + 1).getText());
                if (matchesWindow(terms, choiceNegative, pair)) return true;
            }
        }
        return false;
    }

    private static boolean matchesWindow(List<String> terms, boolean choiceNegative, String windowText) {
        String windowNorm = normalize(windowText);
        if (!terms.stream().allMatch(windowNorm::contains)) return false;
        return choiceNegative == negative(windowText);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[\\p{P}\\p{Z}\\p{S}]+", "").strip();
    }
}
