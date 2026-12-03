package com.jlas.moderation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenRouterVisionClientTest {
    private static final String URL = "https://ai.test/v1/chat/completions";

    private static OpenRouterVisionClient client(String key, String primary, String fallback) {
        var client = new OpenRouterVisionClient(new ObjectMapper());
        ReflectionTestUtils.setField(client, "apiKey", key);
        ReflectionTestUtils.setField(client, "apiUrl", "https://ai.test/v1/");
        ReflectionTestUtils.setField(client, "siteUrl", "http://localhost");
        ReflectionTestUtils.setField(client, "siteName", "JLAS");
        ReflectionTestUtils.setField(client, "primaryModel", primary);
        ReflectionTestUtils.setField(client, "fallbackModel", fallback);
        ReflectionTestUtils.setField(client, "maxTokens", 256);
        ReflectionTestUtils.setField(client, "timeoutMs", 45_000);
        return client;
    }

    private static MockRestServiceServer server(OpenRouterVisionClient client) {
        return MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "restTemplate")).build();
    }

    private static String reply(String content) {
        return "{\"choices\":[{\"message\":{\"content\":" + content + "}}]}";
    }

    @Test void configurationRequiresKeyAndPrimaryModel() {
        assertThat(client("sk", " ", null).isConfigured()).isFalse();
        assertThat(client("", "m", null).isConfigured()).isFalse();
        var configured = client("sk", " m ", " f ");
        assertThat(configured.isConfigured()).isTrue();
        assertThat(configured.getPrimaryModel()).isEqualTo("m");
        assertThat(configured.hasFallbackModel()).isTrue();
        assertThat(client("sk", "m", "").hasFallbackModel()).isFalse();
        assertThatThrownBy(() -> client("", "", null).analyzeText("sys", "text")).isInstanceOf(IllegalStateException.class);
    }

    @Test void textAnalysisReturnsTrimmedModelText() throws Exception {
        var client = client("sk", "primary", null);
        var server = server(client);
        server.expect(requestTo(URL)).andExpect(content().string(org.hamcrest.Matchers.containsString("\"model\":\"primary\"")))
                .andRespond(withSuccess(reply("\"  {\\\"verdict\\\":\\\"SAFE\\\"}  \""), MediaType.APPLICATION_JSON));
        assertThat(client.analyzeText("sys", "xin chào")).isEqualTo("{\"verdict\":\"SAFE\"}");
        server.verify();
    }

    @Test void primaryFailureFallsBackToSecondModel() throws Exception {
        var client = client("sk", "primary", "backup");
        var server = server(client);
        server.expect(requestTo(URL)).andRespond(withServerError());
        server.expect(requestTo(URL)).andExpect(content().string(org.hamcrest.Matchers.containsString("\"model\":\"backup\"")))
                .andRespond(withSuccess(reply("\"ok\""), MediaType.APPLICATION_JSON));
        assertThat(client.analyzeText("sys", "x")).isEqualTo("ok");
        server.verify();
    }

    @Test void errorBodyAndEmptyContentAreFailures() {
        var client = client("sk", "primary", null);
        var server = server(client);
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"error\":{\"message\":\"quota\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess(reply("\" \""), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.analyzeText("sys", "x")).hasMessageContaining("quota");
        assertThatThrownBy(() -> client.analyzeText("sys", "x")).hasMessageContaining("empty content");
    }

    @Test void imageIsSentAsDataUrlWithMimeFromExtension(@TempDir Path dir) throws Exception {
        Path png = Files.write(dir.resolve("a.PNG"), new byte[] {1, 2, 3});
        var client = client("sk", "primary", null);
        var server = server(client);
        server.expect(requestTo(URL))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data:image/png;base64,AQID")))
                .andRespond(withSuccess(reply("\"{}\""), MediaType.APPLICATION_JSON));
        assertThat(client.analyzeImage(png, "check")).isEqualTo("{}");
        server.verify();
        assertThatThrownBy(() -> client("sk", "m", "").analyzeImageWithFallbackModel(png, "p", "s"))
                .isInstanceOf(IllegalStateException.class);
    }
}
