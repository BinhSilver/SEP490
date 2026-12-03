package com.jlas.moderation.util;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadFilesTest {
    private static void assertCode(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void readRejectsMissingEmptyAndOversizedFiles() {
        assertCode(ErrorCode.BAD_REQUEST, () -> UploadFiles.read(null, 10));
        assertCode(ErrorCode.BAD_REQUEST, () -> UploadFiles.read(new MockMultipartFile("f", new byte[0]), 10));
        assertCode(ErrorCode.PAYLOAD_TOO_LARGE, () -> UploadFiles.read(new MockMultipartFile("f", new byte[11]), 10));
        assertThat(UploadFiles.read(new MockMultipartFile("f", new byte[10]), 10)).hasSize(10);
    }

    @Test void extensionAndDisplayNameAreSanitised() {
        assertThat(UploadFiles.extension("Photo.JPG")).isEqualTo("jpg");
        assertThat(UploadFiles.extension("archive.tar.gz")).isEqualTo("gz");
        assertThat(UploadFiles.extension("noext")).isEmpty();
        assertThat(UploadFiles.extension(null)).isEmpty();
        assertThat(UploadFiles.displayName("C:\\Users\\a\\bài\u0007.pdf")).isEqualTo("bài.pdf");
        assertThat(UploadFiles.displayName("/tmp/x/y.png")).isEqualTo("y.png");
        assertThat(UploadFiles.displayName(null)).isEqualTo("file");
        assertThat(UploadFiles.displayName("a".repeat(250))).hasSize(200);
    }

    @Test void writeCreatesParentsAndDeleteIsBestEffort(@TempDir Path dir) throws Exception {
        Path target = dir.resolve("nested/deeper/file.bin");
        UploadFiles.write(target, new byte[] {1, 2, 3});
        assertThat(Files.readAllBytes(target)).containsExactly(1, 2, 3);
        UploadFiles.delete(target);
        assertThat(target).doesNotExist();
        UploadFiles.delete(target);
    }
}
