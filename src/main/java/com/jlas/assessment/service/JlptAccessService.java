package com.jlas.assessment.service;

import com.jlas.assessment.dto.JlptExamSummaryResponse;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.security.UserPrincipal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class JlptAccessService {

    private static final int FREE_EXAMS_PER_LEVEL = 3;
    private static final String FREE_PLAN = "FREE";
    private static final Set<String> UNRESTRICTED_ROLES = Set.of(
            "ROLE_ADMIN", "ROLE_SUPER_ADMIN", "ROLE_MODERATOR", "ROLE_CONTENT_CREATOR");

    private final JdbcTemplate jdbc;
    private final UserRepository users;

    @Transactional(readOnly = true)
    public List<JlptExamSummaryResponse> applyAccess(List<JlptExamSummaryResponse> exams, UserPrincipal principal) {
        boolean unrestricted = hasUnrestrictedAccess(principal);
        if (unrestricted || exams.isEmpty()) return exams;

        Map<String, Integer> ranks = jdbc.query("""
                SELECT exam_code, ROW_NUMBER() OVER (
                    PARTITION BY jlpt_level ORDER BY exam_year DESC, exam_month DESC, exam_code DESC
                ) AS exam_rank
                FROM jlpt_exam
                WHERE status = 'PUBLISHED'
                """, (rs, row) -> Map.entry(rs.getString("exam_code"), rs.getInt("exam_rank")))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        return exams.stream().map(exam -> new JlptExamSummaryResponse(
                exam.code(), exam.title(), exam.level(), exam.year(), exam.month(), exam.status(),
                exam.questionCount(), exam.durationMinutes(), ranks.getOrDefault(exam.code(), Integer.MAX_VALUE)
                        > FREE_EXAMS_PER_LEVEL)).toList();
    }

    @Transactional(readOnly = true)
    public void requireExamAccess(String code, UserPrincipal principal) {
        Integer rank = jdbc.query("""
                SELECT exam_rank FROM (
                    SELECT exam_code, ROW_NUMBER() OVER (
                        PARTITION BY jlpt_level ORDER BY exam_year DESC, exam_month DESC, exam_code DESC
                    ) AS exam_rank
                    FROM jlpt_exam
                    WHERE status = 'PUBLISHED'
                ) ranked WHERE exam_code=?
                """, rs -> rs.next() ? rs.getInt("exam_rank") : null, code);
        if (rank == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đề JLPT đã xuất bản.");
        }
        if (!hasUnrestrictedAccess(principal) && rank > FREE_EXAMS_PER_LEVEL) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Đề này dành cho tài khoản Pro. Tài khoản thường được mở 3 đề mỗi cấp độ.");
        }
    }

    @Transactional(readOnly = true)
    public void requireQuestionAccess(Long questionId, UserPrincipal principal) {
        String code = jdbc.query("""
                SELECT e.exam_code
                FROM jlpt_question q
                JOIN jlpt_mondai m ON m.id=q.mondai_id
                JOIN jlpt_part p ON p.id=m.part_id
                JOIN jlpt_exam e ON e.id=p.exam_id
                WHERE q.id=?
                """, rs -> rs.next() ? rs.getString("exam_code") : null, questionId);
        if (code != null) requireExamAccess(code, principal);
    }

    /** Used by inventory and sampling so filtering happens before the random LIMIT. */
    public static String publishedExamFilter(boolean unrestricted) {
        if (unrestricted) return "e.status = 'PUBLISHED'";
        return """
                e.status = 'PUBLISHED' AND e.id IN (
                    SELECT id FROM (
                        SELECT id, ROW_NUMBER() OVER (
                            PARTITION BY jlpt_level ORDER BY exam_year DESC, exam_month DESC, exam_code DESC
                        ) AS exam_rank FROM jlpt_exam WHERE status = 'PUBLISHED'
                    ) public_exams WHERE exam_rank <= %d
                )
                """.formatted(FREE_EXAMS_PER_LEVEL);
    }

    @Transactional(readOnly = true)
    public boolean hasUnrestrictedAccess(UserPrincipal principal) {
        if (principal == null || principal.userId() == null) return false;
        boolean staff = principal.getAuthorities().stream()
                .anyMatch(authority -> UNRESTRICTED_ROLES.contains(authority.getAuthority()));
        if (staff) return true;
        User user = users.findById(principal.userId()).orElse(null);
        if (user == null) return false;
        PremiumPlan plan = user.getPremiumPlan();
        return plan != null && plan.getName() != null && !FREE_PLAN.equalsIgnoreCase(plan.getName())
                && user.getPremiumExpiredAt() != null
                && user.getPremiumExpiredAt().isAfter(java.time.LocalDateTime.now());
    }
}
