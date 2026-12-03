package com.jlas.auth.service;

import com.jlas.auth.entity.AvatarSubmission;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.AvatarSubmissionRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.dto.ModerationResult;
import com.jlas.moderation.model.ModerationVerdict;
import com.jlas.moderation.service.ContentModerationPort;
import com.jlas.moderation.service.ModerationRateLimitService;
import com.jlas.moderation.service.UserActionPolicyPort;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvatarUploadServiceTest {
    @TempDir Path dir;
    private final AvatarSubmissionRepository submissions = mock(AvatarSubmissionRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ContentModerationPort moderation = mock(ContentModerationPort.class);
    private final ModerationRateLimitService limits = mock(ModerationRateLimitService.class);
    private final UserActionPolicyPort policy = mock(UserActionPolicyPort.class);
    private AvatarUploadService service;
    private final User user = User.builder().id(7L).build();

    @BeforeEach void setUp() {
        service = new AvatarUploadService(dir.resolve("public").toString(), dir.resolve("private").toString(),
                submissions, users, moderation, limits, policy);
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(user));
        when(submissions.save(any())).thenAnswer(inv -> {
            AvatarSubmission s = inv.getArgument(0);
            if (s.getId() == null) s.setId(20L);
            return s;
        });
    }

    @AfterEach void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    private static byte[] png(int width, int height) throws Exception {
        var out = new ByteArrayOutputStream();
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x += 7) for (int y = 0; y < height; y += 5) image.setRGB(x, y, (x * 31 + y * 17) & 0xFFFFFF);
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static ModerationResult verdict(ModerationVerdict v, String model) {
        return ModerationResult.builder().verdict(v).modelName(model).summary("s").build();
    }

    @Test void safeAvatarIsShrunkPublishedAndSetOnProfile() throws Exception {
        when(moderation.scanImage(any(), anyString())).thenReturn(verdict(ModerationVerdict.SAFE, "vision"));
        var result = service.store(7L, new MockMultipartFile("f", "me.png", "image/png", png(1200, 900)));
        assertThat(result.moderationStatus()).isEqualTo("SAFE");
        assertThat(result.avatar()).startsWith("/uploads/avatar/u7-").endsWith(".jpg");
        assertThat(user.getAvatarUrl()).isEqualTo(result.avatar());
        try (var files = Files.list(dir.resolve("public"))) {
            Path stored = files.findFirst().orElseThrow();
            var image = ImageIO.read(stored.toFile());
            assertThat(Math.max(image.getWidth(), image.getHeight())).isEqualTo(512);
        }
        verify(policy).assertCanAct(7L);
        verify(limits).checkImageUpload("avatar:7");
    }

    @Test void skippedDeepScanGoesToReviewAndStaysPrivate() throws Exception {
        when(moderation.scanImage(any(), anyString())).thenReturn(verdict(ModerationVerdict.SAFE, "vision-skipped"));
        when(moderation.persistLog(any(), any(), any(), any(), any(), any())).thenReturn(5L);
        var result = service.store(7L, new MockMultipartFile("f", "me.png", "image/png", png(100, 100)));
        assertThat(result.moderationStatus()).isEqualTo("REVIEW");
        assertThat(result.avatar()).isNull();
        assertThat(Files.exists(dir.resolve("public"))).isFalse();
        verify(moderation).enqueueReview(eq(5L), eq("USER_AVATAR"), eq(20L), eq(7L), anyString(), eq("s"));
    }

    @Test void onlyApprovedOwnAvatarUrlsAreAccepted() {
        when(submissions.existsByUserIdAndStorageKeyAndStatus(7L, "k.jpg", "SAFE")).thenReturn(true);
        service.assertApproved(7L, "/uploads/avatar/k.jpg");
        assertThatThrownBy(() -> service.assertApproved(7L, "https://evil/x.jpg")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONTENT_PENDING_REVIEW));
        assertThatThrownBy(() -> service.assertApproved(8L, "/uploads/avatar/k.jpg")).isInstanceOf(ApiException.class);
    }

    @Test void approvingAnOlderSubmissionIsRejected() throws Exception {
        var old = AvatarSubmission.builder().id(20L).userId(7L).storageKey("a.jpg").originalName("a").status("REVIEW").build();
        when(submissions.findById(20L)).thenReturn(Optional.of(old));
        when(submissions.findFirstByUserIdOrderByIdDesc(7L)).thenReturn(Optional.of(
                AvatarSubmission.builder().id(21L).userId(7L).build()));
        assertThatThrownBy(() -> service.resolve("USER_AVATAR", 20L, true, "ok")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));

        Files.createDirectories(dir.resolve("private"));
        Files.write(dir.resolve("private/a.jpg"), new byte[] {1});
        when(submissions.findFirstByUserIdOrderByIdDesc(7L)).thenReturn(Optional.of(old));
        service.resolve("USER_AVATAR", 20L, true, "ok");
        assertThat(old.getStatus()).isEqualTo("SAFE");
        assertThat(user.getAvatarUrl()).isEqualTo("/uploads/avatar/a.jpg");
        assertThat(dir.resolve("public/a.jpg")).exists();
    }

    @Test void rejectingRemovesCurrentAvatarAfterCommit() throws Exception {
        var sub = AvatarSubmission.builder().id(20L).userId(7L).storageKey("a.jpg").originalName("a").status("SAFE").build();
        when(submissions.findById(20L)).thenReturn(Optional.of(sub));
        user.setAvatarUrl("/uploads/avatar/a.jpg");
        Files.createDirectories(dir.resolve("public"));
        Files.write(dir.resolve("public/a.jpg"), new byte[] {1});
        TransactionSynchronizationManager.initSynchronization();
        service.resolve("USER_AVATAR", 20L, false, "không phù hợp");
        assertThat(user.getAvatarUrl()).isNull();
        assertThat(sub.getStatus()).isEqualTo("BLOCKED");
        assertThat(dir.resolve("public/a.jpg")).exists();
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(dir.resolve("public/a.jpg")).doesNotExist();
    }

    @Test void shrinkKeepsSmallWebpAndRotatedImages() throws Exception {
        byte[] small = png(100, 100);
        assertThat(AvatarUploadService.shrink(small, "png").bytes()).isSameAs(small);
        byte[] webp = new byte[20];
        assertThat(AvatarUploadService.shrink(webp, "webp").bytes()).isSameAs(webp);
        assertThat(AvatarUploadService.hasExifRotation(new byte[] {1, 2, 3, 4})).isFalse();
        // JPEG SOI + APP1 Exif (big-endian) with orientation 6 (rotate 90)
        byte[] rotated = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0, 30, 'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0};
        assertThat(AvatarUploadService.hasExifRotation(rotated)).isTrue();
        assertThat(AvatarUploadService.shrink(rotated, "jpg").bytes()).isSameAs(rotated);
        assertThat(AvatarUploadService.hasImageSignature(new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'}, "webp")).isTrue();
        assertThat(AvatarUploadService.hasImageSignature(null, "png")).isFalse();
        verify(users, never()).save(any());
    }
}
