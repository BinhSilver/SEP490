package com.jlas.common.ai;

import com.jlas.auth.security.UserPrincipal;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiUsageRecorderTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AiUsageRecorder recorder = new AiUsageRecorder(jdbc);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void openRouterUsageBlockIsParsedIncludingDetailsAndCost() {
        recorder.recordOpenRouter("TUTOR", "m", Map.of("usage", Map.of("prompt_tokens", 10, "completion_tokens", 20,
                "completion_tokens_details", Map.of("reasoning_tokens", 5), "prompt_tokens_details", Map.of("cached_tokens", 2),
                "cost", 0.0015)));
        verify(jdbc).update(contains("INSERT INTO ai_usage_log"), isNull(), eq("TUTOR"), eq("openrouter"), eq("m"),
                eq(10), eq(20), eq(5), eq(2), isNull(), isNull(), eq(new BigDecimal("0.0015")));
    }

    @Test void missingUsageOrUnparsableBodyStillCountsTheCall() {
        recorder.recordOpenRouter(AiFeature.JLPT_EXPLAIN, "m", "not json");
        verify(jdbc).update(anyString(), isNull(), eq("JLPT_EXPLAIN"), eq("openrouter"), eq("m"),
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull());
    }

    @Test void signedInUserIsUsedAndLongModelNamesAreClipped() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(7L, "u", "x", List.of()), null, List.of()));
        recorder.record(new AiUsageRecorder.Usage(null, "F", "p", "m".repeat(200), null, null, null, null, 30, null, null));
        verify(jdbc).update(anyString(), eq(7L), eq("F"), eq("p"), eq("m".repeat(120)), isNull(), isNull(), isNull(),
                isNull(), eq(30), isNull(), isNull());
    }

    @Test void databaseFailureNeverBreaksTheAiCall() {
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new QueryTimeoutException("down"));
        assertThatCode(() -> recorder.recordOpenRouter("F", "m", (Map<?, ?>) null)).doesNotThrowAnyException();
    }
}
