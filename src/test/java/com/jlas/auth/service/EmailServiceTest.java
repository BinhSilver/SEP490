package com.jlas.auth.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailServiceTest {
    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final EmailService service = new EmailService(provider);

    {
        ReflectionTestUtils.setField(service, "from", "no-reply@jlas.test");
        ReflectionTestUtils.setField(service, "verificationTokenTtl", 600L);
    }

    private SimpleMailMessage sent() {
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        return message.getValue();
    }

    @Test void verificationMailContainsOtpAndTtlInMinutes() {
        when(provider.getIfAvailable()).thenReturn(sender);
        service.sendVerificationEmail("a@test.vn", " ", "123456");
        var message = sent();
        assertThat(message.getTo()).containsExactly("a@test.vn");
        assertThat(message.getFrom()).isEqualTo("no-reply@jlas.test");
        assertThat(message.getText()).contains("Learner", "123456", "10 phut");
    }

    @Test void emailChangeMailsNameTheAddressKind() {
        when(provider.getIfAvailable()).thenReturn(sender);
        service.sendEmailChangeOtp("new@test.vn", "Lan", "654321", true);
        assertThat(sent().getText()).contains("Lan", "email mới", "654321");
    }

    @Test void resetAndChangedNoticeUseTheirOwnSubjects() {
        when(provider.getIfAvailable()).thenReturn(sender);
        service.sendPasswordResetOtp("a@test.vn", null, "111111");
        service.sendEmailChangedNotice("old@test.vn", "Lan", "new@test.vn");
        var messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender, org.mockito.Mockito.times(2)).send(messages.capture());
        assertThat(messages.getAllValues().get(0).getSubject()).contains("dat lai mat khau");
        assertThat(messages.getAllValues().get(1).getText()).contains("new@test.vn");
    }

    @Test void missingOrFailingMailSenderNeverThrows() {
        when(provider.getIfAvailable()).thenReturn(null);
        assertThatCode(() -> service.sendVerificationEmail("a@test.vn", "A", "1")).doesNotThrowAnyException();
        assertThatCode(() -> service.sendPasswordResetOtp("a@test.vn", "A", "1")).doesNotThrowAnyException();

        when(provider.getIfAvailable()).thenReturn(sender);
        doThrow(new MailSendException("smtp down")).when(sender).send(any(SimpleMailMessage.class));
        assertThatCode(() -> service.sendVerificationEmail("a@test.vn", "A", "1")).doesNotThrowAnyException();
        assertThatCode(() -> service.sendEmailChangedNotice("a@test.vn", "A", "b@test.vn")).doesNotThrowAnyException();
    }
}
