package com.jlas.moderation.util;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageUploadsTest {
    private static byte[] image(String format) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    private static byte[] webp(int length) {
        byte[] b = new byte[length];
        System.arraycopy("RIFF".getBytes(), 0, b, 0, 4);
        ByteBuffer.wrap(b, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(length - 8);
        System.arraycopy("WEBPVP8 ".getBytes(), 0, b, 8, 8);
        return b;
    }

    private static void assertInvalid(MockMultipartFile file, boolean allowGif) {
        assertThatThrownBy(() -> ImageUploads.validate(file, 1_000_000, allowGif))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE));
    }

    @Test void acceptsRealPngAndJpegWithMatchingMime() throws Exception {
        byte[] png = image("png");
        assertThat(ImageUploads.validate(new MockMultipartFile("f", "a.png", "image/png", png), 1_000_000, false))
                .isEqualTo(png);
        byte[] jpg = image("jpg");
        assertThat(ImageUploads.validate(new MockMultipartFile("f", "a.JPEG", "IMAGE/JPEG", jpg), 1_000_000, false))
                .isEqualTo(jpg);
    }

    @Test void rejectsMimeMismatchSpoofedSignatureAndGifWhenNotAllowed() throws Exception {
        byte[] png = image("png");
        assertInvalid(new MockMultipartFile("f", "a.png", "image/jpeg", png), false);
        assertInvalid(new MockMultipartFile("f", "a.jpg", "image/jpeg", png), false);
        assertInvalid(new MockMultipartFile("f", "a.exe", "image/png", png), false);
        byte[] gif = image("gif");
        assertInvalid(new MockMultipartFile("f", "a.gif", "image/gif", gif), false);
        assertThat(ImageUploads.validate(new MockMultipartFile("f", "a.gif", "image/gif", gif), 1_000_000, true))
                .isEqualTo(gif);
    }

    @Test void rejectsCorruptImageBodyBehindValidHeader() throws Exception {
        byte[] png = image("png");
        byte[] truncated = Arrays.copyOf(png, 20);
        assertInvalid(new MockMultipartFile("f", "a.png", "image/png", truncated), false);
    }

    @Test void webpIsCheckedBySignatureAndRiffLength() {
        assertThat(ImageUploads.hasSignature(webp(40), "webp")).isTrue();
        byte[] wrongLength = webp(40);
        wrongLength[4] = 99;
        assertThat(ImageUploads.hasSignature(wrongLength, "webp")).isFalse();
        assertThat(ImageUploads.hasSignature(webp(20), "webp")).isFalse();
        assertThat(ImageUploads.validate(new MockMultipartFile("f", "a.webp", "image/webp", webp(40)), 1_000_000, false))
                .hasSize(40);
    }

    @Test void shortOrUnknownInputHasNoSignature() {
        assertThat(ImageUploads.hasSignature(null, "png")).isFalse();
        assertThat(ImageUploads.hasSignature(new byte[11], "png")).isFalse();
        assertThat(ImageUploads.hasSignature(new byte[20], "bmp")).isFalse();
    }
}
