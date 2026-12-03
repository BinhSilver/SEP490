package com.jlas.game.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class AvatarFramePackServiceTest {
    @TempDir Path temp;

    @Test void validPackSavesImageAndReturnsNormalizedGemLocations() throws Exception {
        var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        var buffer = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(buffer)) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write("{\"image\":\"frame.png\",\"gems\":{\"big\":[[50,10]]}}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("frame.png"));
            zip.write(png.toByteArray());
            zip.closeEntry();
        }
        var result = new AvatarFramePackService(temp.toString()).upload(buffer.toByteArray());
        assertThat(result.image()).startsWith("/uploads/avatar-frames/").endsWith(".png");
        assertThat(result.gems()).isEqualTo("{\"big\":[[50.0,10.0]]}");
        assertThat(java.nio.file.Files.readAllBytes(temp.resolve(result.image().substring(result.image().lastIndexOf('/') + 1))))
                .isEqualTo(png.toByteArray());
    }

    @Test void normalizesValidGemsAndRejectsOutOfBoundsCoordinates() {
        assertThat(AvatarFramePackService.normalizeGems("  ")).isNull();
        assertThat(AvatarFramePackService.normalizeGems("{\"gems\":[[0,100],[50,25]]}"))
                .isEqualTo("{\"gems\":[[0.0,100.0],[50.0,25.0]]}");
        assertThatThrownBy(() -> AvatarFramePackService.normalizeGems("{\"gems\":[[101,1]]}"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> AvatarFramePackService.normalizeGems("{\"unknown\":[]}"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test void emptyUploadAndNonImageAreRejectedBeforeWriting() {
        var service = new AvatarFramePackService("unused");
        assertThatThrownBy(() -> service.upload(new byte[0]))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> AvatarFramePackService.validateImage(new byte[] {1, 2, 3}))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
