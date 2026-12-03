package com.jlas.kaiwa.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.kaiwa.model.ConversationSession;
import com.jlas.kaiwa.model.ConversationState;
import com.jlas.kaiwa.model.Scenario;
import com.jlas.kaiwa.model.ScenarioCompactDefinition;
import com.jlas.kaiwa.model.SessionStatus;
import com.jlas.kaiwa.repository.ConversationSessionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** SceneTransitionService and StageProgressService. */
class ScenarioStageAndTransitionTest {
    private static final String FLOW = "{\"initialState\":\"a\",\"terminalStateCodes\":[\"end\"],\"states\":["
            + "{\"code\":\"a\",\"name\":\"Chào\",\"summary\":\"sa\",\"icon\":\"hi\"},{\"code\":\"b\",\"name\":\"Gọi món\"},"
            + "{\"code\":\"end\",\"name\":\"Kết\"}],\"stages\":["
            + "{\"code\":\"s1\",\"title\":\"Màn 1\",\"prerequisites\":[],\"stateCodes\":[\"a\",\"b\"],"
            + "\"speakerCodes\":[\"clerk\",\"me\"],\"speakers\":[{\"code\":\"clerk\",\"name\":\"Nhân viên\"}]},"
            + "{\"code\":\"s2\",\"title\":\"Màn 2\",\"prerequisites\":[\"s1\"],\"stateCodes\":[\"b\",\"end\"]}]}";

    private final ScenarioContentService content = mock(ScenarioContentService.class);
    private final ConversationSessionRepository sessions = mock(ConversationSessionRepository.class);
    private final StageProgressService progress = new StageProgressService(content, sessions, new ObjectMapper());
    private final Scenario scenario = new Scenario();

    @BeforeEach void setUp() throws Exception {
        SecurityContextHolder.clearContext();
        scenario.setId(3L);
        when(content.flow(scenario)).thenReturn(Optional.of(new ObjectMapper().readValue(FLOW, ScenarioCompactDefinition.class)));
    }

    private static ConversationSession attempt(long id, String stage, boolean passed, SessionStatus status, String score) {
        ConversationSession s = new ConversationSession();
        s.setId(id);
        s.setStageCode(stage);
        s.setStagePassed(passed);
        s.setStatus(status);
        s.setOverallScore(score == null ? null : new BigDecimal(score));
        return s;
    }

    @Test void newLearnerSeesFirstStageOpenAndLaterStagesLocked() {
        when(sessions.findByUserIdAndScenario_IdOrderByStartedAtDescIdDesc(1L, 3L)).thenReturn(List.of());
        var view = progress.view(scenario, 1L);
        assertThat(view.stages()).extracting(StageProgressService.StageView::status).containsExactly("available", "locked");
        assertThat(view.recommendedCode()).isEqualTo("s1");
        assertThat(view.percent()).isZero();
        var steps = view.stages().get(0).story();
        assertThat(steps.get(0)).isEqualTo(new StageProgressService.StoryStep("a", "Chào", "sa", "hi", false, "Nhân viên", null));
        assertThat(view.stages().get(1).story().get(1).ending()).isTrue();
        assertThat(view.stages().get(1).prerequisiteTitles()).containsExactly("Màn 1");

        assertThat(progress.requireUnlocked(scenario, 1L, null).code()).isEqualTo("s1");
        assertThatThrownBy(() -> progress.requireUnlocked(scenario, 1L, "s2")).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AICALL_STAGE_LOCKED);
            assertThat(e.getMessage()).contains("Màn 1");
        });
        assertThatThrownBy(() -> progress.requireUnlocked(scenario, 1L, "zz")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> progress.requireUnlocked(scenario, null, "s1")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    @Test void passedStageUnlocksTheNextAndActiveAttemptCanBeResumed() {
        var history = List.of(
                attempt(11, "s2", false, SessionStatus.IN_PROGRESS, null),
                attempt(10, "s1", true, SessionStatus.COMPLETED, "80"),
                attempt(9, "s1", false, SessionStatus.COMPLETED, "60"));
        when(sessions.findByUserIdAndScenario_IdOrderByStartedAtDescIdDesc(1L, 3L)).thenReturn(history);
        var view = progress.view(scenario, 1L);
        assertThat(view.stages()).extracting(StageProgressService.StageView::status).containsExactly("passed", "active");
        assertThat(view.stages().get(0).attempts()).isEqualTo(2);
        assertThat(view.stages().get(0).bestScore()).isEqualByComparingTo("80");
        assertThat(view.stages().get(1).resumeSession()).isEqualTo(11L);
        assertThat(view.passed()).isEqualTo(1);
        assertThat(view.percent()).isEqualTo(50);
        assertThat(view.recommendedCode()).isEqualTo("s2");
        assertThat(progress.resumable(scenario, 1L, "s2")).map(ConversationSession::getId).contains(11L);
        assertThat(progress.resumable(scenario, 1L, "s1")).isEmpty();
        assertThat(progress.snapshot(progress.definitions(scenario).get(0))).contains("\"code\":\"s1\"");
    }

    private static ConversationState state(String code, String name, String transition) {
        ConversationState s = new ConversationState();
        s.setCode(code);
        s.setName(name);
        s.setTransitionText(transition);
        return s;
    }

    @Test void transitionTextPrefersStateThenFallbackThenSceneName() {
        var service = new SceneTransitionService();
        Scenario restaurant = new Scenario();
        restaurant.setSlug("restaurant-order-and-pay");
        var from = state("GREETING", "Chào", null);
        assertThat(service.describe(restaurant, from, state("X", "Món", "  Một lát sau…  "))).isEqualTo("Một lát sau…");
        assertThat(service.describe(restaurant, from, state("PAYMENT", "Trả tiền", null))).isEqualTo("Sau khi dùng bữa…");
        assertThat(service.describe(restaurant, from, state("OTHER", "Tráng miệng", " "))).isEqualTo("Chuyển sang cảnh: Tráng miệng");
        assertThat(service.describe(restaurant, from, state("OTHER", null, null))).isNull();
        assertThat(service.describe(restaurant, from, state("end", "Kết", null))).isNull();
        assertThat(service.describe(restaurant, from, state("GREETING", "Khác", null))).isNull();
        assertThat(service.describe(restaurant, state(null, "A", null), state(null, "A", null))).isNull();
        assertThat(service.describe(null, from, state("PAYMENT", "x", null))).isNull();
    }
}
