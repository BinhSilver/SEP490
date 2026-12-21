package com.jlas.dictionary.controller;

import com.jlas.dictionary.entity.Textbook;
import com.jlas.dictionary.repository.LessonRepository;
import com.jlas.dictionary.repository.TextbookRepository;
import com.jlas.dictionary.service.impl.DictionaryKanjiPrintService;
import com.jlas.dictionary.service.DictionaryPageMetadata;
import com.jlas.dictionary.service.TextbookAccessPolicy;
import com.jlas.common.exception.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Trang Thymeleaf duyệt giáo trình số hoá. Chỉ trả view name;
 * dữ liệu do trang tự gọi /api/dictionary/** với JWT của người dùng
 * (cùng cách với /profile, /goals) nên quyền xem DRAFT/PUBLISHED luôn theo đúng role.
 * /textbooks/** nằm trong anyRequest().authenticated() của SecurityConfig:
 * khách chưa đăng nhập bị chuyển về /login?redirect=... và quay lại sau khi đăng nhập.
 */
@Controller
@RequiredArgsConstructor
public class DictionaryPageController {

    private static final String SKILL_ONYOMI = "ONYOMI";
    /** Sách không học được (khách): về danh sách, textbooks.js mở hộp thoại theo tham số này. */
    static final String PREMIUM_REDIRECT = "redirect:/textbooks?premium=required";

    private final LessonRepository lessonRepository;
    private final TextbookRepository textbookRepository;
    private final TextbookAccessPolicy accessPolicy;
    private final com.jlas.flashcard.repository.FlashcardTextbookLinks flashcardLinks;
    private final DictionaryKanjiPrintService kanjiPrint;
    private final DictionaryPageMetadata pageMetadata;

    public record SearchTab(String key, String label, String heading, String description) {}

    private static final List<SearchTab> SEARCH_TABS = List.of(
            new SearchTab("word", "Từ vựng", "Từ điển Nhật–Việt",
                    "Tra từ tiếng Nhật bằng Kanji, Hiragana, Katakana hoặc Romaji. Xem cách đọc, nghĩa tiếng Việt và ví dụ sử dụng."),
            new SearchTab("kanji", "Hán tự", "Tra cứu Kanji",
                    "Tìm chữ Kanji bằng nét viết tay hoặc bộ thủ. Xem thứ tự nét, âm On, âm Kun và nghĩa tiếng Việt."),
            new SearchTab("example", "Mẫu câu", "Tra cứu mẫu câu tiếng Nhật",
                    "Tìm câu ví dụ tiếng Nhật theo từ khóa và xem bản dịch tiếng Việt để hiểu cách dùng từ trong ngữ cảnh."),
            new SearchTab("grammar", "Ngữ pháp", "Tra cứu ngữ pháp tiếng Nhật",
                    "Tra cứu mẫu ngữ pháp tiếng Nhật, xem cấu trúc, cách dùng và ví dụ minh họa để luyện đặt câu."));

    @GetMapping({"/dictionary", "/dictionary/"})
    public ResponseEntity<Void> dictionaryRedirect(@RequestParam(required = false) String q) {
        String location = q == null || q.isBlank() ? "/search"
                : "/search/word/" + URLEncoder.encode(q, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY).location(URI.create(location)).build();
    }

    @GetMapping({"/dictionary/index.html", "/search", "/search/{tab:word|kanji|example|grammar}",
            "/search/{tab:word|kanji|example|grammar}/{query}",
            "/search/grammar_details/{id}"})
    public String page(@PathVariable(required = false) String tab, @PathVariable(required = false) String id,
                       @PathVariable(required = false) String query, HttpServletRequest request, Model model) {
        String key = id != null ? "grammar" : tab;
        SearchTab current = SEARCH_TABS.stream().filter(t -> t.key().equals(key)).findFirst().orElse(SEARCH_TABS.getFirst());
        if (tab == null && id == null && request.getRequestURI().endsWith("/dictionary/index.html")) {
            query = request.getParameter("q");
            if (query != null && query.isBlank()) query = null;
        }
        model.addAttribute("searchTabs", SEARCH_TABS);
        model.addAttribute("currentTab", current);
        model.addAttribute("searchPage", pageMetadata.resolve(
                current.key(), current.heading(), current.description(), query, id));
        return "dictionary/index";
    }

    /** The dictionary writing sheet uses dictionary content and does not require a JLPT path. */
    @GetMapping("/dictionary/kanji/{character}/print")
    public String printKanji(@PathVariable String character, Model model, HttpServletResponse response) {
        try {
            model.addAttribute("sheet", kanjiPrint.sheet(character));
        } catch (ApiException e) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            model.addAttribute("printError", e.getMessage());
        }
        return "jlptpath/print";
    }

    @GetMapping("/textbooks")
    public String textbooks(Model model) {
        model.addAttribute("layoutMode", "app");
        return "textbooks/index";
    }

    /**
     * Màn hình quản lý cây nội dung cho CONTENT_CREATOR. Trang chỉ là khung: dữ liệu do JS gọi
     * /api/dictionary/manage/** với JWT, và các endpoint đó đã có @PreAuthorize nên vai khác mở
     * trang này cũng chỉ nhận 403 từ API, không thấy gì.
     */
    @GetMapping("/textbooks/manage")
    public String manageTextbooks(Model model) {
        model.addAttribute("layoutMode", "app");
        return "textbooks/manage";
    }

    /**
     * [JLAS2-17] Trang tạo giáo trình theo 3 bước (thay modal "Thêm giáo trình"). Cũng chỉ là khung: JS gọi đúng các
     * API modal cũ (POST /api/dictionary/textbooks, upload thumbnail) — đều @PreAuthorize CONTENT_CREATOR.
     * Đặt dưới /textbooks/manage (không phải /admin/**: SecurityConfig chỉ mở /admin/** cho MODERATOR/ADMIN).
     */
    @GetMapping("/textbooks/manage/new")
    public String newTextbook(Model model) {
        model.addAttribute("layoutMode", "app");
        return "textbooks/textbook-new";
    }

    /**
     * [JLAS2-17] Trang thêm bài học theo 3 bước (thay modal "Thêm bài học"). Bài luôn thuộc một phần:
     * ?unitId= chọn sẵn phần (từ nút "+" của phần ở danh sách); không có thì trang cho chọn phần của giáo trình.
     */
    @GetMapping("/textbooks/manage/{textbookId}/lessons/new")
    public String newLesson(@PathVariable Long textbookId,
                            @org.springframework.web.bind.annotation.RequestParam(required = false) Long unitId,
                            Model model) {
        model.addAttribute("layoutMode", "app");
        model.addAttribute("textbookId", textbookId);
        model.addAttribute("unitId", unitId);
        return "textbooks/lesson-new";
    }

    /**
     * Trang biên soạn nội dung bên trong một bài (ngữ pháp, từ vựng; hội thoại sẽ thêm sau).
     * <p>
     * Tách khỏi /textbooks/manage vì đây là màn hình soạn thảo — trường văn bản dài, cấu trúc lồng —
     * còn màn quản lý là điều hướng và trạng thái. Không đụng mapping /textbooks/{textbookId}/lessons/{id}:
     * đường dẫn này có "lessons" ở segment thứ hai nên không khớp mẫu đó.
     */
    @GetMapping("/textbooks/lessons/{lessonId}/edit")
    public String editLessonContent(@PathVariable Long lessonId, Model model) {
        model.addAttribute("layoutMode", "app");
        model.addAttribute("lessonId", lessonId);
        return "textbooks/lesson-editor";
    }

    @GetMapping("/textbooks/{textbookId}")
    public String textbookUnits(@PathVariable Long textbookId, Model model) {
        var textbook = textbookRepository.findById(textbookId);
        // Sách riêng của lộ trình (LP-OWNED-/LP-REVIEWED-): lộ trình không có trang mục lục tương ứng → về danh sách Giáo trình.
        if (textbook.map(TextbookAccessPolicy::isLearningPathBook).orElse(false)) return "redirect:/textbooks";
        // Khóa MỌI sách không học được, kể cả sách nguồn lộ trình (ngoại lệ chỉ áp cho API). Không tồn tại → để API báo 404.
        if (textbook.map(this::isLocked).orElse(false)) return PREMIUM_REDIRECT;
        model.addAttribute("layoutMode", "app");
        model.addAttribute("textbookId", textbookId);
        return "textbooks/units";
    }

    /**
     * Bài Onyomi (giáo trình Âm On-Kun) không có content_item: nội dung là quy tắc chuyển âm (conversion_rule
     * + ví dụ) do trang /learning/onyomi/lessons/{id} hiển thị — chuyển hướng như /learning/lesson/{id} đang làm,
     * thay vì để trang giáo trình báo "Bài này chưa có Kanji".
     */
    @GetMapping("/textbooks/{textbookId}/lessons/{lessonId}")
    public String lesson(@PathVariable Long textbookId, @PathVariable Long lessonId, Model model) {
        var lesson = lessonRepository.findWithUnitById(lessonId);
        boolean onyomi = lesson.map(l -> SKILL_ONYOMI.equals(l.getSkill())).orElse(false);
        if (onyomi) return "redirect:/learning/onyomi/lessons/" + lessonId;
        // Xét theo sách THẬT của bài (không tin textbookId trên URL).
        // Bài của sách riêng lộ trình: dữ liệu kiểu lộ trình, chỉ trang lộ trình hiển thị đúng → chuyển sang đó (TRƯỚC kiểm Premium).
        if (lesson.map(l -> TextbookAccessPolicy.isLearningPathBook(l.getUnit().getTextbook())).orElse(false)) {
            return "redirect:/learning/lesson/" + lessonId;
        }
        if (lesson.map(l -> isLocked(l.getUnit().getTextbook())).orElse(false)) return PREMIUM_REDIRECT;
        model.addAttribute("layoutMode", "app");
        model.addAttribute("textbookId", textbookId);
        model.addAttribute("lessonId", lessonId);
        // Bộ flashcard sinh từ chính bài này (phần Từ vựng / Hán tự), nếu có.
        var links = flashcardLinks.forLesson(lessonId);
        model.addAttribute("flashcardLinks", links);
        // Nút "Ôn tập bằng Flashcard" ở tab Từ vựng mở thẳng bộ từ vựng của bài.
        model.addAttribute("flashcardVocabSetId", links.stream().filter(link -> !link.kanji())
                .map(com.jlas.flashcard.repository.FlashcardTextbookLinks.Link::setId).findFirst().orElse(null));
        return "textbooks/lesson";
    }

    private boolean isLocked(Textbook textbook) {
        return !TextbookAccessPolicy.canStudy(accessPolicy.currentViewer(), textbook);
    }
}
