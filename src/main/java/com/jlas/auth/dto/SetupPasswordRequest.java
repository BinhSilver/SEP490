package com.jlas.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

/** First password for an account that signs in with Google only, confirmed by a code sent to its email. */
@Data
public class SetupPasswordRequest {
    @NotBlank
    @Pattern(regexp = "\\d{6}", message = "Mã xác nhận gồm đúng 6 chữ số")
    @ToString.Exclude
    private String otp;

    @NotBlank
    @Size(min = 8, max = 72, message = "Mật khẩu cần từ 8 đến 72 ký tự")
    @ToString.Exclude
    private String password;

    @NotBlank
    @ToString.Exclude
    private String confirmPassword;

    @AssertTrue(message = "Mật khẩu nhập lại không khớp")
    public boolean isPasswordConfirmed() {
        return password != null && password.equals(confirmPassword);
    }
}
