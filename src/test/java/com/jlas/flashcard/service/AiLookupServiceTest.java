package com.jlas.flashcard.service;

import com.jlas.flashcard.dto.AiDtos.AiChatRequest;
import com.jlas.flashcard.dto.AiDtos.AiLookupRequest;
import com.jlas.flashcard.entity.FlashcardCard;
import com.jlas.flashcard.repository.FlashcardCardRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiLookupServiceTest {
    @Mock FlashcardCardRepository cards;
    @Mock RestTemplate client;
    AiLookupService service;

    @BeforeEach void setUp() {
        service = new AiLookupService(cards, new ObjectMapper());
        ReflectionTestUtils.setField(service, "restTemplate", client);
        ReflectionTestUtils.setField(service, "apiUrl", "https://example.test/api/v1");
        ReflectionTestUtils.setField(service, "siteUrl", "https://example.test");
        ReflectionTestUtils.setField(service, "model", "test-model");
    }

    @Test void missingKeyReturnsConfigurationErrorWithoutCallingClient() {
        AiLookupRequest request = request("explain", " 学校 ");
        var response = service.lookup(request);
        assertThat(response.getTerm()).isEqualTo("学校");
        assertThat(response.getType()).isEqualTo("explain");
        assertThat(response.getError()).contains("OPENROUTER_API_KEY");
        assertThat(response.isMock()).isFalse();
        verifyNoInteractions(client);
    }

    @Test void cardTermAndStructuredExamplesComeFromMockedClient() {
        ReflectionTestUtils.setField(service, "apiKey", "sk-test");
        when(cards.findById(9L)).thenReturn(Optional.of(FlashcardCard.builder()
                .front("学校").reading("がっこう").meaning("school").build()));
        when(client.postForEntity(eq("https://example.test/api/v1/chat/completions"), any(), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("choices", List.of(Map.of("message", Map.of("content",
                        "```json\n{\"type\":\"examples\",\"exampleGroups\":[{\"level\":\"N5\",\"examples\":[{\"japanese\":\"学校です\",\"vietnamese\":\"Là trường học\"}]}]}\n```"))))));
        AiLookupRequest request = request("examples", null);
        request.setCardId(9L);

        var response = service.lookup(request);
        assertThat(response.getTerm()).isEqualTo("学校");
        assertThat(response.getExampleGroups()).hasSize(1);
        assertThat(response.getExampleGroups().getFirst().getExamples().getFirst().getJapanese()).isEqualTo("学校です");
        assertThat(response.getError()).isNull();
        assertThat(response.isMock()).isFalse();
    }

    @Test void malformedResponseFallsBackToRawReplyAndEmptyResponseIsUnavailable() {
        ReflectionTestUtils.setField(service, "apiKey", "sk-test");
        ResponseEntity<Map> malformed = ResponseEntity.ok(Map.of("choices", List.of(
                Map.of("message", Map.of("content", "not json")))));
        ResponseEntity<Map> empty = ResponseEntity.ok(Map.of("choices", List.of()));
        when(client.postForEntity(anyString(), any(), eq(Map.class))).thenReturn(malformed, empty);
        var raw = service.lookup(request("vocabulary", "語"));
        assertThat(raw.getReply()).isEqualTo("not json");
        assertThat(raw.getMeaning()).isEqualTo("Phản hồi AI (raw)");
        var unavailable = service.lookup(request("vocabulary", "語"));
        assertThat(unavailable.getError()).contains("AI không phản hồi");
    }

    @Test void chatDelegatesMessageContextAndTerm() {
        ReflectionTestUtils.setField(service, "apiKey", "sk-test");
        when(client.postForEntity(anyString(), any(), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("choices", List.of(Map.of("message", Map.of("content",
                        "{\"reply\":\"Answer\"}"))))));
        AiChatRequest request = new AiChatRequest();
        request.setTerm("語");
        request.setMessage("Meaning?");
        request.setContext("Lesson one");
        var response = service.chat(request);
        assertThat(response.getType()).isEqualTo("chat");
        assertThat(response.getReply()).isEqualTo("Answer");
    }

    private static AiLookupRequest request(String type, String term) {
        AiLookupRequest request = new AiLookupRequest();
        request.setType(type);
        request.setTerm(term);
        return request;
    }
}
