package com.jlas.moderation.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppealAttachmentStorageTest {
    @TempDir Path dir;

    private static void assertBadRequest(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }

    @Test void validPdfIsStoredUnderARandomKey() {
        var storage = new AppealAttachmentStorage(dir.toString());
        byte[] pdf = "%PDF-1.4\nnội dung\n%%EOF".getBytes(StandardCharsets.UTF_8);
        var stored = storage.store(new MockMultipartFile("f", "C:\\docs\\bằng chứng.pdf", "application/pdf", pdf));
        assertThat(stored.key()).endsWith(".pdf");
        assertThat(stored.name()).isEqualTo("bằng chứng.pdf");
        assertThat(stored.size()).isEqualTo(pdf.length);
        assertThat(storage.path(stored.key())).exists();
    }

    @Test void fakePdfsAreRejected() {
        var storage = new AppealAttachmentStorage(dir.toString());
        assertBadRequest(() -> storage.store(new MockMultipartFile("f", "a.pdf", "application/pdf", "hello".getBytes())));
        assertBadRequest(() -> storage.store(new MockMultipartFile("f", "a.pdf", "text/plain",
                "%PDF-1.4 %%EOF".getBytes())));
    }

    @Test void imagesUseTheSharedImageValidation() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB), "png", out);
        var storage = new AppealAttachmentStorage(dir.toString());
        assertThat(storage.store(new MockMultipartFile("f", "a.png", "image/png", out.toByteArray())).key()).endsWith(".png");
        assertThatThrownBy(() -> storage.store(new MockMultipartFile("f", "a.png", "image/png", new byte[20])))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE));
    }

    @Test void pathRejectsTraversalAndSubfolders() {
        var storage = new AppealAttachmentStorage(dir.toString());
        assertBadRequest(() -> storage.path("../secret.pdf"));
        assertBadRequest(() -> storage.path("sub/a.pdf"));
        assertThat(storage.path("a.pdf").getParent()).isEqualTo(dir.toAbsolutePath().normalize());
    }
}
