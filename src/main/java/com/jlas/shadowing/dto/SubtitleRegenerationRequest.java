package com.jlas.shadowing.dto;

import java.util.UUID;

public record SubtitleRegenerationRequest(String text, UUID clientRequestId, Integer maxCp, Boolean autoPay) {
    public static final SubtitleRegenerationRequest EMPTY = new SubtitleRegenerationRequest(null, null, null, null);

    public boolean autoPayRequested() {
        return Boolean.TRUE.equals(autoPay);
    }
}
