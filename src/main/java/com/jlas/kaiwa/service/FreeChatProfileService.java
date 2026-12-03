package com.jlas.kaiwa.service;

import com.jlas.jlptpath.util.JpathOpenLevelRule;
import com.jlas.kaiwa.dto.FreeChatSettings;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Cài đặt thật sự dùng cho một lượt trò chuyện tự do. Người học chỉ chọn cách trả lời (thân mật / lịch sự); mọi thứ khác
 * do server quyết, kể cả khi trình duyệt còn gửi lựa chọn cũ: AI luôn chủ động, và nói theo cấp độ người học đang ở
 * (cấp đang mở của lộ trình JLPT → Smart Test gần nhất → N5).
 */
@Service
public class FreeChatProfileService {
    private static final Logger log = LoggerFactory.getLogger(FreeChatProfileService.class);
    private static final String DEFAULT_LEVEL = "n5";

    private final JdbcTemplate db;

    public FreeChatProfileService(JdbcTemplate db) {
        this.db = db;
    }

    public FreeChatSettings resolve(Long userId, FreeChatSettings requested) {
        FreeChatSettings settings = FreeChatSettings.defaults();
        settings.setStyle(requested != null && "polite".equals(requested.getStyle()) ? "polite" : "casual");
        settings.setLevel(level(userId));
        return settings;
    }

    String level(Long userId) {
        if (userId == null) return DEFAULT_LEVEL;
        try {
            List<String> open = db.queryForList("""
                    SELECT open_level FROM jpath_user_path
                    WHERE user_id = ? AND status IN ('ACTIVE', 'PAUSED') AND archived_at IS NULL
                    ORDER BY CASE status WHEN 'ACTIVE' THEN 0 ELSE 1 END, id DESC LIMIT 1
                    """, String.class, userId);
            if (!open.isEmpty()) return normalize(open.get(0));
            List<String> tested = db.queryForList("""
                    SELECT s.estimated_overall_level FROM assessment_attempt a
                    JOIN smart_test_session s ON s.attempt_id = a.id
                    WHERE a.user_id = ? AND a.status = 'SUBMITTED' AND s.estimated_overall_level IS NOT NULL
                    ORDER BY a.submitted_at DESC LIMIT 1
                    """, String.class, userId);
            return tested.isEmpty() ? DEFAULT_LEVEL : normalize(tested.get(0));
        } catch (DataAccessException e) {
            // The level only tunes the AI's wording: never fail a chat turn over it.
            log.warn("Free-chat level not read for user {}: {}", userId, e.getMessage());
            return DEFAULT_LEVEL;
        }
    }

    private static String normalize(String level) {
        return JpathOpenLevelRule.openLevel(level, null).toLowerCase(Locale.ROOT);
    }
}
