package com.jlas.tutor;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.GlobalApiExceptionHandler;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TutorReviewReport5ApiTest {
    private EmbeddedDatabase database;
    private JdbcTemplate jdbc;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        database = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).build();
        jdbc = new JdbcTemplate(database);
        var proxy = new ProxyFactory(new TutorReviewController(new TutorReviewQueue(jdbc)));
        proxy.setProxyTargetClass(true);
        proxy.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
        mvc = MockMvcBuilders.standaloneSetup(proxy.getProxy())
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
        var role = List.of(new SimpleGrantedAuthority("ROLE_CONTENT_CREATOR"));
        var reviewer = new UserPrincipal(8L, "reviewer@example.test", "", role);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(reviewer, "", role));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        database.shutdown();
    }

    @Test
    @DisplayName("FE-138 UTCID04: approving a pending answer saves the approved status")
    void approvesPendingAnswer() throws Exception {
        jdbc.execute("CREATE TABLE tutor_ai_answer (id BIGINT PRIMARY KEY, status VARCHAR(12), answer VARCHAR(4000))");
        jdbc.update("INSERT INTO tutor_ai_answer (id, status, answer) VALUES (31, 'PENDING', '食べて')");

        mvc.perform(put("/api/admin/tutor-review/answers/{id}", 31)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"status":"APPROVED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertEquals("APPROVED", jdbc.queryForObject("SELECT status FROM tutor_ai_answer WHERE id = 31", String.class));
        assertEquals("食べて", jdbc.queryForObject("SELECT answer FROM tutor_ai_answer WHERE id = 31", String.class));
    }

    @Test
    @DisplayName("FE-138 UTCID06: approving a pending antonym saves the approved status")
    void approvesPendingAntonym() throws Exception {
        jdbc.execute("""
                CREATE TABLE tutor_antonym_suggestion (
                    id BIGINT PRIMARY KEY, status VARCHAR(12), antonym_vocabulary_id BIGINT
                )
                """);
        jdbc.update("""
                INSERT INTO tutor_antonym_suggestion (id, status, antonym_vocabulary_id)
                VALUES (32, 'PENDING', 77)
                """);

        mvc.perform(put("/api/admin/tutor-review/antonyms/{id}", 32)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"status":"APPROVED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertEquals("APPROVED",
                jdbc.queryForObject("SELECT status FROM tutor_antonym_suggestion WHERE id = 32", String.class));
        assertEquals(77L, jdbc.queryForObject(
                "SELECT antonym_vocabulary_id FROM tutor_antonym_suggestion WHERE id = 32", Long.class));
    }
}
