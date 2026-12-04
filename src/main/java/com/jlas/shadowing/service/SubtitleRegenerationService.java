package com.jlas.shadowing.service;

import com.jlas.allowance.service.AiAllowanceService;
import com.jlas.allowance.service.AiAllowanceService.Reference;
import com.jlas.allowance.service.AllowanceFeature;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.shadowing.dto.SubtitleRegenerationRequest;
import com.jlas.shadowing.model.ProcessingStep;
import com.jlas.shadowing.model.Subtitle;
import com.jlas.shadowing.model.Video;
import com.jlas.shadowing.model.VideoStatus;
import com.jlas.shadowing.repository.SubtitleRepository;
import com.jlas.shadowing.repository.VideoRepository;
import com.jlas.shadowing.util.SubtitleText;
import com.jlas.shadowing.util.VideoOwnership;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SubtitleRegenerationService {
    private static final String ALL = "ALL";
    private static final String LINE = "LINE";
    private static final String INITIAL = "INITIAL";
    private static final String RETRY_IN_EDITOR = "Hãy mở trình chỉnh sửa phụ đề để tạo lại.";
    private final VideoRepository videos;
    private final SubtitleRepository subtitles;
    private final JdbcTemplate jdbc;
    private final AiAllowanceService allowance;
    private final ShadowingCreateQuotaService createQuota;

    public record Run(long videoId, UUID requestId, int creditCharged, boolean sharedCharge) {
    }

    public record Line(Run run, String text, String language) {
    }

    private record State(boolean completedBefore, boolean fullFailed, String requestId, String kind,
                         LocalDateTime startedAt) {
        private static final State EMPTY = new State(false, false, null, null, null);
    }

    public boolean enabled() {
        return allowance.enabled();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Run startAll(long videoId, SubtitleRegenerationRequest request) {
        Video video = lockVideo(videoId);
        VideoOwnership.requireOwner(video);
        State state = requireIdle(video);
        boolean completed = state.completedBefore() || completed(video);
        double duration = video.getDuration() == null ? 0 : video.getDuration();
        if (allowance.usesShared(video.getOwnerId()) && (!Double.isFinite(duration) || duration <= 0)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "Không xác định được độ dài video để tạo lại phụ đề.");
        }
        Run run = reserve(video, request, ALL, (int) Math.ceil(duration / 60), completed);
        video.setStatus(VideoStatus.PROCESSING);
        video.setProcessingStep(ProcessingStep.TRANSCRIBING);
        video.setProgressPercent(5);
        video.setErrorMessage(null);
        videos.save(video);
        return run;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Line startLine(long subtitleId, SubtitleRegenerationRequest request) {
        long videoId = subtitles.findVideoId(subtitleId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy câu phụ đề."));
        Video video = lockVideo(videoId);
        VideoOwnership.requireOwner(video);
        State state = requireIdle(video);
        Subtitle subtitle = findSubtitle(subtitleId);
        String text = request.text() == null || request.text().isBlank() ? subtitle.getText() : request.text();
        String clean = SubtitleText.normalizeJapanese(text);
        if (clean.isBlank()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "Hãy nhập câu tiếng Nhật trước khi tạo lại AI.");
        }
        Run run = reserve(video, request, LINE, 1, state.completedBefore());
        return new Line(run, clean, video.getTargetLanguage() == null ? "vi" : video.getTargetLanguage());
    }

    private Run reserve(Video video, SubtitleRegenerationRequest request, String kind, int units, boolean completed) {
        UUID requestId = request.clientRequestId() == null ? UUID.randomUUID() : request.clientRequestId();
        var charge = allowance.charge(video.getOwnerId(), feature(kind), Math.max(0, units),
                reference(kind, requestId.toString()), request.maxCp(), request.autoPayRequested());
        if (charge != null) charge.requireNew();
        jdbc.update("INSERT IGNORE INTO shadowing_subtitle_regeneration (video_id) VALUES (?)", video.getId());
        jdbc.update("""
                UPDATE shadowing_subtitle_regeneration
                SET completed_before = ?, request_id = ?, kind = ?, started_at = CURRENT_TIMESTAMP
                WHERE video_id = ?
                """, completed, requestId.toString(), kind, video.getId());
        return new Run(video.getId(), requestId, charge == null ? 0 : charge.cpPaid(), charge != null);
    }

    @Transactional
    public <T> T finishLine(Run run, Supplier<T> save) {
        Video video = lockVideo(run.videoId());
        State state = state(run.videoId());
        if (!matches(state, run, LINE)) {
            throw new ApiException(ErrorCode.CONFLICT, "Lượt tạo lại câu phụ đề đã kết thúc.");
        }
        T result = save.get();
        clear(video, state.fullFailed(), state.completedBefore());
        return result;
    }

    @Transactional
    public void failLine(Run run) {
        videos.findForRemoval(run.videoId()).ifPresent(video -> {
            State state = state(run.videoId());
            if (matches(state, run, LINE)) {
                refund(video, state);
                clear(video, state.fullFailed(), state.completedBefore());
            }
        });
    }

    public boolean isCurrentAll(Run run) {
        return matches(state(run.videoId()), run, ALL);
    }

    /** Chỉ worker giữ đúng mã mới được ghi kết quả sau khi người học dừng hoặc xóa video. */
    @Transactional
    public boolean writeAll(Run run, Runnable write) {
        var video = videos.findForRemoval(run.videoId());
        if (video.isEmpty() || video.get().getStatus() != VideoStatus.PROCESSING || !isCurrentAll(run)) {
            return false;
        }
        write.run();
        return true;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Video finishAll(Run run, String failure) {
        Video video = videos.findForRemoval(run.videoId()).orElse(null);
        State state = state(run.videoId());
        if (video == null || video.getStatus() != VideoStatus.PROCESSING || !matches(state, run, ALL)) return null;
        if (failure == null) {
            video.setStatus(VideoStatus.DRAFT);
            video.setProcessingStep(ProcessingStep.DONE);
            video.setProgressPercent(100);
        } else {
            refund(video, state);
            video.setStatus(VideoStatus.FAILED);
        }
        video.setErrorMessage(failure);
        clear(video, failure != null, state.completedBefore() || failure == null);
        return videos.save(video);
    }

    /** Caller giữ khóa video khi dừng/xóa, để chỉ có một bên chốt hoặc hoàn. */
    public boolean stopAll(Video video) {
        State state = state(video.getId());
        if (!ALL.equals(state.kind()) || state.requestId() == null) return false;
        if (!costIncurred(video.getId(), state.requestId())) refund(video, state);
        clear(video, true, state.completedBefore());
        return true;
    }

    public boolean beforeDelete(Video video) {
        State state = state(video.getId());
        if (state.requestId() != null && !costIncurred(video.getId(), state.requestId())) refund(video, state);
        return state.completedBefore() || completed(video);
    }

    @Transactional
    public boolean markRegenerationCost(Run run) {
        if (!enabled()) return isCurrentAll(run);
        return writeAll(run, () -> recordCost(run.videoId(), run.requestId().toString()));
    }

    @Transactional
    public boolean markInitialCost(long videoId, BooleanSupplier active) {
        if (!enabled()) return active.getAsBoolean();
        Video video = videos.findForRemoval(videoId).orElse(null);
        if (!isProcessingInitial(video, active)) return false;
        if (createQuota.hasSharedVideoCharge(video.getOwnerId(), videoId)) recordCost(videoId, INITIAL);
        return true;
    }

    public boolean initialCostIncurred(Video video) {
        return createQuota.hasSharedVideoCharge(video.getOwnerId(), video.getId())
                && costIncurred(video.getId(), INITIAL);
    }

    @Transactional
    public Video finishYoutubeImport(long videoId, BooleanSupplier active) {
        Video video = videos.findForRemoval(videoId).orElse(null);
        if (!isProcessingInitial(video, active)) return null;
        if (!costIncurred(videoId, INITIAL)) {
            createQuota.refundUnusedCaptionCharge(video.getOwnerId(), videoId);
        }
        video.setStatus(VideoStatus.DRAFT);
        video.setProcessingStep(ProcessingStep.DONE);
        video.setProgressPercent(100);
        video.setErrorMessage(null);
        return videos.save(video);
    }

    /** Lỗi hệ thống hoàn khoản tạo dù đã tới mốc. Dừng/xóa cùng dùng khóa video này. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Video failInitial(long videoId, BooleanSupplier active, String message) {
        Video video = videos.findForRemoval(videoId).orElse(null);
        if (!isProcessingInitial(video, active)) return null;
        if (video.getOwnerId() != null && !state(videoId).completedBefore()) {
            createQuota.refundUnfinished(videoId, video.getOwnerId());
        }
        video.setStatus(VideoStatus.FAILED);
        video.setErrorMessage(message);
        return videos.save(video);
    }

    private boolean isProcessingInitial(Video video, BooleanSupplier active) {
        return video != null && video.getStatus() == VideoStatus.PROCESSING
                && active.getAsBoolean() && !ALL.equals(state(video.getId()).kind());
    }

    private void recordCost(long videoId, String operationId) {
        jdbc.update("INSERT IGNORE INTO shadowing_processing_cost (video_id, operation_id) VALUES (?, ?)",
                videoId, operationId);
    }

    private boolean costIncurred(long videoId, String operationId) {
        return enabled() && jdbc.queryForObject("""
                SELECT COUNT(*) FROM shadowing_processing_cost WHERE video_id = ? AND operation_id = ?
                """, Integer.class, videoId, operationId) > 0;
    }

    @Transactional
    public Video claimRetry(long videoId, boolean youtubeOnly) {
        Video video = lockVideo(videoId);
        VideoOwnership.requireOwner(video);
        if (video.getStatus() != VideoStatus.FAILED) {
            throw new ApiException(ErrorCode.CONFLICT, "Chỉ có thể thử lại khi xử lý video đã thất bại.");
        }
        requireIdle(video);
        requireOriginalJob(video);
        if (youtubeOnly && (video.getSourceUrl() == null || video.getSourceUrl().isBlank())) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "Video này không phải bài nhập từ YouTube.");
        }
        video.setStatus(VideoStatus.PROCESSING);
        video.setErrorMessage(null);
        video.setProgressPercent(5);
        video.setProcessingStep(ProcessingStep.UPLOADED);
        return videos.save(video);
    }

    public void requireOriginalJob(Video video) {
        if (state(video.getId()).fullFailed()) throw new ApiException(ErrorCode.CONFLICT, RETRY_IN_EDITOR);
    }

    private State requireIdle(Video video) {
        State state = state(video.getId());
        if (video.getStatus() == VideoStatus.PROCESSING) {
            throw new ApiException(ErrorCode.CONFLICT, "Video đang xử lý phụ đề. Hãy đợi hoặc dừng tiến trình hiện tại.");
        }
        if (state.requestId() == null) return state;
        // Nếu máy chủ dừng giữa lúc sửa một câu, giữ chỗ tự hết hạn để lần sau còn tạo được.
        if (LINE.equals(state.kind()) && state.startedAt().isBefore(LocalDateTime.now().minusMinutes(5))) {
            refund(video, state);
            clear(video, state.fullFailed(), state.completedBefore());
            return state(video.getId());
        }
        throw new ApiException(ErrorCode.CONFLICT, "Video vừa có một lượt tạo lại phụ đề đang chạy.");
    }

    private Video lockVideo(long videoId) {
        return videos.findForRemoval(videoId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy video."));
    }

    private Subtitle findSubtitle(long id) {
        return subtitles.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy câu phụ đề."));
    }

    private State state(long videoId) {
        return jdbc.query("""
                SELECT completed_before, full_failed, request_id, kind, started_at
                FROM shadowing_subtitle_regeneration WHERE video_id = ?
                """, rs -> rs.next() ? new State(rs.getBoolean(1), rs.getBoolean(2), rs.getString(3),
                rs.getString(4), rs.getObject(5, LocalDateTime.class)) : State.EMPTY, videoId);
    }

    private void clear(Video video, boolean failed, boolean completed) {
        jdbc.update("""
                UPDATE shadowing_subtitle_regeneration
                SET full_failed = ?, completed_before = ?, request_id = NULL, kind = NULL, started_at = NULL
                WHERE video_id = ?
                """, failed, completed, video.getId());
    }

    private void refund(Video video, State state) {
        allowance.refund(video.getOwnerId(), feature(state.kind()), reference(state.kind(), state.requestId()));
    }

    private static boolean completed(Video video) {
        return video.getStatus() == VideoStatus.READY || video.getStatus() == VideoStatus.DRAFT
                || video.getProcessingStep() == ProcessingStep.DONE;
    }

    private static boolean matches(State state, Run run, String kind) {
        return kind.equals(state.kind()) && run.requestId().toString().equals(state.requestId());
    }

    private static AllowanceFeature feature(String kind) {
        return ALL.equals(kind) ? AllowanceFeature.VIDEO_MINUTE_STT : AllowanceFeature.VIDEO_MINUTE;
    }

    private static Reference reference(String kind, String requestId) {
        return new Reference(ALL.equals(kind) ? "VIDEO_SUBTITLE_REGEN" : "SUBTITLE_REGEN", requestId);
    }
}
