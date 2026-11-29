package com.jlas.shadowing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.ai.AiUsageRecorder;
import com.jlas.shadowing.config.AzureSpeechPronunciationConfig;
import com.jlas.shadowing.dto.PronunciationAssessmentDto;
import com.jlas.shadowing.model.Subtitle;
import com.jlas.shadowing.model.Video;
import com.jlas.shadowing.repository.SubtitleRepository;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AzurePronunciationAssessmentServiceTest {
    @Test
    @DisplayName("FE-42 TC-01: Azure-ready WAV is scored without using ffmpeg")
    void readyWavReachesSpeechProviderWithoutFfmpeg() throws Exception {
        var config = new AzureSpeechPronunciationConfig("fixture-key", "fixture-region", "ja-JP",
                100_000, 30, 20);
        var subtitles = mock(SubtitleRepository.class);
        var ffmpeg = mock(FfmpegService.class);
        var attempts = mock(PronunciationAttemptService.class);
        var service = new AzurePronunciationAssessmentService(config, subtitles, mock(VideoService.class), ffmpeg,
                mock(PronunciationRateLimitService.class), attempts, new ObjectMapper(), mock(AiUsageRecorder.class));
        var subtitle = new Subtitle();
        subtitle.setId(11L);
        subtitle.setVideo(new Video());
        subtitle.setText("はじめまして。");
        when(subtitles.findById(11L)).thenReturn(Optional.of(subtitle));
        var audio = new MockMultipartFile("audio", "recording.wav", "audio/wav", oneSecondWav());
        when(attempts.save(eq(7L), same(subtitle), same(audio), eq(1.0), any(PronunciationAssessmentDto.class)))
                .thenAnswer(call -> call.getArgument(4));

        var http = mock(HttpClient.class);
        ReflectionTestUtils.setField(service, "httpClient", http);
        @SuppressWarnings("unchecked")
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("""
                {"RecognitionStatus":"Success","NBest":[{"Display":"はじめまして",
                 "PronunciationAssessment":{"PronScore":90,"AccuracyScore":91,"FluencyScore":92,
                 "CompletenessScore":93,"ProsodyScore":94}}]}
                """);
        when(http.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenAnswer(call -> {
                    HttpRequest request = call.getArgument(0);
                    assertEquals("POST", request.method());
                    assertEquals("audio/wav; codecs=audio/pcm; samplerate=16000",
                            request.headers().firstValue("Content-Type").orElseThrow());
                    assertEquals(audio.getSize(), request.bodyPublisher().orElseThrow().contentLength());
                    return response;
                });

        var user = new UserPrincipal(7L, "learner@example.test", "", List.of());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, "", List.of()));
        try {
            var score = service.assess(11L, audio);
            assertEquals("はじめまして", score.getRecognizedText());
            assertEquals(91.0, score.getAccuracyScore());
            assertEquals(92.0, score.getFluencyScore());
            assertEquals(93.0, score.getCompletenessScore());
            assertEquals(94.0, score.getProsodyScore());
            assertFalse(score.getFeedback().isBlank());
            verify(attempts).save(eq(7L), same(subtitle), same(audio), eq(1.0), same(score));
            verifyNoInteractions(ffmpeg);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static byte[] oneSecondWav() throws IOException {
        byte[] samples = new byte[32_000];
        var format = new AudioFormat(16_000, 16, 1, true, false);
        var bytes = new ByteArrayOutputStream();
        try (var audio = new AudioInputStream(new ByteArrayInputStream(samples), format, 16_000)) {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, bytes);
        }
        return bytes.toByteArray();
    }
}
