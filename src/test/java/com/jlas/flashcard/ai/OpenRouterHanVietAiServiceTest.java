package com.jlas.flashcard.ai;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.ai.HanVietAiService.HanVietRequest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenRouterHanVietAiServiceTest {
    private static final String URL = "https://ai.test/api/v1/chat/completions";
    private final ObjectMapper mapper = new ObjectMapper();

    private OpenRouterHanVietAiService service(String apiKey) {
        var service = new OpenRouterHanVietAiService(mapper);
        ReflectionTestUtils.setField(service, "apiKey", apiKey);
        ReflectionTestUtils.setField(service, "apiUrl", "https://ai.test/api/v1");
        ReflectionTestUtils.setField(service, "siteUrl", "http://localhost");
        ReflectionTestUtils.setField(service, "model", "test-model");
        return service;
    }

    private static MockRestServiceServer server(OpenRouterHanVietAiService service) {
        return MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(service, "restTemplate")).build();
    }

    /** Wraps model text in an OpenRouter chat-completions body. */
    private String reply(String content) throws Exception {
        return mapper.writeValueAsString(java.util.Map.of("choices",
                List.of(java.util.Map.of("message", java.util.Map.of("content", content)))));
    }

    @Test void withoutValidKeyUsesOfflineDictionaryAndNeverCallsNetwork() {
        for (String key : new String[] {null, "", "sk-XXXX", "pk-123"}) {
            var service = service(key);
            var server = server(service);
            server.expect(never(), requestTo(URL));
            assertThat(service.generateHanViet("台風", null)).isEqualTo("Đài phong");
            assertThat(service.generateHanViet("学校生", null)).isEqualTo("Học Hiệu Sinh");
            server.verify();
        }
    }

    @Test void kanaOnlyWordsHaveNoHanViet() {
        var service = service("");
        assertThat(service.generateHanViet("コーヒー", "cà phê")).isEmpty();
        assertThat(service.generateHanViet(null, null)).isEmpty();
        var coffee = service.enrichFromKanji("コーヒー");
        assertThat(coffee.reading()).isEqualTo("コーヒー");
        assertThat(coffee.hanViet()).isEmpty();
    }

    @Test void cleansModelAnswerAndAppendsChatCompletionsPath() throws Exception {
        var service = service("sk-test");
        var server = server(service);
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(reply("Han Viet: \"Vị  trí\""), MediaType.APPLICATION_JSON));
        assertThat(service.generateHanViet("位置", "vị trí")).isEqualTo("Vị trí");
        server.verify();
    }

    @Test void rejectsStubLikeOrEchoedAnswersAndFallsBackOnErrors() throws Exception {
        var service = service("sk-test");
        var server = server(service);
        server.expect(requestTo(URL)).andRespond(withSuccess(reply("AI-台風"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess(reply("台風"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withServerError());
        assertThat(service.generateHanViet("台風", null)).isEqualTo("Đài phong");
        assertThat(service.generateHanViet("台風", null)).isEqualTo("Đài phong");
        assertThat(service.generateHanViet("台風", null)).isEqualTo("Đài phong");
        server.verify();
    }

    @Test void enrichParsesFencedJsonAndFillsBlanksFromFallback() throws Exception {
        var service = service("sk-test");
        var server = server(service);
        server.expect(requestTo(URL)).andRespond(withSuccess(reply(
                "```json\n{\"kanji\":\"学校\",\"reading\":\"がっこう\",\"meaning\":\"\",\"hanViet\":\"Học hiệu\"}\n```"),
                MediaType.APPLICATION_JSON));
        var result = service.enrichFromKanji(" 学校 ");
        assertThat(result.kanji()).isEqualTo("学校");
        assertThat(result.reading()).isEqualTo("がっこう");
        assertThat(result.meaning()).isEqualTo("Trường học");
        assertThat(result.back()).isEqualTo("がっこう — Trường học");
        assertThatThrownBy(() -> service.enrichFromKanji(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void batchEnrichKeepsRequestedKanjiAndIgnoresMismatchedItems() throws Exception {
        var service = service("sk-test");
        var server = server(service);
        server.expect(requestTo(URL)).andRespond(withSuccess(reply("["
                + "{\"id\":0,\"kanji\":\"景色\",\"reading\":\"けしき\",\"meaning\":\"Phong cảnh\",\"hanViet\":\"Cảnh sắc\"},"
                + "{\"id\":1,\"kanji\":\"別\",\"reading\":\"べつ\",\"meaning\":\"khác\",\"hanViet\":\"Biệt\"}]"),
                MediaType.APPLICATION_JSON));
        var results = service.enrichBatchFromKanji(List.of("景色", "時間"));
        assertThat(results).extracting(HanVietAiService.CardEnrichResult::kanji).containsExactly("景色", "時間");
        assertThat(results.get(0).reading()).isEqualTo("けしき");
        // item 1 named another kanji, so the offline dictionary entry is used instead
        assertThat(results.get(1).reading()).isEqualTo("じかん");
        assertThat(service.enrichBatchFromKanji(List.of())).isEmpty();
    }

    @Test void batchHanVietMarksKanaBlankAndRefillsMissingItems() throws Exception {
        var service = service("sk-test");
        var server = server(service);
        server.expect(requestTo(URL)).andRespond(withSuccess(reply("[{\"id\":1,\"hanViet\":\"Đài phong\"}]"),
                MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess(reply("Cảnh sắc"), MediaType.APPLICATION_JSON));
        var out = service.generateHanVietBatch(List.of(new HanVietRequest(1L, "台風", null),
                new HanVietRequest(2L, "景色", null), new HanVietRequest(3L, "テレビ", null)));
        assertThat(out).containsEntry(1L, "Đài phong").containsEntry(2L, "Cảnh sắc").containsEntry(3L, "");
        server.verify();
    }

    @Test void importCardsValidatesInputConfigurationAndGrounding() throws Exception {
        assertThatThrownBy(() -> service("sk-test").generateImportCards(" "))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        assertThatThrownBy(() -> service("sk-test").generateImportCards("あ".repeat(12001)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        assertThatThrownBy(() -> service("").generateImportCards("食べる"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));

        var service = service("sk-test");
        var server = server(service);
        server.expect(requestTo(URL)).andRespond(withSuccess(reply(
                "[{\"front\":\"食べる\",\"reading\":\"たべる\",\"meaning\":\"ăn\",\"hanViet\":\"Thực\"},"
                        + "{\"front\":\"食べる\",\"reading\":\"たべる\",\"meaning\":\"ăn\",\"hanViet\":\"Thực\"}]"),
                MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess(reply(
                "[{\"front\":\"飲む\",\"reading\":\"のむ\",\"meaning\":\"uống\",\"hanViet\":\"Ẩm\"}]"),
                MediaType.APPLICATION_JSON));
        var cards = service.generateImportCards("食べる - ăn");
        assertThat(cards).singleElement().satisfies(card -> {
            assertThat(card.kanji()).isEqualTo("食べる");
            assertThat(card.back()).isEqualTo("たべる — ăn");
        });
        // a card for a word that is not in the source text is rejected as ungrounded
        assertThatThrownBy(() -> service.generateImportCards("食べる - ăn"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EXTERNAL_SERVICE_ERROR));
        server.verify();
    }
}
