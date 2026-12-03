package com.jlas.dictionary.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AzureTtsServiceTest {
    private final HttpClient http = mock(HttpClient.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T00:00:00Z"), ZoneOffset.UTC);

    private AzureTtsService service(Path cache, String key, int perMinute) {
        return new AzureTtsService(key, "southeastasia", "ja-JP-NanamiNeural", "audio-24khz-48kbitrate-mono-mp3",
                cache, 10, perMinute, http, clock);
    }

    @SuppressWarnings("unchecked")
    private void azureReturns(int status, byte[] body) throws Exception {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void rejectsNonJapaneseTooLongOrUnconfigured(@TempDir Path cache) {
        var tts = service(cache, "k", 30);
        assertCode(ErrorCode.BAD_REQUEST, () -> tts.synthesize("hello", "ip"));
        assertCode(ErrorCode.BAD_REQUEST, () -> tts.synthesize("あ".repeat(11), "ip"));
        assertCode(ErrorCode.BAD_REQUEST, () -> tts.synthesize(null, "ip"));
        assertCode(ErrorCode.SERVICE_UNAVAILABLE, () -> service(cache, " ", 30).synthesize("ねこ", "ip"));
    }

    @Test @SuppressWarnings("unchecked")
    void synthesizesOnceThenServesFromCache(@TempDir Path cache) throws Exception {
        azureReturns(200, new byte[] {9, 8, 7});
        var tts = service(cache, "k", 30);
        assertThat(tts.synthesize(" <ねこ> ", "ip")).containsExactly(9, 8, 7);
        assertThat(tts.synthesize("<ねこ>", "ip")).containsExactly(9, 8, 7);
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(1)).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertThat(request.getValue().uri().toString())
                .isEqualTo("https://southeastasia.tts.speech.microsoft.com/cognitiveservices/v1");
        assertThat(request.getValue().headers().firstValue("Ocp-Apim-Subscription-Key")).contains("k");
        try (var files = Files.list(cache)) {
            assertThat(files.map(p -> p.getFileName().toString())).singleElement().satisfies(n -> assertThat(n).endsWith(".mp3"));
        }
    }

    @Test @SuppressWarnings("unchecked")
    void azureErrorIsExternalFailureAndNothingIsCached(@TempDir Path cache) throws Exception {
        azureReturns(401, new byte[0]);
        assertCode(ErrorCode.EXTERNAL_SERVICE_ERROR, () -> service(cache, "k", 30).synthesize("ねこ", "ip"));
        assertThat(cache.toFile().list()).isEmpty();
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new java.io.IOException("down"));
        assertCode(ErrorCode.EXTERNAL_SERVICE_ERROR, () -> service(cache, "k", 30).synthesize("いぬ", "ip"));
    }

    @Test @SuppressWarnings("unchecked")
    void uncachedRequestsAreRateLimitedPerClient(@TempDir Path cache) throws Exception {
        azureReturns(200, new byte[] {1});
        var tts = service(cache, "k", 1);
        tts.synthesize("ねこ", "ip1");
        assertCode(ErrorCode.TOO_MANY_REQUESTS, () -> tts.synthesize("いぬ", "ip1"));
        tts.synthesize("いぬ", "ip2");
        // cached text is served even when the client is over its limit
        assertThat(tts.synthesize("ねこ", "ip1")).containsExactly(1);
        verify(http, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        verify(http, never()).sendAsync(any(), any());
    }
}
