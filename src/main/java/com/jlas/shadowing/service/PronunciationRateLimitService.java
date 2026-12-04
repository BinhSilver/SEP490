package com.jlas.shadowing.service;

import com.jlas.allowance.dto.AllowanceExceeded;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.shadowing.config.AzureSpeechPronunciationConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.function.Supplier;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PronunciationRateLimitService {
    private static final long WINDOW_MILLIS = 60_000L;
    private static final long QUOTE_TTL_MILLIS = 5 * WINDOW_MILLIS;

    private final Map<Long, Deque<Long>> requestWindows = new ConcurrentHashMap<>();
    private final Map<Long, Map<String, Assessment>> assessments = new ConcurrentHashMap<>();

    private record Assessment(String fingerprint, Double seconds, AllowanceExceeded quote, long quotedAt) {
        boolean inFlight() { return quote == null; }
    }
    private final AzureSpeechPronunciationConfig config;
    private final Clock clock;

    @Autowired
    public PronunciationRateLimitService(AzureSpeechPronunciationConfig config) {
        this(config, Clock.systemUTC());
    }

    PronunciationRateLimitService(AzureSpeechPronunciationConfig config, Clock clock) {
        this.config = config;
        this.clock = clock;
    }

    /** Chỉ dùng lại lượt kiểm tra khi xác nhận báo giá cho đúng bản thu đã kiểm tra. */
    public Double beginShared(Long userId, String requestId, Integer maxCp, Supplier<String> fingerprint) {
        Map<String, Assessment> user = assessments.computeIfAbsent(userId, ignored -> new HashMap<>());
        synchronized (user) {
            long now = clock.millis();
            user.values().removeIf(value -> !value.inFlight() && now - value.quotedAt() >= QUOTE_TTL_MILLIS);
            Assessment earlier = user.get(requestId);
            if (earlier == null) {
                check(userId);
                user.put(requestId, new Assessment(fingerprint.get(), null, null, now));
                return null;
            }
            if (earlier.inFlight()) {
                throw new ApiException(ErrorCode.CONFLICT, "Bản thu này đang được xử lý.");
            }
            if (!earlier.fingerprint().equals(fingerprint.get())) {
                throw new ApiException(ErrorCode.CONFLICT, "Bản thu đã thay đổi. Hãy chấm lại với lượt mới.");
            }
            if (maxCp == null || maxCp < earlier.quote().details().cpNeeded()) throw earlier.quote();
            user.put(requestId, new Assessment(earlier.fingerprint(), earlier.seconds(), null, now));
            return earlier.seconds();
        }
    }

    public void finishShared(Long userId, String requestId, AllowanceExceeded quote, double seconds) {
        Map<String, Assessment> user = assessments.get(userId);
        synchronized (user) {
            if (quote == null) {
                user.remove(requestId);
            } else {
                Assessment held = user.get(requestId);
                user.put(requestId, new Assessment(held.fingerprint(), seconds, quote, clock.millis()));
            }
        }
    }

    public void check(Long userId) {
        int limit = config.getRequestsPerMinute();
        if (limit <= 0) return;
        long now = clock.millis();
        Deque<Long> requests = requestWindows.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (requests) {
            while (!requests.isEmpty() && now - requests.peekFirst() >= WINDOW_MILLIS) {
                requests.removeFirst();
            }
            if (requests.size() >= limit) {
                throw new ApiException(ErrorCode.TOO_MANY_REQUESTS,
                        "Bạn chấm phát âm quá nhanh. Vui lòng đợi một phút rồi thử lại.");
            }
            requests.addLast(now);
        }
    }
}
