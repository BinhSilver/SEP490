package com.jlas.tutor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.GlobalApiExceptionHandler;
import com.jlas.kaiwa.rag.RagPromptComposer;
import com.jlas.kaiwa.rag.RagProperties;
import com.jlas.kaiwa.rag.RagTutorService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TutorChatReport5ApiTest {
    private static final long LEARNER_ID = 7;
    private static final String QUESTION = "「食べる」のて形は?";
    private static final String ANSWER = "食べて [JLAS-1]";
    private static final String CHAT = "/api/tutor/chat";

    private final ObjectMapper json = new ObjectMapper();
    private final PremiumAccess premium = mock(PremiumAccess.class);
    private final RagTutorService provider = mock(RagTutorService.class);
    private final RagTutorService.Answer answer = new RagTutorService.Answer(ANSWER, List.of(), null,
            List.of(new RagPromptComposer.Citation("JLAS-1", "GRAMMAR", "て形", "食べて")), 2, 3);
    private TutorChatService tutor;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var rag = new RagProperties(true, "test-embeddings", "test", 64, 5, 0.5, false, false, 30000);
        var limits = new TutorProperties(10, 30, 60, 5, 500, 6, true, 20);
        var clock = Clock.fixed(Instant.parse("2026-11-29T04:00:00Z"), ZoneOffset.UTC);
        tutor = new TutorChatService(provider, rag, limits, premium, clock);
        mvc = MockMvcBuilders.standaloneSetup(new TutorChatController(tutor, json))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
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
    @DisplayName("FE-137 UTCID02: a valid question returns the answer and cited sources")
    void answersWithSources() throws Exception {
        var history = List.of(Map.of("role", "user", "content", "て形を練習しています。"));
        when(provider.ask(QUESTION, history, null)).thenReturn(answer);

        mvc.perform(post(CHAT).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("question", QUESTION, "history", history))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.answer").value(ANSWER))
                .andExpect(jsonPath("$.data.sources.length()").value(1))
                .andExpect(jsonPath("$.data.sources[0].code").value("JLAS-1"));
    }

    @ParameterizedTest(name = "question length {0}")
    @ValueSource(ints = {501, 0})
    @DisplayName("FE-137 UTCID03 and UTCID04: oversized and empty questions return 400")
    void rejectsInvalidQuestionLength(int length) throws Exception {
        chat("あ".repeat(length))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("Câu hỏi phải có từ 1 đến 500 ký tự."));
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("FE-137 UTCID05: a free learner's sixth question returns 403")
    void refusesSixthFreeQuestion() throws Exception {
        when(provider.ask(QUESTION, List.of(), null)).thenReturn(answer);
        for (int i = 0; i < 5; i++) {
            chat(QUESTION).andExpect(status().isOk());
        }

        chat(QUESTION)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TUTOR_DAILY_PREMIUM_REQUIRED"))
                .andExpect(jsonPath("$.message").value(
                        "Bạn đã hỏi đủ 5 câu miễn phí hôm nay. Nâng cấp Premium để hỏi tiếp."));
        verify(provider, times(5)).ask(QUESTION, List.of(), null);
    }

    @Test
    @DisplayName("FE-137 UTCID06: the 61st question within one hour returns 429")
    void refusesSixtyFirstQuestionInAnHour() throws Exception {
        when(premium.isActive(LEARNER_ID)).thenReturn(true);
        when(provider.ask(QUESTION, List.of(), null)).thenReturn(answer);
        for (int i = 0; i < 60; i++) {
            chat(QUESTION).andExpect(status().isOk());
        }

        chat(QUESTION)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").value(
                        "Bạn đã hỏi 60 câu trong một giờ qua, nghỉ một chút rồi hỏi tiếp nhé."));
        verify(provider, times(60)).ask(QUESTION, List.of(), null);
    }

    @Test
    @DisplayName("FE-137 UTCID07: a question submitted while the same learner's previous question is active returns 429")
    void refusesSimultaneousQuestionForSameLearner() throws Exception {
        var inProvider = new CountDownLatch(1);
        var releaseProvider = new CountDownLatch(1);
        when(provider.ask(QUESTION, List.of(), null)).thenAnswer(invocation -> {
            inProvider.countDown();
            assertTrue(releaseProvider.await(5, TimeUnit.SECONDS));
            return answer;
        });
        var firstReply = CompletableFuture.supplyAsync(() -> tutor.ask(LEARNER_ID, QUESTION, null));
        try {
            assertTrue(inProvider.await(5, TimeUnit.SECONDS));
            chat(QUESTION)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                    .andExpect(jsonPath("$.message").value(
                            "Gia sư đang trả lời câu trước của bạn, chờ một chút nhé."));
        } finally {
            releaseProvider.countDown();
            assertEquals(ANSWER, firstReply.get(5, TimeUnit.SECONDS).answer());
        }
        verify(provider).ask(QUESTION, List.of(), null);
    }

    @Test
    @DisplayName("FE-137 UTCID09: the streaming route sends a delta and final answer as NDJSON")
    void streamsNdjsonAnswerAndSources() throws Exception {
        when(provider.ask(eq(QUESTION), eq(List.of()), any())).thenAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(2);
            onDelta.accept("食べて");
            return answer;
        });

        var pending = mvc.perform(post(CHAT + "/stream").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("question", QUESTION))))
                .andExpect(request().asyncStarted())
                .andReturn();
        var response = mvc.perform(asyncDispatch(pending))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/x-ndjson"))
                .andReturn().getResponse();
        var lines = response.getContentAsString(StandardCharsets.UTF_8).lines().toList();

        assertEquals(2, lines.size());
        assertEquals("食べて", json.readTree(lines.get(0)).path("delta").asText());
        var done = json.readTree(lines.get(1));
        assertTrue(done.path("done").asBoolean());
        assertEquals(ANSWER, done.path("answer").asText());
        assertEquals("JLAS-1", done.path("sources").get(0).path("code").asText());
        verify(provider).ask(eq(QUESTION), eq(List.of()), any());
    }

    private ResultActions chat(String question) throws Exception {
        return mvc.perform(post(CHAT).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("question", question))));
    }
}
