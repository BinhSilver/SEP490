package com.jlas.assessment.dto;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.validation.Validation;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class JlptExplanationRequestTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"questionId\":7137,\"selectedChoice\":1}",
            "{\"questionId\":7137,\"selectedChoice\":1,\"autoPay\":null}",
            "{\"questionId\":7137,\"selectedChoice\":1,\"autoPay\":false}"
    })
    void ordinaryRequestDoesNotRequireOrAuthorizeAutoPayment(String json) {
        var request = mapper.readValue(json, JlptExplanationRequest.class);
        assertEquals(7137L, request.questionId());
        assertEquals(1, request.selectedChoice());
        assertNull(request.maxCp());
        assertFalse(request.autoPay());
    }

    @Test
    void explanationBeforeChoosingAnAnswerIsStillSupported() {
        var request = mapper.readValue("{\"questionId\":7137,\"selectedChoice\":null}",
                JlptExplanationRequest.class);
        assertNull(request.selectedChoice());
        assertFalse(request.autoPay());
    }

    @Test
    void explicitPaymentConsentAndLimitArePreserved() {
        var request = mapper.readValue(
                "{\"questionId\":7137,\"selectedChoice\":1,\"maxCp\":5,\"autoPay\":true}",
                JlptExplanationRequest.class);
        assertTrue(request.autoPay());
        assertEquals(5, request.maxCp());
    }

    @Test
    void invalidQuestionAnswerAndPaymentLimitStillFailValidation() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var fields = factory.getValidator().validate(new JlptExplanationRequest(0, 5, -1, false))
                    .stream().map(violation -> violation.getPropertyPath().toString())
                    .collect(Collectors.toSet());
            assertEquals(Set.of("questionId", "selectedChoice", "maxCp"), fields);
        }
    }
}
