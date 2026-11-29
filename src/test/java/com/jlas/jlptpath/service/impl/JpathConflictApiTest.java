package com.jlas.jlptpath.service.impl;

import com.jlas.assessment.entity.AssessmentAttempt;
import com.jlas.assessment.entity.UserLearningSurvey;
import com.jlas.assessment.repository.AssessmentAttemptRepository;
import com.jlas.assessment.repository.UserLearningSurveyRepository;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.GlobalApiExceptionHandler;
import com.jlas.jlptpath.controller.JpathPathController;
import com.jlas.jlptpath.entity.JpathUserLevel;
import com.jlas.jlptpath.entity.JpathUserPath;
import com.jlas.jlptpath.repository.JpathEntryPreferenceRepository;
import com.jlas.jlptpath.repository.JpathSliderAdjustmentRepository;
import com.jlas.jlptpath.repository.JpathUserLevelRepository;
import com.jlas.jlptpath.repository.JpathUserPathRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JpathConflictApiTest {
    private static final long USER_ID = 7L;

    private final JpathUserPathRepository paths = mock(JpathUserPathRepository.class);
    private final JpathUserLevelRepository levels = mock(JpathUserLevelRepository.class);
    private final JpathSliderAdjustmentRepository adjustments = mock(JpathSliderAdjustmentRepository.class);
    private final UserLearningSurveyRepository surveys = mock(UserLearningSurveyRepository.class);
    private final AssessmentAttemptRepository attempts = mock(AssessmentAttemptRepository.class);

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var preferences = mock(JpathEntryPreferenceRepository.class);
        var reader = new JpathSmartTestReader(attempts, null, null);
        var creator = new JpathPathCreator(preferences, paths, levels, adjustments, null, surveys,
                reader, null, null, null, null, null, null, null);
        var views = mock(JpathPathViewAssembler.class);
        var updater = new JpathPathUpdater(paths, levels, adjustments, views, null);
        var service = new JpathPathServiceImpl(preferences, paths, levels, surveys, reader, null, null, null,
                null, creator, views, updater, null);
        var controller = new JpathPathController(service, null);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
        var user = new UserPrincipal(USER_ID, "learner@example.test", "", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, "", List.of()));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FE-112 UTCID-08: creating a path from an in-progress Smart Test returns 409")
    void inProgressSmartTestCannotCreatePath() throws Exception {
        when(surveys.findById(USER_ID)).thenReturn(Optional.of(UserLearningSurvey.builder()
                .userId(USER_ID).goal("JLPT").targetLevel("N5").selfReportedLevel("N5").build()));
        when(attempts.findByIdAndUserId(91L, USER_ID)).thenReturn(Optional.of(AssessmentAttempt.builder()
                .id(91L).attemptType("SMART_TEST").status("IN_PROGRESS").build()));

        mvc.perform(post("/api/learning/jlpt/paths").contentType(MediaType.APPLICATION_JSON).content("""
                {"source":"SMART_TEST","assessmentAttemptId":91,"targetLevel":"N5","dailyMinutes":30,
                 "skillDays":["MON","THU"],"sliders":{"vocab":20,"kanji":5,"grammar":2},"mode":"COMBINED"}
                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("JPATH_SMART_TEST_IN_PROGRESS"))
                .andExpect(jsonPath("$.message").value("Bạn đang làm dở Smart Test."));
        verify(paths, never()).saveAndFlush(any());
        verifyNoInteractions(levels, adjustments);
    }

    @Test
    @DisplayName("FE-116 UTCID-03: a third counted slider edit returns 409")
    void thirdCountedSliderEditLeavesThePathUnchanged() throws Exception {
        var path = JpathUserPath.builder().id(11L).userId(USER_ID).openLevel("N5").dailyMinutes(30).build();
        var level = JpathUserLevel.builder().pathId(11L).level("N5").sliderVocab(20).sliderKanji(5).sliderGrammar(2)
                .firstDragUsed(true).adjustmentsUsed(2).build();
        when(paths.findActiveForUpdate(USER_ID)).thenReturn(Optional.of(path));
        when(levels.findForUpdate(11L, "N5")).thenReturn(Optional.of(level));

        mvc.perform(put("/api/learning/jlpt/path/sliders").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vocab":12,"kanji":4,"grammar":2}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("JPATH_ADJUSTMENTS_EXHAUSTED"))
                .andExpect(jsonPath("$.message").value("Bạn đã dùng hết 2 lần chỉnh của cấp này."));
        assertEquals(20, level.getSliderVocab());
        assertEquals(5, level.getSliderKanji());
        assertEquals(2, level.getSliderGrammar());
        assertEquals(2, level.getAdjustmentsUsed());
        verifyNoInteractions(adjustments);
    }
}
