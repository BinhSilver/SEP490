package com.jlas.assessment.service.impl;

import com.jlas.assessment.dto.JlptExamResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JlptLocalAudioTest {
    private final JlptLocalAudio audio = new JlptLocalAudio();
    private final JlptExamResponse.AudioClip previous = new JlptExamResponse.AudioClip(9L, "QUESTION", "/old.mp3", 0, 10d,
            List.of(), false);

    @Test void invalidExamCodesKeepTheDatabaseClip() {
        assertThat(audio.resolve(null, 1, 1, 5L, previous)).isSameAs(previous);
        assertThat(audio.resolve("../N3", 1, 1, 5L, previous)).isSameAs(previous);
        assertThat(audio.resolve("n3_mock", 1, 1, 5L, previous)).isSameAs(previous);
    }

    @Test void examWithoutBundledMappingKeepsTheDatabaseClip() {
        assertThat(audio.resolve("N5_NO_SUCH_EXAM", 1, 1, 5L, previous)).isSameAs(previous);
        assertThat(audio.resolve("N5_NO_SUCH_EXAM", 1, 1, 5L, null)).isNull();
    }
}
