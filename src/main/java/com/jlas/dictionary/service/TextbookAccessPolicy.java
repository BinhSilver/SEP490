package com.jlas.dictionary.service;

import com.jlas.auth.security.CurrentUser;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.common.security.ContentReviewAccess;
import com.jlas.dictionary.entity.Textbook;
import com.jlas.dictionary.repository.TextbookRepository;
import org.springframework.stereotype.Component;

/**
 * Quyền HỌC giáo trình (Giáo trình — /textbooks). Chỗ DUY NHẤT định nghĩa luật truy cập:
 * <ul>
 *   <li>Chưa đăng nhập: không xem được giáo trình nào (API → 401).</li>
 *   <li>Đã đăng nhập: học được MỌI sách — Nhập môn, N5–N1 và sách theo chủ đề — không cần Premium.</li>
 *   <li>Người duyệt nội dung ({@link Viewer#unrestricted()}, cùng điều kiện canViewDraft()) xem thêm được bản nháp
 *       (lọc ở DictionaryServiceImpl).</li>
 * </ul>
 * Sách chủ đề = không cấp JLPT và có bài gắn tag chủ đề, HOẶC sách giao tiếp của lộ trình ({@code LP-OWNED-COMM-*});
 * chỉ còn dùng để hiển thị.
 */
@Component
public class TextbookAccessPolicy {

    static final String COMMUNICATION_BOOK_PREFIX = "LP-OWNED-COMM-";

    /** Người xem của MỘT request. */
    public static final class Viewer {
        private final Long userId;
        private final boolean unrestricted;

        private Viewer(Long userId, boolean unrestricted) {
            this.userId = userId;
            this.unrestricted = unrestricted;
        }

        public boolean loggedIn() { return userId != null; }

        public boolean unrestricted() { return unrestricted; }
    }

    /** Người xem hiện tại (có thể là khách). */
    public Viewer currentViewer() {
        Long userId = CurrentUser.currentUserId().orElse(null);
        return new Viewer(userId, userId != null && ContentReviewAccess.allowed(userId));
    }

    /** Người xem hiện tại; khách → 401. */
    public Viewer requireViewer() {
        Viewer viewer = currentViewer();
        if (!viewer.loggedIn()) throw new ApiException(ErrorCode.UNAUTHORIZED, "Vui lòng đăng nhập để học sách điện tử.");
        return viewer;
    }

    // ── Phân loại sách ───────────────────────────────────────────────────────

    /** Sách chủ đề khi đã biết số bài gắn tag chủ đề của sách (danh sách tính sẵn 1 query cho cả lô). */
    public static boolean isTopicBook(Textbook textbook, long topicTaggedLessons) {
        String code = textbook.getSourceCode();
        if (code != null && code.startsWith(COMMUNICATION_BOOK_PREFIX)) return true;
        return isBlank(textbook.getJlptLevel()) && topicTaggedLessons > 0;
    }

    // ── Quyền học ───────────────────────────────────────────────────────────

    /** Học được sách này không: mọi sách đều mở cho người đã đăng nhập. Dùng cho cờ locked và route trang. */
    public static boolean canStudy(Viewer viewer, Textbook textbook) {
        return viewer.loggedIn();
    }

    /**
     * Sách của RIÊNG lộ trình (source_code {@code LP-OWNED-*} / {@code LP-REVIEWED-*}): dữ liệu theo kiểu lộ trình nên
     * trang Giáo trình không hiển thị đúng → route trang Giáo trình chuyển sang trang lộ trình. Sách của Giáo trình
     * (vd. Sekai N5, Bảng chữ cái) không thuộc loại này và từ 09/11/2026 cũng không còn cờ is_learning_path_source.
     */
    public static boolean isLearningPathBook(Textbook textbook) {
        String code = textbook.getSourceCode();
        return code != null && (code.startsWith(TextbookRepository.LEARNING_PATH_OWNED_PREFIX)
                || code.startsWith(TextbookRepository.LEARNING_PATH_REVIEWED_PREFIX));
    }

    /** Chặn API trả nội dung sách/bài: khách → 401. */
    public void requireApiAccess(Viewer viewer, Textbook textbook) {
        if (!canStudy(viewer, textbook)) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Vui lòng đăng nhập để học sách điện tử.");
        }
    }

    /** Cho API phụ của một bài (page-images, reading-images): khách → 401. */
    public void requireLessonApiAccess(Long lessonId) {
        requireViewer();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
