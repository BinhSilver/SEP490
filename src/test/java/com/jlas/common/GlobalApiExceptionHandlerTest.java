package com.jlas.common;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalApiExceptionHandlerTest {
    private final GlobalApiExceptionHandler handler = new GlobalApiExceptionHandler();

    @Test void apiExceptionUsesErrorCodeStatusAndName() {
        var response = handler.api(new ApiException(ErrorCode.NOT_FOUND, "Không tìm thấy"));
        assertThat(response.getStatusCode()).isEqualTo(ErrorCode.NOT_FOUND.getStatus());
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getCode()).isEqualTo("NOT_FOUND");
        assertThat(response.getBody().getMessage()).isEqualTo("Không tìm thấy");
    }

    @Test void validationCollectsFirstMessagePerFieldInVietnamese() throws Exception {
        var binding = new BeanPropertyBindingResult(new Object(), "form");
        binding.addError(new FieldError("form", "email", "must be a well-formed email address"));
        binding.addError(new FieldError("form", "email", "second message ignored"));
        binding.addError(new FieldError("form", "name", "must not be blank"));
        binding.addError(new ObjectError("passwordForm", "password confirmation does not match"));
        var parameter = new MethodParameter(Object.class.getMethod("equals", Object.class), 0);
        var response = handler.validation(new MethodArgumentNotValidException(parameter, binding));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getErrors()).hasSize(3)
                .containsEntry("email", "Email chưa đúng định dạng.")
                .containsEntry("name", "Vui lòng điền đầy đủ thông tin bắt buộc.")
                .containsEntry("passwordForm", "Xác nhận mật khẩu chưa khớp.");
        assertThat(response.getBody().getMessage()).isEqualTo("Email chưa đúng định dạng.");
    }

    @Test void responseStatusReasonIsTranslatedAndCoded() {
        var unverified = handler.status(new ResponseStatusException(HttpStatus.FORBIDDEN, "Account not verified"));
        assertThat(unverified.getBody().getCode()).isEqualTo("ACCOUNT_UNVERIFIED");
        var forbidden = handler.status(new ResponseStatusException(HttpStatus.FORBIDDEN, "Forbidden"));
        assertThat(forbidden.getBody().getMessage()).isEqualTo("Bạn không có quyền thực hiện thao tác này.");
        assertThat(forbidden.getBody().getCode()).isNull();
        var login = handler.status(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        assertThat(login.getBody().getMessage()).isEqualTo("Email hoặc mật khẩu không chính xác.");
        var noReason = handler.status(new ResponseStatusException(HttpStatus.BAD_GATEWAY));
        assertThat(noReason.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(noReason.getBody().getMessage()).isEqualTo("Yêu cầu không thành công.");
    }

    @Test void databaseErrorsNeverExposeSql() {
        var conflict = handler.dataAccess(new DataIntegrityViolationException("Duplicate entry 'x' for key"));
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflict.getBody().getMessage()).doesNotContain("Duplicate");
        var failure = handler.dataAccess(new QueryTimeoutException("SELECT * FROM users"));
        assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(failure.getBody().getCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(failure.getBody().getMessage()).doesNotContain("SELECT");
    }

    @Test void malformedBodyAndOversizedUploadUseSharedEnvelope() {
        var malformed = handler.unreadableBody(new HttpMessageNotReadableException("bad json",
                new MockHttpInputMessage(new byte[0])));
        assertThat(malformed.getBody().getCode()).isEqualTo("MALFORMED_REQUEST");
        var tooLarge = handler.uploadTooLarge(new MaxUploadSizeExceededException(1024));
        assertThat(tooLarge.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(tooLarge.getBody().getCode()).isEqualTo("PAYLOAD_TOO_LARGE");
    }
}
