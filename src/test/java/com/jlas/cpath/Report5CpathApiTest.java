package com.jlas.cpath;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.GlobalApiExceptionHandler;
import com.jlas.jlptpath.service.JpathClock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class Report5CpathApiTest {
    private static final long USER_ID = 7L;
    private static final String COMM = "/api/learning/comm";
    private static final String SITUATION = "TR-AIR-01";
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    private EmbeddedDatabase database;
    private SingleConnectionDataSource connection;
    private JdbcTemplate db;
    private MockMvc mvc;
    private PremiumAccess premium;

    @BeforeEach
    void setUp() throws Exception {
        database = new EmbeddedDatabaseBuilder().setName("report5_cpath_" + UUID.randomUUID() + ";MODE=MySQL")
                .setType(EmbeddedDatabaseType.H2).build();
        connection = new SingleConnectionDataSource(database.getConnection(), true);
        db = new JdbcTemplate(connection);
        createSchema();
        db.update("INSERT INTO cpath_goal (code) VALUES ('TRAVEL')");

        var clock = mock(JpathClock.class);
        when(clock.today(USER_ID)).thenReturn(TODAY);
        var service = new CpathService(db, clock);
        var controller = new CpathController(service, null, null, null, null, new CpathTravelService(db));
        premium = mock(PremiumAccess.class);
        ReflectionTestUtils.setField(controller, "premium", premium);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler()).build();
        var learner = new UserPrincipal(USER_ID, "learner@example.test", "", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(learner, "", List.of()));
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        if (connection != null) {
            connection.destroy();
        }
        if (database != null) {
            database.shutdown();
        }
    }

    @Test
    @DisplayName("FE-121 UTCID01: create a Travel path with one situation per day")
    void createTravelPathAtMinimumPace() throws Exception {
        createTravelPath(1);
    }

    @Test
    @DisplayName("FE-121 UTCID03: create a Travel path with four situations per day")
    void createTravelPathAtMaximumPace() throws Exception {
        createTravelPath(4);
    }

    @Test
    @DisplayName("FE-122 UTCID02: save the Words step for today's communication situation")
    void saveWordsStep() throws Exception {
        when(premium.isActive(USER_ID)).thenReturn(true);
        seedTodaySituation();

        mvc.perform(post(COMM + "/situations/{id}/steps/{step}", SITUATION, "WORDS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.steps.words").value(true))
                .andExpect(jsonPath("$.data.steps.listen").value(false))
                .andExpect(jsonPath("$.data.situationDone").value(false));
        assertThat(db.queryForObject("SELECT steps_done FROM cpath_user_situation WHERE situation_code = ?",
                String.class, SITUATION)).isEqualTo("WORDS");
    }

    @Test
    @DisplayName("FE-122 UTCID05: a communication situation requires Premium")
    void situationRequiresPremium() throws Exception {
        when(premium.isActive(USER_ID)).thenReturn(false);
        seedTodaySituation();

        mvc.perform(get(COMM + "/situations/{id}", SITUATION))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("CPATH_PREMIUM_REQUIRED"))
                .andExpect(jsonPath("$.message").value("Lộ trình Giao tiếp dành cho tài khoản Premium. Nâng cấp để học."));
    }

    @Test
    @DisplayName("FE-122 UTCID07: a learner who already studied one week ahead cannot add another situation")
    void alreadyStudiedOneWeekAhead() throws Exception {
        when(premium.isActive(USER_ID)).thenReturn(true);
        LocalDate monday = TODAY.minusDays(6);
        db.update("""
                INSERT INTO cpath_user_path (id, user_id, goal_code, role, status, daily_situations, week_pass_monday)
                VALUES (11, ?, 'TRAVEL', 'MAIN', 'ACTIVE', 1, ?)
                """, USER_ID, monday);
        for (int i = 0; i < 14; i++) {
            db.update("""
                    INSERT INTO cpath_user_situation (path_id, situation_code, study_day, done_at)
                    VALUES (11, ?, ?, ?)
                    """, "TR-AIR-" + i, monday.plusDays(i % 7), TODAY.atStartOfDay());
        }

        mvc.perform(post(COMM + "/today/extra"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("CPATH_AHEAD_LIMIT"))
                .andExpect(jsonPath("$.message").value(
                        "Bạn đã học trước trọn 1 tuần. Sang tuần mới học tiếp và kiểm tra phần đã học trước nhé."));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM cpath_user_situation WHERE path_id = 11", Integer.class))
                .isEqualTo(14);
    }

    private void createTravelPath(int dailySituations) throws Exception {
        when(premium.isActive(USER_ID)).thenReturn(true);

        mvc.perform(post(COMM + "/path").contentType(MediaType.APPLICATION_JSON).content("""
                {"goal":"TRAVEL","dailySituations":%d}
                """.formatted(dailySituations)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Đã tạo lộ trình giao tiếp."))
                .andExpect(jsonPath("$.data.pathId").isNumber());
        var path = db.queryForMap("SELECT goal_code, role, status, daily_situations FROM cpath_user_path WHERE user_id = ?",
                USER_ID);
        assertThat(path).containsEntry("GOAL_CODE", "TRAVEL").containsEntry("ROLE", "MAIN")
                .containsEntry("STATUS", "ACTIVE").containsEntry("DAILY_SITUATIONS", dailySituations);
    }

    private void seedTodaySituation() {
        db.update("INSERT INTO cpath_user_path (id, user_id, goal_code, role, status) VALUES (11, ?, 'TRAVEL', 'MAIN', 'ACTIVE')",
                USER_ID);
        db.update("INSERT INTO cpath_topic (code, goal_code) VALUES ('AIRPORT', 'TRAVEL')");
        db.update("INSERT INTO cpath_situation (code, topic_code) VALUES (?, 'AIRPORT')", SITUATION);
        db.update("INSERT INTO cpath_user_situation (path_id, situation_code, study_day) VALUES (11, ?, ?)",
                SITUATION, TODAY);
    }

    private void createSchema() {
        db.execute("CREATE TABLE cpath_goal (code VARCHAR(32) PRIMARY KEY, name_vi VARCHAR(50))");
        db.execute("""
                CREATE TABLE cpath_user_path (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, goal_code VARCHAR(32),
                    role VARCHAR(16), status VARCHAR(16), self_level VARCHAR(16), fields_json VARCHAR(200),
                    priority_topics_json VARCHAR(200), daily_situations INT, rest_days VARCHAR(32), finish_date DATE,
                    week_pass_monday DATE)
                """);
        db.execute("""
                CREATE TABLE cpath_user_goal_test (id BIGINT PRIMARY KEY, path_id BIGINT, passed BOOLEAN,
                    score INT, taken_at TIMESTAMP)
                """);
        db.execute("CREATE TABLE jpath_user_path (user_id BIGINT, status VARCHAR(16))");
        db.execute("CREATE TABLE pending_credit_award (user_id BIGINT, reference_type VARCHAR(32), reference_id BIGINT)");
        db.execute("CREATE TABLE cpath_topic (code VARCHAR(32) PRIMARY KEY, goal_code VARCHAR(32))");
        db.execute("CREATE TABLE cpath_situation (code VARCHAR(32) PRIMARY KEY, topic_code VARCHAR(32))");
        db.execute("""
                CREATE TABLE cpath_user_situation (path_id BIGINT, situation_code VARCHAR(32), study_day DATE,
                    steps_done VARCHAR(100) DEFAULT '', done_at TIMESTAMP, PRIMARY KEY (path_id, situation_code))
                """);
    }
}
