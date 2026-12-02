package com.jlas.kaiwa.service.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Giọng Azure Speech cho trò chuyện tự do, bên cạnh các giọng Fish Audio. Đây là giọng dựng sẵn của Microsoft (không phải
 * bản sao giọng người thật hay nhân vật), chọn theo mã gửi từ trang; mã lạ bị bỏ qua.
 */
@Component
public class AzureVoiceClient {
    private static final Logger log = LoggerFactory.getLogger(AzureVoiceClient.class);

    /** Đo 02/12: Naoki là giọng nam trầm nhất (125 Hz) trong các giọng ja-JP đã thử. */
    private static final Map<String, String> VOICES = Map.of(
            "middle-aged-male", "ja-JP-NaokiNeural");
    private static final int CACHE_ENTRIES = 100;

    private final String key;
    private final String region;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    /** Nghe lại cùng câu, cùng giọng, cùng tốc độ thì không gọi Azure lần nữa. */
    private final Map<String, byte[]> cache = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > CACHE_ENTRIES;
        }
    });

    public AzureVoiceClient(@Value("${azure.speech.tts.key:}") String key,
                            @Value("${azure.speech.tts.region:}") String region) {
        this.key = key == null ? "" : key.trim();
        this.region = region == null ? "" : region.trim();
    }

    public boolean supports(Object code) {
        return code != null && VOICES.containsKey(String.valueOf(code));
    }

    /** MP3 của câu; IllegalStateException khi Azure lỗi hoặc chưa cấu hình. */
    public byte[] synthesize(String text, String code, double speed) {
        String voice = VOICES.get(code);
        if (voice == null) throw new IllegalArgumentException("Giọng đọc không hợp lệ");
        if (key.isBlank() || !region.matches("[a-z0-9-]{2,32}")) {
            throw new IllegalStateException("Giọng đọc này chưa được cấu hình. Hãy chọn giọng khác.");
        }
        String ssml = ssml(text, voice, speed);
        byte[] cached = cache.get(ssml);
        if (cached != null) return cached;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://" + region + ".tts.speech.microsoft.com/cognitiveservices/v1"))
                .timeout(Duration.ofSeconds(30))
                .header("Ocp-Apim-Subscription-Key", key)
                .header("Content-Type", "application/ssml+xml")
                .header("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
                .header("User-Agent", "JLAS-AICall")
                .POST(HttpRequest.BodyPublishers.ofString(ssml, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body() == null || response.body().length == 0) {
                log.warn("Azure voice {} status {}", voice, response.statusCode());
                throw new IllegalStateException("Không phát được giọng đọc. Hãy thử lại hoặc chọn giọng khác.");
            }
            cache.put(ssml, response.body());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Không phát được giọng đọc.", e);
        } catch (IOException e) {
            throw new IllegalStateException("Không phát được giọng đọc. Hãy thử lại hoặc chọn giọng khác.", e);
        }
    }

    private static String ssml(String text, String voice, double speed) {
        double rate = Double.isFinite(speed) ? Math.min(2.0, Math.max(0.5, speed)) : 1.0;
        String safe = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<speak version=\"1.0\" xml:lang=\"ja-JP\"><voice name=\"" + voice + "\"><prosody rate=\""
                + String.format(Locale.ROOT, "%.2f", rate) + "\">" + safe + "</prosody></voice></speak>";
    }
}
