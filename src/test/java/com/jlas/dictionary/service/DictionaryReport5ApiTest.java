package com.jlas.dictionary.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.GlobalApiExceptionHandler;
import com.jlas.dictionary.controller.DictionaryContributionController;
import com.jlas.dictionary.controller.DictionaryController;
import com.jlas.dictionary.repository.DictionaryCommentReportRepository;
import com.jlas.moderation.entity.ContentComment;
import com.jlas.moderation.repository.ContentCommentRepository;
import com.jlas.moderation.repository.ModerationReviewQueueRepository;
import com.jlas.moderation.service.UserActionPolicyPort;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DictionaryReport5ApiTest {
    private static final long LEARNER_ID = 7L;
    private static final long COMMENT_ID = 28L;
    private static final String COMMENT_PATH = "/api/dictionary/contributions/{id}";

    private final ContentCommentRepository comments = mock(ContentCommentRepository.class);
    private final DictionaryCommentReportRepository reports = mock(DictionaryCommentReportRepository.class);
    private final ModerationReviewQueueRepository queue = mock(ModerationReviewQueueRepository.class);
    private final UserActionPolicyPort actionPolicy = mock(UserActionPolicyPort.class);
    private final ContentComment comment = ContentComment.builder().id(COMMENT_ID).targetType("VOCABULARY")
            .user(User.builder().id(8L).build()).isHidden(false).build();

    @BeforeEach
    void authenticate() {
        var role = List.of(new SimpleGrantedAuthority("ROLE_USER"));
        var user = new UserPrincipal(LEARNER_ID, "learner@example.test", "", role);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, "", role));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FE-142 UTCID01: creating Động từ N5 saves a custom notebook for the learner")
    void createsCustomVocabularyNotebook() throws Exception {
        var source = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(source);
        try {
            jdbc.execute("""
                    CREATE TABLE user_notebook (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        user_id BIGINT NOT NULL,
                        name VARCHAR(120) NOT NULL,
                        notebook_type VARCHAR(20) NOT NULL,
                        UNIQUE (user_id, name)
                    )
                    """);
            jdbc.execute("CREATE TABLE user_notebook_entry (notebook_id BIGINT NOT NULL)");
            jdbc.execute("CREATE TABLE user_notebook_kanji (notebook_id BIGINT NOT NULL)");
            var engagement = new DictionaryEngagementService(null, null, null, null, null, jdbc);
            var controller = new DictionaryController(null, null, null, engagement, null, null, null, null, null);

            mvc(controller).perform(post("/api/dictionary/notebooks").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Động từ N5"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Đã tạo sổ tay"))
                    .andExpect(jsonPath("$.data.name").value("Động từ N5"))
                    .andExpect(jsonPath("$.data.type").value("CUSTOM"))
                    .andExpect(jsonPath("$.data.wordCount").value(0))
                    .andExpect(jsonPath("$.data.kanjiCount").value(0));
            assertEquals(LEARNER_ID, jdbc.queryForObject(
                    "SELECT user_id FROM user_notebook WHERE name = ?", Long.class, "Động từ N5"));
        } finally {
            jdbc.execute("SHUTDOWN");
        }
    }

    @Test
    @DisplayName("FE-144 UTCID07: a duplicate contribution report returns 409")
    void rejectsDuplicateContributionReport() throws Exception {
        when(comments.findForUpdateById(COMMENT_ID)).thenReturn(Optional.of(comment));
        when(reports.existsByCommentIdAndReporterId(COMMENT_ID, LEARNER_ID)).thenReturn(true);

        mvc(contributionController()).perform(post(COMMENT_PATH + "/report", COMMENT_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"reason":"Sai"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value("Bạn đã báo cáo ý kiến này"));
        verify(reports, never()).saveAndFlush(any());
        verifyNoInteractions(queue);
    }

    @Test
    @DisplayName("FE-144 UTCID08: the owner check preserves another learner's contribution")
    void preservesContributionWhenRequesterIsNotOwner() throws Exception {
        when(comments.findById(COMMENT_ID)).thenReturn(Optional.of(comment));

        mvc(contributionController()).perform(delete(COMMENT_PATH, COMMENT_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Không có quyền xóa ý kiến đóng góp"));
        verify(comments, never()).delete(any());
    }

    private DictionaryContributionController contributionController() {
        return new DictionaryContributionController(new DictionaryContributionService(
                null, null, null, comments, null, reports, queue, null, actionPolicy));
    }

    private MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
    }
}
