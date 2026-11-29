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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AvatarUploadServiceTest {
    private static final long USER_ID = 7L;
    private static final String OLD_AVATAR = "/uploads/avatar/existing.png";

    @TempDir
    Path directory;
    private final AvatarSubmissionRepository submissions = mock(AvatarSubmissionRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ContentModerationPort moderation = mock(ContentModerationPort.class);
    private final User user = User.builder().id(USER_ID).avatarUrl(OLD_AVATAR).build();
    private AvatarUploadService service;
    private Path published;
    private Path pending;

    @BeforeEach
    void setUp() {
        published = directory.resolve("published");
        pending = directory.resolve("pending");
        service = new AvatarUploadService(published.toString(), pending.toString(), submissions, users, moderation,
                mock(ModerationRateLimitService.class), mock(UserActionPolicyPort.class));
    }

    @Test
    @DisplayName("FE-07 TC-04: moderation scans the image before publishing an approved avatar")
    void scanRunsBeforePublishingAndApprovedImageBecomesTheAvatar() throws IOException {
        var png = imageBytes();
        stubStorage();
        when(moderation.scanImage(any(Path.class), eq("avatar.png"))).thenAnswer(call -> {
            Path scanned = call.getArgument(0);
            assertEquals(pending, scanned.getParent());
            assertArrayEquals(png, Files.readAllBytes(scanned));
            assertFalse(Files.exists(published));
            assertEquals(OLD_AVATAR, user.getAvatarUrl());
            return ModerationResult.builder().verdict(ModerationVerdict.SAFE).modelName("fixture").build();
        });

        var result = service.store(USER_ID, upload(png));

        assertEquals("SAFE", result.moderationStatus());
        assertEquals(12L, result.id());
        assertEquals(result.avatar(), user.getAvatarUrl());
        assertTrue(result.avatar().startsWith("/uploads/avatar/"));
        assertArrayEquals(png, Files.readAllBytes(published.resolve(Path.of(result.avatar()).getFileName())));
        verify(users).save(user);
    }

    @Test
    @DisplayName("FE-07 TC-04: a skipped moderation scan leaves the avatar private")
    void skippedScanQueuesReviewAndLeavesTheCurrentAvatarInPlace() throws IOException {
        stubStorage();
        when(moderation.scanImage(any(Path.class), eq("avatar.png"))).thenReturn(ModerationResult.builder()
                .verdict(ModerationVerdict.SAFE).modelName("vision-skipped").summary("Fixture review").build());
        when(moderation.persistLog(eq("USER_AVATAR"), eq(12L), eq(USER_ID), eq("UPLOAD"), anyString(), any()))
                .thenReturn(33L);

        var result = service.store(USER_ID, upload(imageBytes()));

        assertEquals("REVIEW", result.moderationStatus());
        assertNull(result.avatar());
        assertEquals(OLD_AVATAR, user.getAvatarUrl());
        assertFalse(Files.exists(published));
        verify(users, never()).save(any());
        verify(moderation).enqueueReview(eq(33L), eq("USER_AVATAR"), eq(12L), eq(USER_ID), anyString(), eq("Fixture review"));
    }

    @Test
    @DisplayName("FE-07 TC-05: accepts ten MiB and rejects oversized or unsupported uploads")
    void permitsTenMiBAndRejectsOneByteOverOrAnUnsupportedFile() throws IOException {
        int limit = 10 * 1024 * 1024;
        var oversized = assertThrows(ApiException.class, () -> service.store(USER_ID, upload(new byte[limit + 1])));
        assertEquals(ErrorCode.PAYLOAD_TOO_LARGE, oversized.getErrorCode());
        assertTrue(oversized.getMessage().contains("10 MB"));
        var pdf = new MockMultipartFile("file", "notes.pdf", "application/pdf",
                "%PDF-1.7 fixture".getBytes(StandardCharsets.US_ASCII));
        var invalid = assertThrows(ApiException.class, () -> service.store(USER_ID, pdf));
        assertEquals(ErrorCode.INVALID_IMAGE, invalid.getErrorCode());
        assertEquals(OLD_AVATAR, user.getAvatarUrl());
        verifyNoInteractions(users, submissions, moderation);

        stubStorage();
        when(moderation.scanImage(any(Path.class), eq("avatar.png"))).thenReturn(ModerationResult.builder()
                .verdict(ModerationVerdict.SAFE).modelName("fixture").build());
        // Append padding after the PNG image so the decoder still receives a valid image at the exact limit.
        var result = service.store(USER_ID, upload(Arrays.copyOf(imageBytes(), limit)));
        assertEquals("SAFE", result.moderationStatus());
    }

    private void stubStorage() {
        when(users.findForProfileUpdate(USER_ID)).thenReturn(Optional.of(user));
        when(submissions.save(any(AvatarSubmission.class))).thenAnswer(call -> {
            AvatarSubmission submission = call.getArgument(0);
            submission.setId(12L);
            return submission;
        });
    }

    private static MockMultipartFile upload(byte[] bytes) {
        return new MockMultipartFile("file", "avatar.png", "image/png", bytes);
    }

    private static byte[] imageBytes() throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }
}
