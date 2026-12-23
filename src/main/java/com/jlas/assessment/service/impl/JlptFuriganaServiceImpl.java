package com.jlas.assessment.service.impl;

import com.jlas.learning.service.impl.text.GeneratedFurigana;
import com.jlas.assessment.service.JlptFuriganaService;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class JlptFuriganaServiceImpl implements JlptFuriganaService {

    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern RUBY_READING = Pattern.compile(
            "<(?:rt|rp)(?:\\s[^>]*)?>.*?</(?:rt|rp)\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern RUBY_TAG = Pattern.compile(
            "</?ruby(?:\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);

    @Override
    public List<String> annotate(List<String> texts) {
        return texts.stream().map(this::annotateFragment).toList();
    }

    private String annotateFragment(String fragment) {
        // Dữ liệu đề có thể đã chứa ruby + rp fallback. Bỏ annotation cũ trước khi
        // phân tích lại để tránh kết quả dạng 画家(がか) hoặc ruby lồng nhau.
        fragment = RUBY_TAG.matcher(RUBY_READING.matcher(fragment).replaceAll("")).replaceAll("");
        StringBuilder result = new StringBuilder();
        Matcher matcher = HTML_TAG.matcher(fragment);
        int cursor = 0;
        while (matcher.find()) {
            result.append(annotateText(fragment.substring(cursor, matcher.start())));
            result.append(allowedTag(matcher.group()));
            cursor = matcher.end();
        }
        result.append(annotateText(fragment.substring(cursor)));
        return result.toString();
    }

    private String annotateText(String text) {
        if (text.isEmpty()) return "";
        StringBuilder result = new StringBuilder();
        Matcher whitespace = WHITESPACE.matcher(text);
        int cursor = 0;
        while (whitespace.find()) {
            result.append(annotateChunk(text.substring(cursor, whitespace.start())));
            result.append(escape(whitespace.group()));
            cursor = whitespace.end();
        }
        result.append(annotateChunk(text.substring(cursor)));
        return result.toString();
    }

    private String annotateChunk(String text) {
        if (text.isBlank()) return escape(text);
        // Shared with Learning: okurigana stay outside the ruby and Kanji numbers are read with their counter.
        StringBuilder result = new StringBuilder();
        for (GeneratedFurigana.Piece piece : GeneratedFurigana.pieces(text)) {
            if (piece.reading() == null) {
                result.append(escape(piece.text()));
            } else {
                result.append("<ruby>").append(escape(piece.text())).append("<rt>")
                        .append(escape(piece.reading())).append("</rt></ruby>");
            }
        }
        return result.toString();
    }

    private String allowedTag(String tag) {
        String normalized = tag.replaceAll("\\s+", "").toLowerCase();
        return switch (normalized) {
            case "<u>", "</u>", "<br>", "<br/>", "<b>", "</b>", "<strong>", "</strong>" -> normalized;
            default -> "";
        };
    }

    private String escape(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
