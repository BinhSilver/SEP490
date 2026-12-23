package com.jlas.shadowing.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.auth.security.CurrentUser;
import com.jlas.moderation.dto.ModerationResult;
import com.jlas.moderation.model.ModerationVerdict;
import com.jlas.common.event.LearningEvent;
import com.jlas.moderation.service.ContentModerationPort;
import com.jlas.moderation.service.UserActionPolicyPort;
import com.jlas.shadowing.dto.*;
import com.jlas.shadowing.model.*;
import com.jlas.shadowing.repository.CommentRepository;
import com.jlas.shadowing.repository.SubtitleRepository;
import com.jlas.shadowing.repository.TagRepository;
import com.jlas.shadowing.repository.VideoFavoriteRepository;
import com.jlas.shadowing.repository.VideoRatingRepository;
import com.jlas.shadowing.repository.VideoRepository;
import com.jlas.shadowing.repository.VideoSummaryStatsRepository;
import com.jlas.shadowing.repository.VideoWatchSessionRepository;
import com.jlas.shadowing.util.NullSafe;
import com.jlas.shadowing.util.ShadowingModerationState;
import com.jlas.shadowing.util.VideoAgeRatings;
import com.jlas.shadowing.util.VideoOwnership;
import com.jlas.shadowing.util.LibraryFilters;
import com.jlas.shadowing.util.LibraryPopularity;
import com.jlas.shadowing.repository.ShadowingLibraryCatalog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import java.io.File;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class VideoService {

    private static final String USER_CANCELLED_MESSAGE = "Đã dừng xử lý theo yêu cầu.";
    private static final String USER_ABANDONED_MESSAGE = "Đã bỏ tiến trình tạo bài.";

    @Autowired private VideoRepository videoRepository;
    @Autowired private SubtitleRepository subtitleRepository;
    @Autowired private TagRepository tagRepository;
    @Autowired private ProcessingJobService processingJobService;
    @Autowired private SubtitleService subtitleService;
    @Autowired private FfmpegService ffmpegService;
    @Autowired private InteractionService interactionService;
    @Autowired private CommentRepository commentRepository;
    @Autowired private VideoRatingRepository ratingRepository;
    @Autowired private VideoFavoriteRepository favoriteRepository;
    @Autowired private VideoWatchSessionRepository watchSessionRepository;
    @Autowired private com.jlas.common.history.ViewHistoryRepository viewHistory;
    @Autowired private ShadowingLibraryCatalog libraryCatalog;
    @Autowired private ShadowingVideoTags videoTags;
    @Autowired private VideoSummaryStatsRepository summaryStats;
    @Autowired private YoutubeImportService youtubeImportService;
    @Autowired private YoutubeImportJobService youtubeImportJobService;
    @Autowired private ContentModerationPort moderationPort;
    @Autowired private VideoModerationService videoModerationService;
    @Autowired private UserActionPolicyPort actionPolicy;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private ShadowingAgeGate ageGate;
    @Autowired private ShadowingCreateQuotaService createQuota;
    @Autowired private SubtitleRegenerationService regeneration;

    @Value("${upload.path.video}")
    private String videoDir;

    @Value("${upload.path.audio}")
    private String audioDir;

    @Value("${upload.path.thumbnail}")
    private String thumbnailDir;

    /** Length cap for uploaded files, AI on or off. 0 = unlimited. */
    @Value("${video.max.duration.seconds:0}")
    private int maxDurationSeconds;

    private static final Set<String> AUDIO_EXTENSIONS = Set.of(
            ".mp3", ".wav", ".m4a", ".ogg", ".flac", ".aac", ".opus"
    );
    private static final Set<String> VIDEO_EXTENSIONS = Set.of(
            ".mp4", ".mov", ".webm", ".mkv", ".avi", ".m4v"
    );

    @Transactional
    public Video uploadVideo(MultipartFile file, MultipartFile thumbnail, String title,
                             String category, List<String> tagNames, String targetLanguage) throws Exception {
        return uploadVideoInternal(file, thumbnail, title, category, tagNames, targetLanguage, false, null, null, false, null, false, null);
    }

    @Transactional
    public Video uploadVideo(MultipartFile file, MultipartFile thumbnail, String title,
                             String category, List<String> tagNames, String targetLanguage,
                             Boolean generateFurigana) throws Exception {
        return uploadVideoInternal(file, thumbnail, title, category, tagNames, targetLanguage, generateFurigana, null, null, false, null, false, null);
    }

    @Transactional
    public Video uploadVideo(MultipartFile file, MultipartFile thumbnail, String title,
                             String category, List<String> tagNames, String targetLanguage,
                             Boolean generateFurigana, List<String> genres, Integer minAge) throws Exception {
        return uploadVideoInternal(file, thumbnail, title, category, tagNames, targetLanguage, generateFurigana, genres, minAge,
                false, null, false, null);
    }

    /**
     * {@code useCredit}: the user agreed to pay CP for the minutes past this week's allowance
     * ({@link ShadowingCreateQuotaService}); without it such a file stops with SHADOWING_CREATE_QUOTA_EXCEEDED.
     */
    @Transactional
    public Video uploadVideo(MultipartFile file, MultipartFile thumbnail, String title,
                             String category, List<String> tagNames, String targetLanguage,
                             Boolean generateFurigana, List<String> genres, Integer minAge,
                             boolean useCredit) throws Exception {
        return uploadVideoInternal(file, thumbnail, title, category, tagNames, targetLanguage, generateFurigana, genres, minAge,
                useCredit, null, false, null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Video uploadVideo(MultipartFile file, MultipartFile thumbnail, String title,
                             String category, List<String> tagNames, String targetLanguage,
                             Boolean generateFurigana, List<String> genres, Integer minAge,
                             boolean useCredit, Integer maxCp, boolean autoPay, UUID requestId) throws Exception {
        return uploadVideoInternal(file, thumbnail, title, category, tagNames, targetLanguage, generateFurigana, genres,
                minAge, useCredit, maxCp, autoPay, requestId);
    }

    private Video uploadVideoInternal(MultipartFile file, MultipartFile thumbnail, String title,
                             String category, List<String> tagNames, String targetLanguage,
                             Boolean generateFurigana, List<String> genres, Integer minAge,
                             boolean useCredit, Integer maxCp, boolean autoPay, UUID requestId) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn file video hoặc âm thanh.");
        }
        // Checked before the file is stored, so an invalid genre or age rating never leaves an orphan upload.
        List<Tag> genreTags = videoTags.genreTags(genres);
        Integer ageRating = VideoAgeRatings.parse(minAge);

        String originalFilename = file.getOriginalFilename();
        String extension = resolveExtension(originalFilename, file.getContentType());
        boolean isAudio = isAudioUpload(extension, file.getContentType());
        boolean isVideo = !isAudio && isVideoUpload(extension, file.getContentType());
        if (!isAudio && !isVideo) {
            throw new IllegalArgumentException(
                    "Định dạng không hỗ trợ. Video: MP4, MOV, WebM. Audio: MP3, WAV, M4A, OGG, FLAC, AAC.");
        }

        File uploadDir = new File(isAudio ? audioDir : videoDir);
        if (!uploadDir.exists()) uploadDir.mkdirs();

        String fileName = UUID.randomUUID().toString() + extension;
        File targetFile = new File(uploadDir.getAbsolutePath(), fileName);
        file.transferTo(targetFile);

        String mediaLabel = isAudio ? "file âm thanh" : "video";
        double duration = ffmpegService.getDuration(targetFile.getAbsolutePath());
        if (duration <= 0) {
            targetFile.delete();
            throw new IllegalArgumentException("Không đọc được độ dài " + mediaLabel + ".");
        }
        // A long file with AI on is allowed; the page only warns that it costs more and takes longer.
        boolean wantAi = Boolean.TRUE.equals(generateFurigana);
        if (maxDurationSeconds > 0 && duration > maxDurationSeconds) {
            targetFile.delete();
            int maxMin = Math.max(1, maxDurationSeconds / 60);
            throw new IllegalArgumentException(
                    (isAudio ? "Audio" : "Video") + " quá dài. Tối đa " + maxMin + " phút.");
        }
        // An uploaded file is always transcribed (speech to text), so its minutes count three times; taken in this
        // transaction, so a file that fails to start gives them back.
        Long ownerId = CurrentUser.currentUserId().orElse(null);
        boolean shared;
        ShadowingCreateQuotaService.Charge charge;
        try {
            shared = createQuota.usesShared(ownerId);
            if (shared) {
                Long existing = createQuota.existingVideo(ownerId, requestId);
                if (existing != null) {
                    targetFile.delete();
                    return videoRepository.findById(existing)
                            .orElseThrow(() -> new ApiException(ErrorCode.CONFLICT, "Video từ lần gửi này đã bị xóa."));
                }
            }
            charge = shared ? null : createQuota.reserve(ownerId,
                    ShadowingCreateQuotaService.billableMinutes(duration, wantAi, true), useCredit);
        } catch (RuntimeException notStarted) {
            targetFile.delete();
            throw notStarted;
        }

        Video video = new Video();
        video.setTitle(title != null && !title.isBlank() ? title : originalFilename);
        video.setVideoPath(targetFile.getAbsolutePath());
        video.setDuration(duration);
        video.setStatus(VideoStatus.PROCESSING);
        video.setProcessingStep(ProcessingStep.UPLOADED);
        video.setProgressPercent(5);
        video.setTargetLanguage(targetLanguage != null ? targetLanguage : "vi");
        video.setGenerateFurigana(wantAi);
        // Owner + default private (owner can switch to PUBLIC when ready)
        video.setOwnerId(ownerId);
        video.setVisibility(VideoVisibility.PRIVATE);
        video.setMinAge(ageRating);
        if (category != null && !category.isBlank()) {
            video.setTags(resolveCategory(category));
        } else if (tagNames != null && !tagNames.isEmpty()) {
            video.setTags(resolveTags(tagNames));
        } else {
            video.setTags(resolveCategory(CategoryConstants.DEFAULT));
        }
        video.setTags(ShadowingVideoTags.withGenres(video.getTags(), genreTags));
        if (thumbnail != null && !thumbnail.isEmpty()) {
            video.setThumbnailPath(saveThumbnail(thumbnail));
        }
        video = videoRepository.save(video);

        Long videoId = video.getId();
        if (shared) {
            try {
                createQuota.chargeVideo(ownerId, videoId, duration, wantAi, true, maxCp, autoPay, requestId);
            } catch (RuntimeException notStarted) {
                deleteFileIfExists(video.getVideoPath());
                deleteFileIfExists(video.getThumbnailPath());
                throw notStarted;
            }
        } else {
            createQuota.attach(charge, videoId);
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchInitial(videoId, () -> processingJobService.processVideo(videoId));
                }
            });
        } else {
            // Fallback if called outside a transaction (should not happen with @Transactional)
            dispatchInitial(videoId, () -> processingJobService.processVideo(videoId));
        }
        return video;
    }

    private static String resolveExtension(String originalFilename, String contentType) {
        if (originalFilename != null && originalFilename.contains(".")) {
            return originalFilename.substring(originalFilename.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        }
        if (contentType != null) {
            String ct = contentType.toLowerCase(Locale.ROOT);
            if (ct.contains("mpeg") || ct.contains("mp3")) return ".mp3";
            if (ct.contains("wav")) return ".wav";
            if (ct.contains("ogg")) return ".ogg";
            if (ct.contains("flac")) return ".flac";
            if (ct.contains("aac") || ct.contains("m4a") || ct.equals("audio/mp4")) return ".m4a";
            if (ct.contains("webm")) return ".webm";
            if (ct.contains("quicktime")) return ".mov";
            if (ct.contains("mp4")) return ".mp4";
        }
        return ".mp4";
    }

    private static boolean isAudioUpload(String extension, String contentType) {
        if (AUDIO_EXTENSIONS.contains(extension)) return true;
        return contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("audio/");
    }

    private static boolean isVideoUpload(String extension, String contentType) {
        if (VIDEO_EXTENSIONS.contains(extension)) return true;
        return contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("video/");
    }

    public VideoStatusDto getStatus(Long id) {
        Video video = getVideo(id);
        VideoStatusDto dto = new VideoStatusDto();
        dto.setId(video.getId());
        dto.setTitle(video.getTitle());
        dto.setStatus(video.getStatus());
        dto.setProcessingStep(video.getProcessingStep());
        dto.setProgressPercent(video.getProgressPercent());
        dto.setErrorMessage(video.getErrorMessage());
        return dto;
    }

    public List<Subtitle> getSubtitles(Long videoId) {
        getVideoForViewing(videoId);
        return subtitleRepository.findByVideoIdOrderBySortOrderAscStartTimeAsc(videoId);
    }

    public List<VideoSummaryDto> getAllSummaries(String clientId) {
        List<Video> videos = videoRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(VideoStatus.READY, VideoStatus.DRAFT, VideoStatus.PROCESSING, VideoStatus.FAILED));
        return mapSummaries(videos, clientId);
    }

    public List<VideoSummaryDto> getLibrary(String clientId) {
        List<Video> videos = videoRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(VideoStatus.READY, VideoStatus.DRAFT, VideoStatus.PROCESSING));
        return mapSummaries(videos, clientId);
    }

    private List<VideoSummaryDto> mapSummaries(List<Video> videos, String clientId) {
        return toSummaries(videos, clientId, interactionService.getFavoriteVideoIds(clientId),
                CurrentUser.currentUserId().orElse(null));
    }

    private List<VideoSummaryDto> toSummaries(List<Video> videos, String clientId, Set<Long> favoriteIds,
                                              Long currentUserId) {
        Map<Long, Integer> userRatings = loadUserRatings(clientId, videos);
        Map<Long, VideoSummaryStatsRepository.Stats> stats =
                summaryStats.forVideos(videos.stream().map(Video::getId).toList());
        return videos.stream()
                .map(v -> toSummary(v, clientId, favoriteIds, userRatings, currentUserId,
                        stats.getOrDefault(v.getId(), VideoSummaryStatsRepository.Stats.NONE)))
                .collect(Collectors.toList());
    }

    /**
     * @param scope public | my | all (legacy). Default public.
     * @param level N5–N1; blank means every level.
     */
    public List<VideoSummaryDto> search(String query, String tag, String category, String clientId,
                                        String sort, Boolean favoritesOnly, String scope, String level) {
        String sc = scope == null || scope.isBlank() ? "public" : scope.trim().toLowerCase(Locale.ROOT);
        Long me = CurrentUser.currentUserId().orElse(null);
        String catFilter = category != null && !category.isBlank() ? category : tag;
        Set<String> categories = LibraryFilters.values(catFilter);
        List<Video> videos;

        if ("my".equals(sc)) {
            if (me == null) {
                return List.of();
            }
            List<VideoStatus> mineStatuses = List.of(
                    VideoStatus.READY, VideoStatus.DRAFT, VideoStatus.PROCESSING, VideoStatus.FAILED);
            videos = videoRepository.findByOwnerIdAndStatusInOrderByCreatedAtDesc(me, mineStatuses);
            if (query != null && !query.isBlank()) {
                String q = query.toLowerCase(Locale.ROOT);
                videos = videos.stream()
                        .filter(v -> v.getTitle() != null && v.getTitle().toLowerCase(Locale.ROOT).contains(q))
                        .collect(Collectors.toList());
            }
        } else if ("all".equals(sc)) {
            // Legacy: all statuses (admin-ish) — still filter private of others
            List<VideoStatus> statuses = List.of(
                    VideoStatus.READY, VideoStatus.DRAFT, VideoStatus.PROCESSING, VideoStatus.FAILED);
            if (query != null && !query.isBlank()) {
                videos = videoRepository.search(query, statuses);
            } else if (categories.size() == 1) {
                videos = videoRepository.findByTag(catFilter, statuses);
            } else {
                videos = videoRepository.findByStatusInOrderByCreatedAtDesc(statuses);
            }
            Long userId = me;
            videos = videos.stream()
                    .filter(v -> isPublicReady(v) || isOwner(v, userId))
                    .collect(Collectors.toList());
        } else {
            // public: READY + PUBLIC (or null visibility legacy)
            if (query != null && !query.isBlank()) {
                LinkedHashMap<Long, Video> matches = new LinkedHashMap<>();
                for (String term : query.trim().split("\\s+")) {
                    if (term.length() >= 2) {
                        videoRepository.searchPublic(term).forEach(v -> matches.putIfAbsent(v.getId(), v));
                    }
                }
                videos = matches.isEmpty() ? videoRepository.searchPublic(query) : new ArrayList<>(matches.values());
            } else if (categories.size() == 1) {
                videos = videoRepository.findPublicByTag(catFilter);
            } else {
                videos = videoRepository.findAllPublicReady();
            }
        }

        // Removed videos never show up in any list, not even to their owner; reported ones only to the owner.
        videos = videos.stream()
                .filter(v -> !ShadowingModerationState.isRemoved(v.getModerationStatus()))
                .collect(Collectors.toList());

        if (!categories.isEmpty()) {
            videos = videos.stream().filter(v -> v.getTags() != null && v.getTags().stream()
                    .anyMatch(t -> t.getName() != null && categories.contains(t.getName().toLowerCase(Locale.ROOT))))
                    .collect(Collectors.toList());
        }

        Set<Long> favoriteIds = interactionService.getFavoriteVideoIds(clientId);

        if (Boolean.TRUE.equals(favoritesOnly)) {
            videos = videos.stream().filter(v -> favoriteIds.contains(v.getId())).collect(Collectors.toList());
        }

        List<VideoSummaryDto> summaries = toSummaries(videos, clientId, favoriteIds, me);
        Set<String> levels = LibraryFilters.values(level);
        if (!levels.isEmpty()) {
            summaries = summaries.stream()
                    .filter(dto -> dto.getEstimatedLevel() != null
                            && levels.contains(dto.getEstimatedLevel().toLowerCase(Locale.ROOT)))
                    .collect(Collectors.toList());
        }
        return sortSummaries(summaries, sort);
    }

    /** Rank and paginate lightweight metadata before loading subtitles and per-user state. */
    public LibraryPageDto<VideoSummaryDto> searchPage(String query, String category, String level, String sort,
            String scope, String status, boolean favorites, int page, int size) {
        return searchPage(query, category, null, level, sort, scope, status, favorites, page, size);
    }

    public LibraryPageDto<VideoSummaryDto> searchPage(String query, String category, String genre, String level,
            String sort, String scope, String status, boolean favorites, int page, int size) {
        Long me = CurrentUser.currentUserId().orElse(null);
        String client = me == null ? null : String.valueOf(me);
        Map<Long, LocalDateTime> viewed = "history".equals(scope) && me != null
                ? viewHistory.recent(me, com.jlas.common.history.ViewHistoryRepository.Item.SHADOWING_VIDEO) : Map.of();
        LibraryPageDto<ShadowingLibraryCatalog.Entry> entries =
                libraryCatalog.videos(query, category, genre, level, sort, scope, status, favorites, me, page, size);
        List<Video> videos = videoRepository.findAllById(
                entries.items().stream().map(ShadowingLibraryCatalog.Entry::id).toList());
        videos.forEach(this::requireReadable);
        Map<Long, VideoSummaryDto> summaries =
                toSummaries(videos, client, interactionService.getFavoriteVideoIds(client), me).stream()
                        .collect(Collectors.toMap(VideoSummaryDto::getId, dto -> dto));
        // A video deleted after the catalog was read has no summary; the rest of the page still renders.
        List<VideoSummaryDto> items = entries.items().stream()
                .filter(entry -> summaries.containsKey(entry.id()))
                .map(entry -> {
                    VideoSummaryDto dto = summaries.get(entry.id());
                    dto.setViewedAt(viewed.get(entry.id()));
                    dto.setAvgRating(entry.metrics().ratingCount() > 0 ? entry.metrics().averageRating() : null);
                    dto.setRatingCount((int) Math.min(Integer.MAX_VALUE, entry.metrics().ratingCount()));
                    dto.setViewCount((int) Math.min(Integer.MAX_VALUE, entry.metrics().views()));
                    dto.setEstimatedLevel(entry.level());
                    return dto;
                }).toList();
        return new LibraryPageDto<>(items, entries.page(), entries.size(), entries.totalItems(), entries.totalPages());
    }

    /** Lịch sử: người đã đăng nhập mở trang luyện một video có thật thì ghi lại lần ghé. */
    public void recordVisit(Long videoId) {
        CurrentUser.currentUserId().filter(me -> videoRepository.existsById(videoId))
                .ifPresent(me -> viewHistory.record(me, com.jlas.common.history.ViewHistoryRepository.Item.SHADOWING_VIDEO, videoId));
    }

    public void removeHistory(Long videoId) {
        viewHistory.remove(requireLogin(), com.jlas.common.history.ViewHistoryRepository.Item.SHADOWING_VIDEO, videoId);
    }

    public void clearHistory() {
        viewHistory.clear(requireLogin(), com.jlas.common.history.ViewHistoryRepository.Item.SHADOWING_VIDEO);
    }

    private static Long requireLogin() {
        return CurrentUser.currentUserId().orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED, "Vui lòng đăng nhập"));
    }

    private static boolean isPublicReady(Video v) {
        if (v.getStatus() != VideoStatus.READY) return false;
        if (v.getVisibility() != null && v.getVisibility() != VideoVisibility.PUBLIC) return false;
        // Ẩn nội dung REVIEW / BLOCKED khỏi feed công khai
        String ms = v.getModerationStatus();
        if (ms != null) {
            String u = ms.toUpperCase(Locale.ROOT);
            if ("REVIEW".equals(u) || "BLOCKED".equals(u) || ShadowingModerationState.isLocked(u)) return false;
        }
        return true;
    }

    static boolean isModerator() {
        return CurrentUser.hasRole("ROLE_MODERATOR") || CurrentUser.hasRole("ROLE_ADMIN")
                || CurrentUser.hasRole("ROLE_SUPER_ADMIN");
    }

    private static boolean isOwner(Video v, Long userId) {
        return VideoOwnership.isOwner(v, userId);
    }

    public boolean canEdit(Video video) {
        return VideoOwnership.canEdit(video);
    }

    public void requireOwner(Video video) {
        VideoOwnership.requireOwner(video);
    }

    public void requireReadable(Video video) {
        Long me = CurrentUser.currentUserId().orElse(null);
        // Removed for a valid report: nobody may open it any more, owner included.
        if (ShadowingModerationState.isRemoved(video.getModerationStatus())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Video này đã bị gỡ do vi phạm bản quyền hoặc quy định cộng đồng.");
        }
        // Reported and hidden: only its owner and moderators (who decide the report) may still open it.
        if (ShadowingModerationState.REPORTED.equalsIgnoreCase(video.getModerationStatus())
                && (isOwner(video, me) || isModerator())) {
            return;
        }
        // Public library items, or owner (draft/private/processing)
        if (isPublicReady(video) || isOwner(video, me)) {
            return;
        }
        // Legacy rows remain readable by logged-in users, but carry no editing rights.
        if (video.getOwnerId() == null && me != null) {
            return;
        }
        throw new ApiException(ErrorCode.FORBIDDEN, "Video này là riêng tư hoặc chưa xuất bản");
    }

    public List<String> getCategories() {
        return CategoryConstants.ALL;
    }

    private List<VideoSummaryDto> sortSummaries(List<VideoSummaryDto> summaries, String sort) {
        if ("duration-asc".equals(sort) || "duration-desc".equals(sort)) {
            return summaries.stream().sorted(LibraryFilters.duration(VideoSummaryDto::getDuration,
                    "duration-desc".equals(sort))).collect(Collectors.toList());
        }
        if (sort == null || sort.isBlank() || "popular".equals(sort)) {
            var snapshot = libraryCatalog.snapshot();
            var caps = snapshot.caps();
            Map<Long, Long> recentViews = snapshot.entries().stream().collect(Collectors.toMap(
                    ShadowingLibraryCatalog.Entry::id, e -> e.metrics().recentViews()));
            return summaries.stream().sorted(ShadowingLibraryCatalog.order("popular",
                    v -> new LibraryPopularity.Metrics(v.getAvgRating() == null ? 0 : v.getAvgRating(),
                            v.getRatingCount(), v.getViewCount(), recentViews.getOrDefault(v.getId(), 0L)),
                    VideoSummaryDto::getDuration, VideoSummaryDto::getTitle, VideoSummaryDto::getCreatedAt,
                    VideoSummaryDto::getId, caps)).collect(Collectors.toList());
        }
        if ("newest".equals(sort)) {
            return summaries.stream()
                    .sorted(Comparator.comparing(
                            (VideoSummaryDto v) -> v.getCreatedAt(),
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .collect(Collectors.toList());
        }
        if ("title".equals(sort)) {
            return summaries.stream()
                    .sorted(Comparator.comparing(v -> v.getTitle() != null ? v.getTitle().toLowerCase() : ""))
                    .collect(Collectors.toList());
        }
        if ("rating".equals(sort)) {
            return summaries.stream()
                    .sorted(Comparator.comparingDouble((VideoSummaryDto v) ->
                            v.getAvgRating() != null ? v.getAvgRating() : 0).reversed())
                    .collect(Collectors.toList());
        }
        if ("views".equals(sort)) {
            return summaries.stream()
                    .sorted(Comparator.<VideoSummaryDto>comparingInt(VideoSummaryDto::getViewCount).reversed())
                    .collect(Collectors.toList());
        }
        return summaries;
    }

    public Video getVideo(Long id) {
        Video video = videoRepository.findById(NullSafe.longId(id))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy video"));
        requireReadable(video);
        return video;
    }

    /**
     * {@link #getVideo} plus the age rating: for everything that plays or teaches the video. Thumbnails, titles,
     * status and the server-rendered pages keep using {@link #getVideo}, so a rated video stays visible.
     */
    public Video getVideoForViewing(Long id) {
        Video video = getVideo(id);
        requireAgeAllowed(video);
        return video;
    }

    public void requireAgeAllowed(Video video) {
        // Unrated videos (every video from before age ratings) need no birth-date lookup.
        if (video.getMinAge() == null) return;
        ageGate.requireAllowed(video, CurrentUser.currentUserId().orElse(null));
    }

    /** Summary used by public playlist/detail pages. */
    public VideoSummaryDto getSummary(Long id, String clientId) {
        Video video = getVideo(id);
        return mapSummaries(List.of(video), clientId).get(0);
    }

    /** Summaries in the order of {@code ids}, leaving out the videos this user may not open. */
    public List<VideoSummaryDto> getReadableSummaries(List<Long> ids, String clientId) {
        Map<Long, Video> byId = new HashMap<>();
        videoRepository.findAllById(ids).forEach(video -> byId.put(video.getId(), video));
        return mapSummaries(ids.stream().map(byId::get).filter(Objects::nonNull).filter(this::isReadable).toList(), clientId);
    }

    private boolean isReadable(Video video) {
        try {
            requireReadable(video);
            return true;
        } catch (ApiException e) {
            if (e.getErrorCode() != ErrorCode.FORBIDDEN) throw e;
            return false;
        }
    }

    /** Load without permission (internal processing). */
    public Video getVideoInternal(Long id) {
        return videoRepository.findById(NullSafe.longId(id)).orElseThrow();
    }

    @Transactional
    public Video updateVideo(Long id, VideoUpdateRequest req) {
        Video video = videoRepository.findById(NullSafe.longId(id)).orElseThrow();
        requireOwner(video);
        if (req.getTitle() != null) {
            video.setTitle(req.getTitle());
            // A reported or removed video stays locked; a rename must not clear that and trigger a fresh scan.
            if (!ShadowingModerationState.isLocked(video.getModerationStatus())) {
                video.setModerationStatus("NOT_SCANNED");
                video.setModerationSummary(null);
                video.setModerationCheckedAt(null);
            }
        }
        // Format and genres each replace only their own tags; level and series tags stay.
        if (req.getCategory() != null && !req.getCategory().isBlank()) {
            video.setTags(ShadowingVideoTags.withFormat(video.getTags(), resolveCategory(req.getCategory())));
        } else if (req.getTags() != null) {
            video.setTags(resolveTags(req.getTags()));
        }
        if (req.getGenres() != null) {
            try {
                video.setTags(ShadowingVideoTags.withGenres(video.getTags(), videoTags.genreTags(req.getGenres())));
            } catch (IllegalArgumentException e) {
                throw new ApiException(ErrorCode.BAD_REQUEST, e.getMessage());
            }
        }
        if (req.getVisibility() != null && !req.getVisibility().isBlank()) {
            try {
                video.setVisibility(VideoVisibility.valueOf(req.getVisibility().trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                // keep current
            }
        }
        if (req.getMinAge() != null) video.setMinAge(resolveMinAge(req.getMinAge()));
        return NullSafe.ref(videoRepository.save(video));
    }

    /** Owner, or a moderator reviewing the video from the player page, may change its age rating. */
    public boolean canRateAge(Video video) {
        return VideoOwnership.canEdit(video) || isModerator();
    }

    @Transactional
    public Video setAgeRating(Long id, Integer minAge) {
        Video video = videoRepository.findById(NullSafe.longId(id)).orElseThrow();
        if (!canRateAge(video)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Chỉ chủ video hoặc người kiểm duyệt mới đổi được nhãn độ tuổi.");
        }
        video.setMinAge(resolveMinAge(minAge));
        return NullSafe.ref(videoRepository.save(video));
    }

    private static Integer resolveMinAge(Integer minAge) {
        try {
            return VideoAgeRatings.parse(minAge);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    @Transactional
    public Video publish(Long id) {
        Video video = videoRepository.findById(NullSafe.longId(id)).orElseThrow();
        requireOwner(video);
        actionPolicy.assertCanAct(CurrentUser.requireUserId());
        if (ShadowingModerationState.isRemoved(video.getModerationStatus())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Video này đã bị gỡ do vi phạm bản quyền hoặc quy định cộng đồng.");
        }
        if (ShadowingModerationState.isLocked(video.getModerationStatus())) {
            throw new ApiException(ErrorCode.CONFLICT, "Video đang bị báo cáo, hãy chờ quản trị viên xem xét.");
        }
        boolean wasPublic = video.getVisibility() == VideoVisibility.PUBLIC;
        Map<String, Object> validation = subtitleService.validate(id);
        // Only hard errors block publish — warnings (gaps, missing translation) are ignored here
        Object validObj = validation.get("valid");
        boolean ok = validObj instanceof Boolean b ? b : Boolean.TRUE.equals(validObj);
        if (!ok) {
            throw new IllegalStateException("Validation failed: " + validation.get("errors"));
        }
        video.setStatus(VideoStatus.READY);

        Long me = CurrentUser.currentUserId().orElse(null);
        if (me != null) {
            moderationPort.checkPublish(String.valueOf(me));
        }

        // Full pipeline (text + quick/targeted frames) — re-run if never scanned or stale
        String ms = video.getModerationStatus();
        boolean needScan = ms == null || ms.isBlank()
                || "NOT_SCANNED".equalsIgnoreCase(ms)
                || "ERROR".equalsIgnoreCase(ms)
                // Re-check BLOCKED so older false-positive decisions do not remain permanent.
                || "BLOCKED".equalsIgnoreCase(ms);
        ModerationResult mod;
        if (needScan) {
            mod = videoModerationService.moderateVideo(id);
            video = videoRepository.findById(NullSafe.longId(id)).orElseThrow();
        } else {
            try {
                mod = ModerationResult.builder()
                        .verdict(ModerationVerdict.valueOf(ms.toUpperCase(Locale.ROOT)))
                        .summary(video.getModerationSummary())
                        .confidence(0.9)
                        .categories(List.of())
                        .modelName("cached")
                        .build();
            } catch (Exception e) {
                mod = videoModerationService.moderateVideo(id);
                video = videoRepository.findById(NullSafe.longId(id)).orElseThrow();
            }
        }

        if (mod.isBlocked() || "BLOCKED".equalsIgnoreCase(video.getModerationStatus())) {
            video.setVisibility(VideoVisibility.PRIVATE);
            videoRepository.save(video);
            throw new ApiException(ErrorCode.CONTENT_BLOCKED,
                    mod.getSummary() != null ? mod.getSummary()
                            : "Nội dung không phù hợp — không thể công khai.");
        }
        if (mod.needsReview() || "REVIEW".equalsIgnoreCase(video.getModerationStatus())
                || mod.getVerdict() == ModerationVerdict.ERROR) {
            video.setVisibility(VideoVisibility.PRIVATE);
            video.setModerationStatus(ModerationVerdict.REVIEW.name());
            Long moderationLogId = moderationPort.persistLog(
                    "VIDEO", id, video.getOwnerId(), "PUBLISH",
                    video.getModerationSummary(), mod);
            moderationPort.enqueueReview(moderationLogId, "VIDEO", id, video.getOwnerId(),
                    video.getTitle(), mod.getSummary());
            return NullSafe.ref(videoRepository.save(video));
        }

        // SAFE only
        video.setVisibility(VideoVisibility.PUBLIC);
        video.setModerationStatus(ModerationVerdict.SAFE.name());
        Video published = NullSafe.ref(videoRepository.save(video));
        if (!wasPublic && published.getOwnerId() != null) {
            eventPublisher.publishEvent(LearningEvent.shadowingPublished(
                    published.getOwnerId(), published.getId()));
        }
        return published;
    }

    @Transactional
    public void deleteVideo(Long id) {
        boolean sharedEnabled = createQuota != null && createQuota.sharedEnabled();
        Video video = (regeneration != null || sharedEnabled ? videoRepository.findForRemoval(NullSafe.longId(id))
                : videoRepository.findById(NullSafe.longId(id))).orElseThrow();
        requireOwner(video);
        boolean completedBefore = regeneration != null && regeneration.beforeDelete(video);
        boolean initialCost = regeneration != null && regeneration.initialCostIncurred(video);
        // Xóa sau mốc nhận kết quả không hoàn khoản tạo. Lỗi hệ thống quyết toán ở worker.
        if (!completedBefore && !initialCost
                && (video.getStatus() == VideoStatus.PROCESSING || video.getStatus() == VideoStatus.FAILED)) {
            if (sharedEnabled) createQuota.refundUnfinished(id, video.getOwnerId());
            else createQuota.refundUnfinished(id);
        }
        if (sharedEnabled) {
            if (video.getStatus() == VideoStatus.PROCESSING) {
                processingJobService.cancel(id);
                youtubeImportJobService.cancel(id);
            }
            createQuota.finishQuestions(id);
        }
        subtitleRepository.deleteByVideoId(id);
        commentRepository.deleteByVideoId(id);
        favoriteRepository.deleteByVideoId(id);
        ratingRepository.deleteByVideoId(id);
        watchSessionRepository.deleteByVideoId(id);
        video.getTags().clear();
        deleteFileIfExists(video.getVideoPath());
        deleteFileIfExists(video.getThumbnailPath());
        videoRepository.delete(video);
    }

    public void retryProcessing(Long id) {
        Video video = regeneration.claimRetry(id, false);
        if (video.getSourceUrl() != null && !video.getSourceUrl().isBlank()) {
            youtubeImportService.retryClaimedImport(video);
        } else {
            dispatchInitial(id, () -> processingJobService.retryProcessing(id));
        }
    }

    public void resumeProcessing(Long id) {
        Video video = videoRepository.findById(NullSafe.longId(id)).orElseThrow();
        requireOwner(video);
        if (video.getStatus() != VideoStatus.FAILED
                || video.getErrorMessage() == null
                || !video.getErrorMessage().startsWith(USER_CANCELLED_MESSAGE)) {
            throw new IllegalStateException("Chỉ có thể tiếp tục bài học đã được bạn dừng.");
        }
        if (regeneration != null) regeneration.requireOriginalJob(video);
        video.setStatus(VideoStatus.PROCESSING);
        video.setErrorMessage(null);
        videoRepository.save(video);
        if (video.getSourceUrl() != null && !video.getSourceUrl().isBlank()) {
            youtubeImportService.resumeImport(id);
        } else {
            dispatchInitial(id, () -> processingJobService.resumeProcessing(id));
        }
    }

    private void dispatchInitial(Long id, Runnable dispatch) {
        try {
            dispatch.run();
        } catch (org.springframework.core.task.TaskRejectedException rejected) {
            if (regeneration == null || !regeneration.enabled()) throw rejected;
            regeneration.failInitial(id, () -> true, "Chưa thể bắt đầu xử lý phụ đề. Hãy thử lại.");
        }
    }

    @Transactional
    public void abandonProcessing(Long id) {
        Video video = (regeneration == null ? videoRepository.findById(NullSafe.longId(id))
                : videoRepository.findForRemoval(NullSafe.longId(id))).orElseThrow();
        requireOwner(video);
        boolean isRunning = video.getStatus() == VideoStatus.PROCESSING;
        boolean isPaused = video.getStatus() == VideoStatus.FAILED
                && video.getErrorMessage() != null
                && video.getErrorMessage().startsWith(USER_CANCELLED_MESSAGE);
        if (!isRunning && !isPaused) {
            throw new IllegalStateException("Chỉ có thể bỏ một tiến trình đang chạy hoặc đang tạm dừng.");
        }
        if (isRunning) {
            if (regeneration != null) regeneration.stopAll(video);
            processingJobService.cancel(id);
            youtubeImportJobService.cancel(id);
        }
        video.setStatus(VideoStatus.FAILED);
        video.setErrorMessage(USER_ABANDONED_MESSAGE
                + " Bản nháp được giữ lại; bạn có thể tạo lại từ đầu khi quay lại.");
        videoRepository.save(video);
    }

    @Transactional
    public boolean cancelProcessing(Long id) {
        Video video = (regeneration == null ? videoRepository.findById(NullSafe.longId(id))
                : videoRepository.findForRemoval(NullSafe.longId(id))).orElseThrow();
        requireOwner(video);
        if (video.getStatus() != VideoStatus.PROCESSING) {
            throw new IllegalStateException("Bài học này không còn trong quá trình xử lý.");
        }
        boolean regenerating = regeneration != null && regeneration.stopAll(video);
        processingJobService.cancel(id);
        youtubeImportJobService.cancel(id);
        video.setStatus(VideoStatus.FAILED);
        video.setErrorMessage(regenerating ? "Đã dừng tạo lại. Hãy mở trình chỉnh sửa phụ đề để tạo lại."
                : USER_CANCELLED_MESSAGE + " Bạn có thể tiếp tục với thiết lập hiện tại hoặc tạo bài mới.");
        videoRepository.save(video);
        return regenerating;
    }

    /** Falls back to the level chosen (or suggested by AI) on the question preparation page. */
    private void applyPreparedLevel(VideoSummaryDto dto, String selected, String suggested) {
        if (selected != null && !selected.isBlank()) {
            dto.setEstimatedLevel(selected.toUpperCase(Locale.ROOT));
            dto.setLevelSource(selected.equalsIgnoreCase(suggested) ? "AI" : "CREATOR");
        } else if (suggested != null && !suggested.isBlank()) {
            dto.setEstimatedLevel(suggested.toUpperCase(Locale.ROOT));
            dto.setLevelSource("AI");
        }
    }

    private VideoSummaryDto toSummary(Video v, String clientId, Set<Long> favoriteIds, Map<Long, Integer> userRatings,
                                      Long currentUserId, VideoSummaryStatsRepository.Stats stats) {
        VideoSummaryDto dto = new VideoSummaryDto();
        dto.setId(v.getId());
        dto.setTitle(v.getTitle());
        dto.setStatus(v.getStatus());
        dto.setThumbnailPath(v.getThumbnailPath());
        dto.setDuration(v.getDuration());
        dto.setProcessingStep(v.getProcessingStep());
        dto.setProgressPercent(v.getProgressPercent());
        dto.setCreatedAt(v.getCreatedAt());
        dto.setTags(v.getTags().stream().map(tag -> tag.getName()).collect(Collectors.toList()));
        dto.setCategory(extractCategory(v));
        dto.setGenres(ShadowingVideoTags.genresOf(v.getTags()));
        v.getTags().stream().map(Tag::getName).filter(Objects::nonNull)
                .map(String::trim).filter(name -> name.matches("(?i)N[1-5]"))
                .findFirst().ifPresent(level -> {
                    dto.setEstimatedLevel(level.toUpperCase(Locale.ROOT));
                    dto.setLevelSource("CREATOR");
                });
        if (dto.getEstimatedLevel() == null) applyPreparedLevel(dto, stats.selectedLevel(), stats.suggestedLevel());
        dto.setSubtitleCount(stats.subtitles());
        dto.setOwnerId(v.getOwnerId());
        dto.setVisibility(v.getVisibility() != null ? v.getVisibility().name() : VideoVisibility.PRIVATE.name());
        dto.setMinAge(v.getMinAge());
        dto.setOwnedByMe(currentUserId != null && currentUserId.equals(v.getOwnerId()));
        dto.setViewCount(stats.views());
        dto.setAvgRating(stats.averageRating());
        dto.setRatingCount((int) Math.min(Integer.MAX_VALUE, stats.ratings()));
        dto.setCommentCount(stats.comments());
        if (clientId != null) {
            dto.setFavorited(favoriteIds.contains(v.getId()));
            dto.setUserRating(userRatings.get(v.getId()));
        }
        return dto;
    }

    private Map<Long, Integer> loadUserRatings(String clientId, List<Video> videos) {
        if (clientId == null || clientId.isBlank()) return Map.of();
        return ratingRepository.findRatings(clientId, videos.stream().map(Video::getId).toList());
    }

    private String extractCategory(Video v) {
        return v.getTags().stream()
                .map(tag -> tag.getName())
                .filter(CategoryConstants::isValid)
                .findFirst()
                .orElse(CategoryConstants.DEFAULT);
    }

    private List<Tag> resolveCategory(String category) {
        return resolveTags(List.of(CategoryConstants.normalize(category)));
    }

    private List<Tag> resolveTags(List<String> tagNames) {
        if (tagNames == null) return new ArrayList<>();
        List<Tag> tags = new ArrayList<>();
        for (String name : tagNames) {
            if (name == null || name.isBlank()) continue;
            String trimmed = name.trim();
            Tag tag = tagRepository.findByNameAndTagType(trimmed, Tag.TagType.VIDEO).orElseGet(() -> {
                Tag t = new Tag();
                t.setName(trimmed);
                t.setCode("VIDEO_" + Integer.toUnsignedString(trimmed.hashCode(), 36).toUpperCase(Locale.ROOT));
                t.setTagType(Tag.TagType.VIDEO);
                return tagRepository.save(t);
            });
            tags.add(tag);
        }
        return tags;
    }

    private String saveThumbnail(MultipartFile thumbnail) throws Exception {
        String contentType = thumbnail.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new IllegalArgumentException("Ảnh bìa phải là file ảnh (JPG, PNG, WebP).");
        }
        if (thumbnail.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException("Ảnh bìa quá lớn (tối đa 5MB).");
        }

        File dir = new File(thumbnailDir);
        if (!dir.exists()) dir.mkdirs();

        String ext = ".jpg";
        if ("image/png".equals(contentType)) ext = ".png";
        else if ("image/webp".equals(contentType)) ext = ".webp";

        String fileName = UUID.randomUUID() + ext;
        File target = new File(dir.getAbsolutePath(), fileName);
        thumbnail.transferTo(target);
        return target.getAbsolutePath();
    }

    private void deleteFileIfExists(String path) {
        if (path != null) {
            File f = new File(path);
            if (f.exists()) f.delete();
        }
    }
}
