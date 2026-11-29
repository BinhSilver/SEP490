package com.jlas.auth.service;

import com.jlas.auth.dto.LoginRequest;
import com.jlas.auth.entity.AuthToken;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.AuthTokenRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.service.impl.AuthServiceImpl;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AuthGitRetestTest {
    private static final String EMAIL = "learner@example.test";

    @Test
    @DisplayName("FE-03 TC-06: five failed logins block the next request across IPs")
    void fiveFailedLoginsBlockTheNextRequestAcrossIps() {
        var users = mock(UserRepository.class);
        var passwords = mock(PasswordEncoder.class);
        var user = User.builder().email(EMAIL).passwordHash("stored hash").isVerified(true).build();
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwords.matches("correct fixture password", "stored hash")).thenReturn(true);
        var login = new AuthServiceImpl(users, null, null, passwords, null, null, null, null,
                new LoginAttemptThrottle(new AuthRequestThrottle()), null, null, null, null);

        for (int attempt = 1; attempt <= 5; attempt++) {
            var error = assertThrows(ResponseStatusException.class, () -> login.login(
                    loginRequest(" Learner@example.test ", "wrong fixture password"), "192.0.2.1"));
            assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        }

        var blocked = assertThrows(ApiException.class, () -> login.login(
                loginRequest(EMAIL, "correct fixture password"), "198.51.100.2"));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, blocked.getErrorCode());
        assertTrue(blocked.getMessage().matches(".*sau [1-9]\\d* giây\\."));
        verify(passwords, times(5)).matches("wrong fixture password", "stored hash");
        verify(passwords, never()).matches("correct fixture password", "stored hash");

        var otherAccount = assertThrows(ResponseStatusException.class, () -> login.login(
                loginRequest("other@example.test", "wrong fixture password"), "192.0.2.1"));
        assertEquals(HttpStatus.UNAUTHORIZED, otherAccount.getStatusCode());
    }

    @Test
    @DisplayName("FE-05 TC-04: wrong reset OTP commits each attempt and revokes the fifth")
    void wrongResetOtpCommitsEachAttemptAndRevokesTheFifth() throws Exception {
        var users = mock(UserRepository.class);
        var tokens = mock(AuthTokenRepository.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var service = new PasswordResetService(users, tokens, null, null, transactionManager);
        var user = User.builder().id(7L).email(EMAIL).build();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest("123456".getBytes(StandardCharsets.UTF_8));
        var token = AuthToken.builder().user(user).tokenType("RESET_PASSWORD")
                .otpHash(HexFormat.of().formatHex(digest)).expiresAt(LocalDateTime.now().plusHours(1)).build();
        when(users.findForAuthentication(EMAIL)).thenReturn(Optional.of(user));
        when(tokens.findFirstByUser_EmailAndTokenTypeOrderByCreatedAtDesc(EMAIL, "RESET_PASSWORD"))
                .thenReturn(Optional.of(token));

        var ordered = inOrder(tokens, transactionManager);
        for (int attempt = 1; attempt <= 5; attempt++) {
            var failure = assertThrows(ApiException.class, () -> service.verify(EMAIL, "000000"));
            assertEquals(ErrorCode.BAD_REQUEST, failure.getErrorCode());
            assertEquals("Mã OTP không đúng, đã hết hạn hoặc bị khóa. Vui lòng yêu cầu mã mới.", failure.getMessage());
            assertEquals(attempt, token.getAttemptCount());
            assertEquals(attempt == 5, token.getRevokedAt() != null);
            ordered.verify(tokens).save(token);
            ordered.verify(transactionManager).commit(any(TransactionStatus.class));
        }

        assertThrows(ApiException.class, () -> service.verify(EMAIL, "123456"));
        assertNull(token.getUsedAt());
        verify(tokens, times(5)).save(token);
        verify(transactionManager, never()).rollback(any());
        var definitions = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager, times(6)).getTransaction(definitions.capture());
        assertTrue(definitions.getAllValues().stream()
                .allMatch(definition -> definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
    }

    private static LoginRequest loginRequest(String email, String password) {
        var request = new LoginRequest();
        request.setEmail(email);
        request.setPassword(password);
        return request;
    }
}
