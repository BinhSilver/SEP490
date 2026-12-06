package com.jlas.assessment.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record JlptExplanationRequest(
        @Min(1) long questionId,
        @Min(1) @Max(4) Integer selectedChoice,
        @Min(0) Integer maxCp,
        @JsonSetter(nulls = Nulls.AS_EMPTY) boolean autoPay) {

    // A normal explanation request does not consent to automatic CP payment.
    public JlptExplanationRequest(long questionId, Integer selectedChoice) {
        this(questionId, selectedChoice, null, false);
    }
}
