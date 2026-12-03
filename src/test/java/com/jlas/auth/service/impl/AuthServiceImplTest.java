package com.jlas.auth.service.impl;

import com.jlas.auth.dto.*;
import com.jlas.auth.entity.*;
import com.jlas.auth.mapper.UserMapper;
import com.jlas.auth.repository.*;
import com.jlas.auth.service.*;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.config.AuthProperties;
import com.jlas.moderation.dto.ModerationResult;
import com.jlas.moderation.model.ModerationVerdict;
import com.jlas.moderation.service.ContentModerationPort;
import com.jlas.notification.service.UserNotificationPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {
    @Mock UserRepository users;
    @Mock RoleRepository roles;
    @Mock AuthTokenRepository tokens;
    @Mock PasswordEncoder passwords;
    @Mock UserMapper mapper;
    @Mock EmailService email;
    @Mock GoogleTokenService google;
    @Mock LoginAttemptThrottle throttle;
    @Mock PasswordResetService resets;
    @Mock UserNotificationPort notifications;
    @Mock AvatarUploadService avatars;
    @Mock ContentModerationPort moderation;
    AuthServiceImpl service;
    User user;

    @BeforeEach
    void setUp() {
        service = new AuthServiceImpl(users, roles, tokens, passwords,
                new AuthProperties("0123456789abcdef0123456789abcdef", 3600, 86400), mapper, email, google,
                throttle, resets, notifications, avatars, moderation);
        ReflectionTestUtils.setField(service, "verificationTokenTtl", 900L);
        user = User.builder().id(7L).email("user@example.com").passwordHash("stored-hash")
                .isVerified(true).fullName("Aki").role(Role.builder().name("LEARNER").build()).build();
    }

    @Test
    void loginNormalizesEmailIssuesRefreshTokenAndGreetsFirstLogin() {
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwords.matches("secret", "stored-hash")).thenReturn(true);
        LoginResponse result = service.login(login(), " 192.0.2.1 ", "Chrome/120 Windows");
        assertThat(result.getAccessToken()).isNotBlank();
        assertThat(result.getRefreshToken()).isNotBlank();
        assertThat(result.getTokenType()).isEqualTo("Bearer");
        assertThat(result.getExpiresIn()).isEqualTo(3600);
        assertThat(user.getLastLoginAt()).isNotNull();
        verify(throttle).assertAllowed("user@example.com", " 192.0.2.1 ");
        verify(throttle).recordSuccess("user@example.com", " 192.0.2.1 ");
        verify(notifications).greetDaily(7L, "Aki", true);
        ArgumentCaptor<AuthToken> saved = ArgumentCaptor.forClass(AuthToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getTokenHash()).isEqualTo(hash(result.getRefreshToken()));
        assertThat(saved.getValue().getTokenType()).isEqualTo("REFRESH");
        assertThat(saved.getValue().getIpAddress()).isEqualTo("192.0.2.1");
        assertThat(saved.getValue().getDeviceInfo()).isEqualTo("Chrome/120 Windows");
    }

    @Test
    void loginRejectsUnknownOrWrongPasswordWithoutRecordingSuccess() {
        assertStatus(HttpStatus.UNAUTHORIZED, () -> service.login(login(), "ip"));
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        assertStatus(HttpStatus.UNAUTHORIZED, () -> service.login(login(), "ip"));
        verify(throttle, never()).recordSuccess(anyString(), anyString());
        verify(tokens, never()).save(any());
    }

    @Test
    void loginRejectsLockedAndUnverifiedAccounts() {
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwords.matches("secret", "stored-hash")).thenReturn(true);
        user.setLockedAt(LocalDateTime.now());
        assertCode(ErrorCode.ACCOUNT_LOCKED, () -> service.login(login(), "ip"));
        user.setLockedAt(null);
        user.setIsVerified(false);
        assertCode(ErrorCode.EMAIL_UNVERIFIED, () -> service.login(login(), "ip"));
        verify(tokens, never()).save(any());
    }

    @Test
    void registerPersistsUnverifiedLearnerAndHashesPasswordAndVerificationOtp() {
        RegisterRequest request = register();
        when(roles.findByName("LEARNER")).thenReturn(Optional.of(Role.builder().id(1L).name("LEARNER").build()));
        when(moderation.scanText(anyString())).thenReturn(ModerationResult.builder().verdict(ModerationVerdict.SAFE).build());
        when(passwords.encode("secret123")).thenReturn("encoded");
        when(users.save(any())).thenAnswer(inv -> { User saved = inv.getArgument(0); saved.setId(7L); return saved; });
        service.register(request);
        ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
        verify(users).save(savedUser.capture());
        assertThat(savedUser.getValue()).satisfies(saved -> {
            assertThat(saved.getEmail()).isEqualTo("user@example.com");
            assertThat(saved.getUsername()).isEqualTo("aki");
            assertThat(saved.getPasswordHash()).isEqualTo("encoded");
            assertThat(saved.getIsVerified()).isFalse();
            assertThat(saved.getDateOfBirth()).isEqualTo(LocalDate.of(2000, 1, 1));
        });
        ArgumentCaptor<String> otp = ArgumentCaptor.forClass(String.class);
        verify(email).sendVerificationEmail(eq("user@example.com"), eq("Aki Tanaka"), otp.capture());
        assertThat(otp.getValue()).matches("\\d{6}");
        ArgumentCaptor<AuthToken> savedToken = ArgumentCaptor.forClass(AuthToken.class);
        verify(tokens).save(savedToken.capture());
        assertThat(savedToken.getValue().getOtpHash()).isEqualTo(hash(otp.getValue()));
        assertThat(savedToken.getValue().getTokenType()).isEqualTo("VERIFY_EMAIL");
    }

    @Test
    void registerRejectsDuplicateEmailAndUsername() {
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        assertStatus(HttpStatus.CONFLICT, () -> service.register(register()));
        user.setIsVerified(false);
        assertCode(ErrorCode.PENDING_VERIFICATION, () -> service.register(register()));
        when(users.findByEmail("user@example.com")).thenReturn(Optional.empty());
        when(users.existsByUsername("aki")).thenReturn(true);
        assertStatus(HttpStatus.CONFLICT, () -> service.register(register()));
        verify(users, never()).save(any());
    }

    @Test
    void refreshRejectsMissingExpiredAndLockedTokens() {
        RefreshTokenRequest request = refreshRequest("raw-token");
        assertStatus(HttpStatus.UNAUTHORIZED, () -> service.refresh(request));
        AuthToken expired = AuthToken.builder().user(user).tokenType("REFRESH")
                .expiresAt(LocalDateTime.now().minusSeconds(1)).build();
        when(tokens.findByTokenHash(hash("raw-token"))).thenReturn(Optional.of(expired));
        assertStatus(HttpStatus.UNAUTHORIZED, () -> service.refresh(request));
        expired.setExpiresAt(LocalDateTime.now().plusHours(1));
        user.setLockedAt(LocalDateTime.now());
        assertCode(ErrorCode.ACCOUNT_LOCKED, () -> service.refresh(request));
        assertThat(expired.getUsedAt()).isNull();
    }

    @Test
    void refreshRotatesTokenAndPreservesDeviceMetadata() {
        AuthToken old = AuthToken.builder().user(user).tokenType("REFRESH")
                .expiresAt(LocalDateTime.now().plusHours(1)).ipAddress("192.0.2.1").deviceInfo("Chrome").build();
        when(tokens.findByTokenHash(hash("raw-token"))).thenReturn(Optional.of(old));
        LoginResponse result = service.refresh(refreshRequest(" raw-token "));
        assertThat(old.getUsedAt()).isNotNull();
        assertThat(old.getRevokedAt()).isNotNull();
        assertThat(result.getRefreshToken()).isNotEqualTo("raw-token");
        ArgumentCaptor<AuthToken> saved = ArgumentCaptor.forClass(AuthToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getIpAddress()).isEqualTo("192.0.2.1");
        assertThat(saved.getValue().getDeviceInfo()).isEqualTo("Chrome");
    }

    @Test
    void resendRespectsCooldownAndHourlyCap() {
        user.setIsVerified(false);
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        ResendVerificationRequest request = new ResendVerificationRequest();
        request.setEmail(" USER@example.com ");
        when(tokens.findFirstByUser_EmailAndTokenTypeOrderByCreatedAtDesc("user@example.com", "VERIFY_EMAIL"))
                .thenReturn(Optional.of(AuthToken.builder().createdAt(LocalDateTime.now()).build()));
        assertCode(ErrorCode.TOO_MANY_REQUESTS, () -> service.resendVerification(request));
        reset(tokens);
        when(tokens.countByUser_IdAndTokenTypeAndCreatedAtAfter(eq(7L), eq("VERIFY_EMAIL"), any())).thenReturn(6L);
        assertCode(ErrorCode.TOO_MANY_REQUESTS, () -> service.resendVerification(request));
        verify(email, never()).sendVerificationEmail(anyString(), any(), anyString());
    }

    @Test
    void verificationConsumesCodeMarksAccountVerifiedAndIssuesTokens() {
        user.setIsVerified(false);
        AuthToken token = AuthToken.builder().user(user).tokenType("VERIFY_EMAIL")
                .expiresAt(LocalDateTime.now().plusMinutes(5)).build();
        when(tokens.findByTokenTypeAndTokenHash("VERIFY_EMAIL", hash("raw-token"))).thenReturn(Optional.of(token));
        VerifyEmailRequest request = new VerifyEmailRequest();
        request.setToken("raw-token");
        LoginResponse response = service.verifyEmail(request);
        assertThat(user.getIsVerified()).isTrue();
        assertThat(token.getUsedAt()).isNotNull();
        assertThat(response.getRefreshToken()).isNotBlank();
        verify(users).save(user);
        verify(tokens).save(token);
    }

    @Test
    void verificationRejectsExpiredCodeWithoutChangingAccount() {
        user.setIsVerified(false);
        AuthToken token = AuthToken.builder().user(user).tokenType("VERIFY_EMAIL")
                .expiresAt(LocalDateTime.now().minusSeconds(1)).build();
        when(tokens.findByTokenTypeAndTokenHash("VERIFY_EMAIL", hash("raw-token"))).thenReturn(Optional.of(token));
        VerifyEmailRequest request = new VerifyEmailRequest();
        request.setToken("raw-token");
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.verifyEmail(request));
        assertThat(user.getIsVerified()).isFalse();
        verify(users, never()).save(any());
    }

    @Test
    void loginFromNewDevicePublishesSecurityAlert() {
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwords.matches("secret", "stored-hash")).thenReturn(true);
        when(tokens.findTop20ByUser_IdAndTokenTypeOrderByCreatedAtDesc(7L, "REFRESH"))
                .thenReturn(List.of(AuthToken.builder().ipAddress("192.0.2.1").deviceInfo("Firefox/120 Windows").build()));
        service.login(login(), "192.0.2.2", "Chrome/120 Windows");
        verify(notifications).notifyUser(eq(7L), eq("SECURITY"), anyString(), anyString(),
                eq("/profile/security/login-alerts"), startsWith("NEW_LOGIN_"));
    }

    @Test
    void logoutRevokesStoredRefreshToken() {
        AuthToken token = AuthToken.builder().build();
        when(tokens.findByTokenHash(hash("raw-token"))).thenReturn(Optional.of(token));
        service.logout(" raw-token ");
        assertThat(token.getRevokedAt()).isNotNull();
        verify(tokens).save(token);
    }

    private static RegisterRequest register() {
        RegisterRequest request = new RegisterRequest();
        request.setEmail(" USER@example.com ");
        request.setUsername(" aki ");
        request.setPassword("secret123");
        request.setFullName("Aki Tanaka");
        request.setDateOfBirth(LocalDate.of(2000, 1, 1));
        return request;
    }

    private static LoginRequest login() {
        LoginRequest request = new LoginRequest();
        request.setEmail(" USER@example.com ");
        request.setPassword("secret");
        return request;
    }

    private static RefreshTokenRequest refreshRequest(String token) {
        RefreshTokenRequest request = new RefreshTokenRequest();
        request.setRefreshToken(token);
        return request;
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private static void assertCode(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }

    private static void assertStatus(HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode()).isEqualTo(status));
    }
}
