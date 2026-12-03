package com.jlas.learning.ai;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** GeminiClient and DeepSeekClient: best-effort JSON generation (null instead of failing the caller). */
class AiJsonClientsTest {
    private static <T> T configure(T client, String key, String url, String model) {
        ReflectionTestUtils.setField(client, "apiKey", key);
        ReflectionTestUtils.setField(client, "apiUrl", url);
        ReflectionTestUtils.setField(client, "model", model);
        ReflectionTestUtils.setField(client, "jsonMaxRetries", 2);
        return client;
    }

    private static MockRestServiceServer server(Object client) {
        return MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "restTemplate")).build();
    }

    private static final String GEMINI_URL = "https://gemini.test/v1beta/models/g-model:generateContent?key=k";
    private static final String DEEPSEEK_URL = "https://deepseek.test/chat/completions";

    @Test void withoutKeyNoRequestIsMade() {
        var gemini = configure(new GeminiClient(), " ", "https://gemini.test/v1beta", "g-model");
        var server = server(gemini);
        server.expect(never(), anything());
        assertThat(gemini.generateJson("sys", "user")).isNull();
        assertThat(configure(new DeepSeekClient(), null, "https://deepseek.test", "d").generateJson("s", "u")).isNull();
        server.verify();
    }

    @Test void geminiSkipsThoughtPartsAndParsesFencedJson() {
        var gemini = configure(new GeminiClient(), "k", "https://gemini.test/v1beta", "g-model");
        var server = server(gemini);
        server.expect(requestTo(GEMINI_URL)).andRespond(withSuccess("{\"candidates\":[{\"content\":{\"parts\":["
                + "{\"text\":\"thinking...\",\"thought\":true},{\"text\":\"```json\\n{\\\"overview\\\":\\\"ok\\\"}\\n```\"}]}}]}",
                MediaType.APPLICATION_JSON));
        assertThat(gemini.generateJson("sys", "user").path("overview").asText()).isEqualTo("ok");
        server.verify();
    }

    @Test void geminiRetriesInvalidJsonThenGivesUp() {
        var gemini = configure(new GeminiClient(), "k", "https://gemini.test/v1beta", "g-model");
        var server = server(gemini);
        server.expect(requestTo(GEMINI_URL)).andRespond(withSuccess(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"không phải json\"}]}}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(GEMINI_URL)).andRespond(withServerError());
        assertThat(gemini.generateJson("sys", "user")).isNull();
        server.verify();
    }

    @Test void deepSeekSendsBearerKeyAndReadsFirstChoice() {
        var deepSeek = configure(new DeepSeekClient(), "k", "https://deepseek.test", "deepseek-chat");
        var server = server(deepSeek);
        server.expect(requestTo(DEEPSEEK_URL)).andExpect(header("Authorization", "Bearer k"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"[1,2,]\"}}]}", MediaType.APPLICATION_JSON));
        assertThat(deepSeek.generateJson(null, "u").size()).isEqualTo(2);
        server.verify();
    }

    @Test void deepSeekEmptyChoicesCountAsFailedAttempts() {
        var deepSeek = configure(new DeepSeekClient(), "k", "https://deepseek.test", "deepseek-chat");
        var server = server(deepSeek);
        server.expect(requestTo(DEEPSEEK_URL)).andRespond(withSuccess("{\"choices\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(DEEPSEEK_URL)).andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"\"}}]}",
                MediaType.APPLICATION_JSON));
        assertThat(deepSeek.generateJson("s", "u")).isNull();
        server.verify();
    }
}
