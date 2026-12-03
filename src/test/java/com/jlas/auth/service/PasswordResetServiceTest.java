package com.jlas.auth.service;

import com.jlas.auth.dto.ResetPasswordRequest;
import com.jlas.auth.entity.AuthToken;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.AuthTokenRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {
    @Mock UserRepository users;
    @Mock AuthTokenRepository tokens;
    @Mock PasswordEncoder passwords;
    @Mock EmailService email;
    @Mock PlatformTransactionManager transactionManager;
    PasswordResetService service;
    User user;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new PasswordResetService(users, tokens, passwords, email, transactionManager);
        user = User.builder().id(7L).email("user@example.com").fullName("Learner").passwordHash("old-hash").build();
    }

    @Test
    void unknownEmailDoesNotDiscloseAccountOrSendMail() {
        service.issue(" UNKNOWN@EXAMPLE.COM ");
        verify(users).findForAuthentication("unknown@example.com");
        verifyNoInteractions(tokens, email);
    }

    @Test
    void issueRevokesPriorCodeAndSendsSixDigitOtpWhoseHashIsStored() {
        when(users.findForAuthentication("user@example.com")).thenReturn(Optional.of(user));
        AuthToken previous = AuthToken.builder().build();
        when(tokens.findByUser_IdAndTokenTypeAndUsedAtIsNullAndRevokedAtIsNull(7L, "RESET_PASSWORD"))
                .thenReturn(List.of(previous));
        service.issue(" USER@example.com ");
        assertThat(previous.getRevokedAt()).isNotNull();
        ArgumentCaptor<AuthToken> saved = ArgumentCaptor.forClass(AuthToken.class);
        verify(tokens).save(saved.capture());
        AuthToken token = saved.getValue();
        assertThat(token.getUser()).isSameAs(user);
        assertThat(token.getTokenType()).isEqualTo("RESET_PASSWORD");
        assertThat(token.getTokenHash()).hasSize(64);
        assertThat(token.getExpiresAt()).isBetween(LocalDateTime.now().plusMinutes(14), LocalDateTime.now().plusMinutes(16));
        ArgumentCaptor<String> otp = ArgumentCaptor.forClass(String.class);
        verify(email).sendPasswordResetOtp(eq("user@example.com"), eq("Learner"), otp.capture());
        assertThat(otp.getValue()).matches("\\d{6}");
        assertThat(token.getOtpHash()).isEqualTo(hash(otp.getValue()));
    }

    @Test
    void recentCodeAndHourlyCapSuppressNewIssue() {
        when(users.findForAuthentication("user@example.com")).thenReturn(Optional.of(user));
        when(tokens.findFirstByUser_EmailAndTokenTypeOrderByCreatedAtDesc("user@example.com", "RESET_PASSWORD"))
                .thenReturn(Optional.of(AuthToken.builder().createdAt(LocalDateTime.now().minusSeconds(30)).build()));
        service.issue("user@example.com");
        verify(tokens, never()).save(any());

        reset(tokens);
        when(tokens.countByUser_IdAndTokenTypeAndCreatedAtAfter(eq(7L), eq("RESET_PASSWORD"), any())).thenReturn(3L);
        service.issue("user@example.com");
        verify(tokens, never()).save(any());
        verifyNoInteractions(email);
    }

    @Test
    void invalidAndExpiredCodesAreRejectedWithoutIncrement() {
        when(users.findForAuthentication("user@example.com")).thenReturn(Optional.of(user));
        AuthToken expired = validToken("123456");
        expired.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        when(tokens.findFirstByUser_EmailAndTokenTypeOrderByCreatedAtDesc("user@example.com", "RESET_PASSWORD"))
                .thenReturn(Optional.of(expired));
        assertBadRequest(() -> service.verify("user@example.com", "123456"));
        verify(tokens, never()).save(any());
    }

    @Test
    void wrongOtpIsPersistedAndFifthAttemptRevokesCode() {
        AuthToken token = tokenForLookup("123456");
        token.setAttemptCount(4);
        assertBadRequest(() -> service.verify("user@example.com", "654321"));
        assertThat(token.getAttemptCount()).isEqualTo(5);
        assertThat(token.getRevokedAt()).isNotNull();
        verify(tokens).save(token);
    }

    @Test
    void correctOtpVerifiesWithoutConsumingIt() {
        AuthToken token = tokenForLookup("123456");
        service.verify(" USER@example.com ", "123456");
        assertThat(token.getUsedAt()).isNull();
        verify(tokens, never()).save(any());
    }

    @Test
    void resetChangesPasswordConsumesOtpAndRevokesRefreshSessions() {
        AuthToken token = tokenForLookup("123456");
        when(passwords.matches("new-password", "old-hash")).thenReturn(false);
        when(passwords.encode("new-password")).thenReturn("new-hash");
        service.reset(request("new-password"));
        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(token.getUsedAt()).isNotNull();
        verify(users).save(user);
        verify(tokens).save(token);
        verify(tokens).deleteByUser_IdAndTokenType(7L, "REFRESH");
    }

    @Test
    void resetRejectsReuseOfCurrentPasswordWithoutConsumingOtp() {
        AuthToken token = tokenForLookup("123456");
        when(passwords.matches("same-password", "old-hash")).thenReturn(true);
        assertBadRequest(() -> service.reset(request("same-password")));
        assertThat(token.getUsedAt()).isNull();
        verify(users, never()).save(any());
        verify(tokens, never()).deleteByUser_IdAndTokenType(anyLong(), anyString());
    }

    @Test
    void setupOnlyAllowsPasswordlessAccountAndPreservesRefreshSessions() {
        AuthToken token = tokenForLookup("123456");
        assertBadRequest(() -> service.setUp("user@example.com", "123456", "new-password"));
        assertThat(token.getUsedAt()).isNull();
        user.setPasswordHash(null);
        when(passwords.encode("new-password")).thenReturn("new-hash");
        service.setUp("user@example.com", "123456", "new-password");
        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(token.getUsedAt()).isNotNull();
        verify(tokens, never()).deleteByUser_IdAndTokenType(anyLong(), anyString());
    }

    private AuthToken tokenForLookup(String otp) {
        when(users.findForAuthentication("user@example.com")).thenReturn(Optional.of(user));
        AuthToken token = validToken(otp);
        when(tokens.findFirstByUser_EmailAndTokenTypeOrderByCreatedAtDesc("user@example.com", "RESET_PASSWORD"))
                .thenReturn(Optional.of(token));
        return token;
    }

    private AuthToken validToken(String otp) {
        return AuthToken.builder().user(user).otpHash(hash(otp)).expiresAt(LocalDateTime.now().plusMinutes(5)).build();
    }

    private static ResetPasswordRequest request(String password) {
        ResetPasswordRequest request = new ResetPasswordRequest();
        request.setEmail("user@example.com");
        request.setOtp("123456");
        request.setPassword(password);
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

    private static void assertBadRequest(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }
}
