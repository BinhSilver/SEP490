package com.jlas.kaiwa.config;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FishAudioConfig {

    /**
     * Giọng người học chọn thêm được ở trò chuyện tự do (ngoài hai giọng nữ/nam mặc định), theo mã gửi từ trang; mã lạ bị
     * bỏ qua nên trình duyệt không gửi được mã giọng tuỳ ý. Chỉ thêm giọng không mang tên người thật hay nhân vật.
     */
    private static final Map<String, String> FREE_CHAT_VOICES = Map.of(
            "playful-female", "cc0b286e294a43d7bdfbe1f26446b984",
            "gentle-female", "55d359edddc747b1a883d9baefe320d6",
            "calm-male", "45c5d3723c9c42f598e4776dcfd5f02d");

    @Value("${fish.audio.api.key:}")
    private String apiKey;

    @Value("${fish.audio.api.url:https://api.fish.audio}")
    private String apiUrl;

    /** TTS engine model header: s1, s2-pro, s2.1-pro, s2.1-pro-free */
    @Value("${fish.audio.model:s2.1-pro-free}")
    private String model;

    /** Voice model id (reference_id) for female */
    @Value("${fish.audio.voice.female:}")
    private String voiceFemale;

    /** Voice model id (reference_id) for male */
    @Value("${fish.audio.voice.male:}")
    private String voiceMale;

    public String getApiKey() {
        return apiKey;
    }

    public String getApiUrl() {
        return apiUrl;
    }

    public String getModel() {
        return model;
    }

    public String getVoiceFemale() {
        return voiceFemale;
    }

    public String getVoiceMale() {
        return voiceMale;
    }

    /** Voice id of a free-chat voice code; null for the default voices and for any unknown code. */
    public String freeChatVoiceId(Object code) {
        return code == null ? null : FREE_CHAT_VOICES.get(String.valueOf(code));
    }

    public String resolveVoiceId(String gender) {
        if (gender != null && gender.equalsIgnoreCase("male")) {
            return voiceMale;
        }
        return voiceFemale;
    }

    public boolean isConfigured() {
        return apiKey != null
                && !apiKey.isBlank()
                && !apiKey.startsWith("YOUR_")
                && voiceFemale != null
                && !voiceFemale.isBlank()
                && !voiceFemale.startsWith("YOUR_");
    }
}
