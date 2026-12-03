package com.jlas.auth.service;

import com.jlas.auth.dto.*;
import com.jlas.auth.entity.AuthToken;
import com.jlas.auth.entity.User;
import com.jlas.auth.mapper.UserMapper;
import com.jlas.auth.repository.AuthTokenRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountSecurityServiceTest {
    @Mock JdbcTemplate jdbc;
    @Mock UserRepository users;
    @Mock AuthTokenRepository tokens;
    @Mock PasswordEncoder passwords;
    @Mock GoogleTokenService google;
    @Mock EmailService email;
    @Mock UserMapper mapper;
    @Mock PasswordResetService reset;
    @Mock PlatformTransactionManager transactions;
    AccountSecurityService service;
    User user;

    @BeforeEach
    void setUp() {
        service = new AccountSecurityService(jdbc, users, tokens, passwords, google, email, mapper, reset, transactions);
        user = User.builder().id(7L).email("old@example.com").fullName("Aki").passwordHash("hash").build();
    }

    @Test
    void emailChangeRejectsSameDuplicateAndWrongPassword() {
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(user));
        RequestEmailChangeRequest request = emailChange(" OLD@example.com ", "secret");
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.requestEmailChange(7L, request));
        request.setNewEmail("new@example.com");
        when(users.existsByEmail("new@example.com")).thenReturn(true);
        assertStatus(HttpStatus.CONFLICT, () -> service.requestEmailChange(7L, request));
        when(users.existsByEmail("new@example.com")).thenReturn(false);
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.requestEmailChange(7L, request));
        verifyNoInteractions(email);
    }

    @Test
    void emailChangeEnforcesHourlyAndCooldownLimits() {
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(user));
        when(passwords.matches("secret", "hash")).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(7L), any(LocalDateTime.class)))
                .thenReturn(5, 0, 1);
        RequestEmailChangeRequest request = emailChange("new@example.com", "secret");
        assertStatus(HttpStatus.TOO_MANY_REQUESTS, () -> service.requestEmailChange(7L, request));
        assertStatus(HttpStatus.TOO_MANY_REQUESTS, () -> service.requestEmailChange(7L, request));
        verify(jdbc, never()).update(startsWith("INSERT"), any(Object[].class));
    }

    @Test
    void emailChangeIssuesSeparateCodesToBothAddresses() {
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(user));
        when(passwords.matches("secret", "hash")).thenReturn(true);
        service.requestEmailChange(7L, emailChange(" NEW@example.com ", "secret"));
        verify(jdbc).update(startsWith("UPDATE email_change_requests SET revoked_at"), any(LocalDateTime.class), eq(7L));
        verify(jdbc).update(startsWith("INSERT INTO email_change_requests"), eq(7L), eq("new@example.com"),
                matches("[a-f0-9]{64}"), matches("[a-f0-9]{64}"), any(LocalDateTime.class));
        verify(email).sendEmailChangeOtp(eq("old@example.com"), eq("Aki"), matches("\\d{6}"), eq(false));
        verify(email).sendEmailChangeOtp(eq("new@example.com"), eq("Aki"), matches("\\d{6}"), eq(true));
    }

    @Test
    void confirmWithoutActiveChallengeReturnsBadRequest() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(user));
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(7L))).thenReturn(List.of());
        assertCode(ErrorCode.BAD_REQUEST, () -> service.confirmEmailChange(7L, confirm()));
        verify(users, never()).save(any());
    }

    @Test
    void wrongEmailChangeOtpIncrementsAttemptBeforeReturningError() throws Exception {
        challenge("123456", "654321");
        ConfirmEmailChangeRequest request = confirm();
        request.setNewEmailOtp("000000");
        assertCode(ErrorCode.BAD_REQUEST, () -> service.confirmEmailChange(7L, request));
        verify(jdbc).update(startsWith("UPDATE email_change_requests SET attempt_count"), eq(42L));
        verify(users, never()).save(any());
    }

    @Test
    void confirmedEmailChangeUpdatesAccountAndRevokesRefreshSessions() throws Exception {
        challenge("123456", "654321");
        service.confirmEmailChange(7L, confirm());
        assertThat(user.getEmail()).isEqualTo("new@example.com");
        assertThat(user.getIsVerified()).isTrue();
        verify(users).save(user);
        verify(tokens).deleteByUser_IdAndTokenType(7L, "REFRESH");
        verify(jdbc).update(startsWith("UPDATE email_change_requests SET confirmed_at"), any(LocalDateTime.class), eq(42L));
        verify(email).sendEmailChangedNotice("old@example.com", "Aki", "new@example.com");
        verify(email).sendEmailChangedNotice("new@example.com", "Aki", "new@example.com");
    }

    @Test
    void googleLinkRequiresMatchingEmailAndRejectsOtherOwner() {
        when(users.findById(7L)).thenReturn(Optional.of(user));
        GoogleLoginRequest request = new GoogleLoginRequest();
        request.setIdToken("id-token");
        when(google.verify("id-token")).thenReturn(new GoogleTokenService.GoogleUserInfo("google-id", "wrong@example.com", "Aki", null));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.linkGoogle(7L, request));
        when(google.verify("id-token")).thenReturn(new GoogleTokenService.GoogleUserInfo("google-id", "old@example.com", "Aki", null));
        when(users.findByGoogleId("google-id")).thenReturn(Optional.of(User.builder().id(8L).build()));
        assertStatus(HttpStatus.CONFLICT, () -> service.linkGoogle(7L, request));
        verify(users, never()).save(any());
    }

    @Test
    void googleLinkAddsMissingProfileDetails() {
        user.setFullName(null);
        when(users.findById(7L)).thenReturn(Optional.of(user));
        GoogleLoginRequest request = new GoogleLoginRequest();
        request.setIdToken("id-token");
        when(google.verify("id-token")).thenReturn(new GoogleTokenService.GoogleUserInfo("google-id", "old@example.com", " Aki ", " avatar "));
        when(users.save(user)).thenReturn(user);
        service.linkGoogle(7L, request);
        assertThat(user.getGoogleId()).isEqualTo("google-id");
        assertThat(user.getFullName()).isEqualTo("Aki");
        assertThat(user.getAvatarUrl()).isEqualTo("avatar");
    }

    @Test
    void passwordSetupAndUnlinkRequireSafeAlternateCredential() {
        when(users.findById(7L)).thenReturn(Optional.of(user));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.sendPasswordSetupCode(7L));
        user.setPasswordHash(null);
        assertStatus(HttpStatus.BAD_REQUEST, () -> { user.setGoogleId("google-id"); service.unlinkGoogle(7L); });
        assertThat(service.sendPasswordSetupCode(7L)).isEqualTo("old@example.com");
        verify(reset).issue("old@example.com");
        user.setPasswordHash("hash");
        when(users.save(user)).thenReturn(user);
        service.unlinkGoogle(7L);
        assertThat(user.getGoogleId()).isNull();
        assertThat(user.getLoginType()).isEqualTo("LOCAL");
    }

    @Test
    void loginHistoryHidesLoopbackAndReportsActiveOnlyUntilExpiry() {
        AuthToken current = AuthToken.builder().deviceInfo("Chrome/120 Windows").ipAddress("127.0.0.1")
                .createdAt(LocalDateTime.now().minusHours(1)).expiresAt(LocalDateTime.now().plusHours(1)).build();
        AuthToken expired = AuthToken.builder().deviceInfo("Firefox/120 Android").ipAddress("192.0.2.1")
                .createdAt(LocalDateTime.now().minusDays(2)).expiresAt(LocalDateTime.now().minusHours(1)).build();
        when(tokens.findTop20ByUser_IdAndTokenTypeOrderByCreatedAtDesc(7L, "REFRESH"))
                .thenReturn(List.of(current, expired));
        var history = service.loginHistory(7L);
        assertThat(history).hasSize(2);
        assertThat(history.get(0).ipAddress()).isNull();
        assertThat(history.get(0).active()).isTrue();
        assertThat(history.get(1).ipAddress()).isEqualTo("192.0.2.1");
        assertThat(history.get(1).active()).isFalse();
    }

    private static RequestEmailChangeRequest emailChange(String address, String password) {
        RequestEmailChangeRequest request = new RequestEmailChangeRequest();
        request.setNewEmail(address);
        request.setCurrentPassword(password);
        return request;
    }

    @SuppressWarnings("unchecked")
    private void challenge(String oldOtp, String newOtp) throws Exception {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(user));
        ResultSet result = mock(ResultSet.class);
        when(result.getLong("id")).thenReturn(42L);
        when(result.getString("new_email")).thenReturn("new@example.com");
        when(result.getString("old_otp_hash")).thenReturn(hash(oldOtp));
        when(result.getString("new_otp_hash")).thenReturn(hash(newOtp));
        when(result.getTimestamp("expires_at")).thenReturn(Timestamp.valueOf(LocalDateTime.now().plusMinutes(5)));
        doAnswer(inv -> List.of(((RowMapper<?>) inv.getArgument(1)).mapRow(result, 0)))
                .when(jdbc).query(anyString(), any(RowMapper.class), eq(7L));
    }

    private static String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private static ConfirmEmailChangeRequest confirm() {
        ConfirmEmailChangeRequest request = new ConfirmEmailChangeRequest();
        request.setOldEmailOtp("123456");
        request.setNewEmailOtp("654321");
        return request;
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
