package com.jlas.moderation.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModerationRateLimitServiceTest {
    private static ModerationRateLimitService service(int comments, int images, int publishes) {
        var service = new ModerationRateLimitService();
        ReflectionTestUtils.setField(service, "commentPerMinute", comments);
        ReflectionTestUtils.setField(service, "imagePerHour", images);
        ReflectionTestUtils.setField(service, "publishPerHour", publishes);
        return service;
    }

    @Test void blocksOnceLimitIsReachedPerKeyAndAction() {
        var service = service(2, 1, 1);
        service.checkComment("u7");
        service.checkComment("u7");
        assertThatThrownBy(() -> service.checkComment("u7")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        // separate buckets per user and per action
        assertThatCode(() -> service.checkComment("u8")).doesNotThrowAnyException();
        assertThatCode(() -> service.checkImageUpload("u7")).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.checkImageUpload("u7")).hasMessageContaining("Upload ảnh");
        assertThatCode(() -> service.checkPublish("u7")).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.checkPublish("u7")).hasMessageContaining("Publish");
    }

    @Test void nonPositiveLimitDisablesTheCheck() {
        var service = service(0, -1, 0);
        for (int i = 0; i < 50; i++) {
            service.checkComment("u7");
            service.checkImageUpload("u7");
            service.checkPublish("u7");
        }
    }
}
