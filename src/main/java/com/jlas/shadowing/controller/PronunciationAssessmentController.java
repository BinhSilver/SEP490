package com.jlas.shadowing.controller;

import com.jlas.auth.security.CurrentUser;
import java.util.UUID;
import com.jlas.shadowing.dto.PronunciationAssessmentDto;
import com.jlas.shadowing.service.AzurePronunciationAssessmentService;
import com.jlas.shadowing.service.PronunciationAttemptService;
import com.jlas.shadowing.service.PronunciationQuotaService;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/pronunciation")
public class PronunciationAssessmentController {
    private final AzurePronunciationAssessmentService assessmentService;
    private final PronunciationAttemptService attemptService;
    private final PronunciationQuotaService quotaService;

    public PronunciationAssessmentController(AzurePronunciationAssessmentService assessmentService,
                                             PronunciationAttemptService attemptService,
                                             PronunciationQuotaService quotaService) {
        this.assessmentService = assessmentService;
        this.attemptService = attemptService;
        this.quotaService = quotaService;
    }

    /**
     * Chấm một câu. Hết lượt miễn phí trong ngày thì trả 402 PRONUNCIATION_QUOTA_EXCEEDED; trang hỏi người học rồi
     * gửi lại với {@code useCredit=true} để trả bằng CP. Lần chấm lỗi được hoàn lượt hoặc CP.
     */
    @PostMapping(value = "/assess", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PronunciationAssessmentDto assess(
            @RequestParam Long subtitleId,
            @RequestParam("audio") MultipartFile audio,
            @RequestParam(value = "useCredit", defaultValue = "false") boolean useCredit,
            @RequestParam(required = false) Integer maxCp,
            @RequestParam(required = false) UUID clientRequestId,
            @RequestParam(defaultValue = "false") boolean autoPay) {
        long userId = CurrentUser.requireUserId();
        if (quotaService.usesShared(userId)) {
            return assessmentService.assessShared(subtitleId, audio, clientRequestId, maxCp, autoPay);
        }
        PronunciationQuotaService.Charge charge = quotaService.reserve(userId, useCredit);
        try {
            PronunciationAssessmentDto result = assessmentService.assess(subtitleId, audio);
            result.setCreditCharged(charge.creditCharged());
            return result;
        } catch (RuntimeException failure) {
            quotaService.release(charge);
            throw failure;
        }
    }

    @GetMapping("/quota")
    public Object quota() {
        long userId = CurrentUser.requireUserId();
        var shared = quotaService.sharedStatus(userId);
        return shared == null ? quotaService.status(userId) : shared;
    }

    @GetMapping("/attempts/latest")
    public java.util.List<PronunciationAssessmentDto> latest(@RequestParam Long videoId) {
        return attemptService.latestForVideo(CurrentUser.requireUserId(), videoId);
    }

    @GetMapping("/attempts/history")
    public java.util.List<PronunciationAssessmentDto> history(@RequestParam Long videoId) {
        return attemptService.historyForVideo(CurrentUser.requireUserId(), videoId);
    }

    @GetMapping("/attempts/{attemptId}/audio")
    public ResponseEntity<Resource> audio(@org.springframework.web.bind.annotation.PathVariable Long attemptId) {
        PronunciationAttemptService.StoredOwnedRecording recording = attemptService.loadOwnedAudio(
                CurrentUser.requireUserId(), attemptId);
        try {
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                    .contentType(MediaType.parseMediaType(recording.contentType()))
                    .contentLength(recording.resource().contentLength())
                    .body(recording.resource());
        } catch (Exception exception) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @DeleteMapping("/attempts/{attemptId}")
    public ResponseEntity<Void> delete(@org.springframework.web.bind.annotation.PathVariable Long attemptId) {
        attemptService.delete(CurrentUser.requireUserId(), attemptId);
        return ResponseEntity.noContent().build();
    }
}
