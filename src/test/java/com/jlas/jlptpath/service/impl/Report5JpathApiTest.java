package com.jlas.jlptpath.service.impl;

import com.jlas.assessment.dto.JlptMockAttemptReviewResponse;
import com.jlas.assessment.dto.JlptMockResultResponse;
import com.jlas.assessment.service.JlptMockAttemptService;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.GlobalApiExceptionHandler;
import com.jlas.jlptpath.controller.JpathCheckController;
import com.jlas.jlptpath.controller.JpathMockController;
import com.jlas.jlptpath.controller.JpathStudyController;
import com.jlas.jlptpath.entity.JpathCheckSet;
import com.jlas.jlptpath.entity.JpathDailyPlan;
import com.jlas.jlptpath.entity.JpathStudySession;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.enums.JpathCheckKind;
import com.jlas.jlptpath.enums.JpathPathStatus;
import com.jlas.jlptpath.enums.JpathTab;
import com.jlas.jlptpath.repository.JpathCheckSetRepository;
import com.jlas.jlptpath.repository.JpathDailyTabRepository;
import com.jlas.jlptpath.repository.JpathMockResultRepository;
import com.jlas.jlptpath.repository.JpathStudyEventRepository;
import com.jlas.jlptpath.repository.JpathStudySessionRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import com.jlas.jlptpath.service.JpathClock;
import com.jlas.jlptpath.service.JpathDailyPlanService;
import com.jlas.jlptpath.service.JpathPremiumGate;
import com.jlas.jlptpath.service.JpathStudyService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class Report5JpathApiTest {
    private static final long USER_ID = 7L;
    private static final String JLPT = "/api/learning/jlpt";
    private static final String CHECK_TOKEN = "b7fe52b1-c2cd-4e45-b4b0-51aad1483646";

    @BeforeEach
    void authenticateLearner() {
        var user = new UserPrincipal(USER_ID, "learner@example.test", "", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, "", List.of()));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FE-113 UTCID06: an N4 learner without Premium cannot start a study session")
    void n4VocabularySessionRequiresPremium() throws Exception {
        var paths = mock(JpathUserPathRepository.class);
        var premium = mock(PremiumAccess.class);
        var study = mock(JpathStudyService.class);
        var controller = new JpathStudyController(null, study);
        ReflectionTestUtils.setField(controller, "premiumGate", new JpathPremiumGate(paths, premium));
        when(paths.findFirstByUserIdAndStatusOrderByIdDesc(USER_ID, JpathPathStatus.ACTIVE))
                .thenReturn(Optional.of(JpathUserPath.builder().userId(USER_ID).openLevel("N4").build()));
        when(premium.isActive(USER_ID)).thenReturn(false);

        expectError(postJson(controller, JLPT + "/sessions", """
                {"tab":"VOCAB","mode":"TODAY"}
                """), 403, "JPATH_PREMIUM_REQUIRED", "Cấp N4–N1 dành cho tài khoản Premium. Nâng cấp để học tiếp.");
        verifyNoInteractions(study);
    }

    @Test
    @DisplayName("FE-113 UTCID04 related coverage: a completed session rejects a new event in the batch response")
    void completedSessionRejectsNewEvent() throws Exception {
        var paths = mock(JpathUserPathRepository.class);
        var dailyPlans = mock(JpathDailyPlanService.class);
        var dailyTabs = mock(JpathDailyTabRepository.class);
        var sessions = mock(JpathStudySessionRepository.class);
        var events = mock(JpathStudyEventRepository.class);
        var clock = mock(JpathClock.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var applier = new JpathStudyEventApplier(paths, sessions, dailyPlans, dailyTabs, null, events, null, null,
                null, clock, null);
        var study = new JpathStudyServiceImpl(dailyPlans, null, dailyTabs, sessions, paths, null, null, null,
                null, null, null, null, clock, applier, transactionManager);
        var path = JpathUserPath.builder().id(11L).userId(USER_ID).openLevel("N5").build();
        var day = JpathDailyPlan.builder().id(21L).build();
        var session = JpathStudySession.builder().id(31L).userId(USER_ID).planId(21L).tab("VOCAB")
                .mode("TODAY").status("COMPLETED").queueJson("[]").total(0).build();
        when(paths.findActiveForUpdate(USER_ID)).thenReturn(Optional.of(path));
        when(dailyPlans.lockToday(path)).thenReturn(day);
        when(dailyTabs.findForUpdateByPlanId(21L)).thenReturn(List.of());
        when(sessions.findByIdAndUserId(31L, USER_ID)).thenReturn(Optional.of(session));
        when(sessions.findForUpdateByIdAndUserId(31L, USER_ID)).thenReturn(Optional.of(session));

        postJson(new JpathStudyController(dailyPlans, study), JLPT + "/sessions/31/events", """
                {"events":[{"clientEventId":"new-event","itemType":"VOCAB","itemCode":"N5-V0001",
                  "action":"FIRST_RATE","rating":"GOOD","position":0}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.outcomes[0].clientEventId").value("new-event"))
                .andExpect(jsonPath("$.data.outcomes[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.data.outcomes[0].reason").value("SESSION_CLOSED"))
                .andExpect(jsonPath("$.data.session.status").value("COMPLETED"));
        verify(events, never()).save(any());
    }

    @Test
    @DisplayName("FE-114 UTCID06: a submitted timed check rejects a new answer")
    void submittedCheckRejectsUnansweredQuestion() throws Exception {
        var checks = mock(JpathCheckSetRepository.class);
        var set = JpathCheckSet.builder().token(CHECK_TOKEN).userId(USER_ID).kind(JpathCheckKind.SKILL_SECTION)
                .tab(JpathTab.VOCAB).status("SUBMITTED").timerOn(true)
                .questionsJson("""
                        [{"id":"q1","type":"MCQ","options":[{"id":"1","label":"one"},{"id":"2","label":"two"}]}]
                        """)
                .answersJson("""
                        {"keys":{"q1":{"correct":"1"}}}
                        """).build();
        when(checks.findByTokenAndUserIdForUpdate(CHECK_TOKEN, USER_ID)).thenReturn(Optional.of(set));

        expectError(postJson(checkController(checks), JLPT + "/checks/" + CHECK_TOKEN + "/answers", """
                {"questionId":"q1","value":"2"}
                """), 409, "JPATH_CHECK_CLOSED", "Bài kiểm tra này đã nộp hoặc đã hết hạn.");
        assertEquals("SUBMITTED", set.getStatus());
        verify(checks, never()).save(any());
    }

    @Test
    @DisplayName("FE-114 UTCID09: a pick outside the matching board is rejected")
    void matchingBoardRejectsUnknownChoices() throws Exception {
        var checks = mock(JpathCheckSetRepository.class);
        var set = JpathCheckSet.builder().token(CHECK_TOKEN).userId(USER_ID).kind(JpathCheckKind.GROUP_EXERCISE)
                .tab(JpathTab.VOCAB).questionsJson("""
                        [{"id":"q1","type":"PAIR_BOARD","board":{"boardId":"b1",
                          "left":[{"id":"l1","label":"猫"}],"right":[{"id":"r1","label":"mèo"}]}}]
                        """).answersJson("""
                        {"keys":{"q1":{"pairs":{"l1":"r1"}}}}
                        """).build();
        when(checks.findByTokenAndUserIdForUpdate(CHECK_TOKEN, USER_ID)).thenReturn(Optional.of(set));

        expectError(postJson(checkController(checks), JLPT + "/checks/" + CHECK_TOKEN + "/pick", """
                {"boardId":"b1","leftId":"x","rightId":"y"}
                """), 400, "VALIDATION_FAILED", "Lựa chọn không có trên bảng.");
        verify(checks, never()).save(any());
    }

    @Test
    @DisplayName("FE-117 UTCID09: an N4 mock result cannot complete the open N5 level")
    void mockResultAtDifferentLevelCannotCompletePath() throws Exception {
        var paths = mock(JpathUserPathRepository.class);
        var levels = mock(JpathUserLevelRepository.class);
        var results = mock(JpathMockResultRepository.class);
        var attempts = mock(JlptMockAttemptService.class);
        var path = JpathUserPath.builder().id(11L).userId(USER_ID).openLevel("N5").build();
        when(paths.findFirstByUserIdAndStatusOrderByIdDesc(USER_ID, JpathPathStatus.ACTIVE))
                .thenReturn(Optional.of(path));
        var result = new JlptMockResultResponse(91L, "N4-MOCK", "N4", 8, 10, 80, true, Map.of(),
                LocalDateTime.of(2026, 11, 29, 10, 0));
        when(attempts.review(USER_ID, 91L)).thenReturn(new JlptMockAttemptReviewResponse(result, null, Map.of()));
        var controller = new JpathMockController(new JpathMockServiceImpl(paths, levels, results, null,
                attempts, null, null));

        expectError(postJson(controller, JLPT + "/mock/complete", """
                {"attemptId":91}
                """), 409, "JPATH_MOCK_NOT_APPLICABLE", "Lượt thi thử này không dùng được cho cấp đang học.");
        assertEquals("N5", path.getOpenLevel());
        verifyNoInteractions(levels, results);
    }

    private static JpathCheckController checkController(JpathCheckSetRepository checks) {
        return new JpathCheckController(new JpathCheckServiceImpl(checks, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, "data/content-audio", null));
    }

    private static ResultActions postJson(Object controller, String path, String body) throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler()).build();
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectError(ResultActions response, int httpStatus, String code, String message) throws Exception {
        response.andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message));
    }
}
