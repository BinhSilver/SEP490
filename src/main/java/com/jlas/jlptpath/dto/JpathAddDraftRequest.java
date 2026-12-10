package com.jlas.jlptpath.dto;

import com.jlas.assessment.dto.SmartTestStartRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record JpathAddDraftRequest(@NotNull @Valid SmartTestStartRequest survey,
        @NotNull @Valid JpathEntryPreferenceRequest preference, String review) { }
