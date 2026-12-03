package com.jlas.moderation.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.entity.ReviewCase;
import com.jlas.moderation.entity.UserSanction;
import com.jlas.moderation.repository.ReviewCaseRepository;
import com.jlas.moderation.repository.UserSanctionRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AppealServiceTest {
    private static final String REASON = "Tôi bị khoá nhầm vì bình luận không vi phạm";
    @Mock ReviewCaseRepository reviewCases;
    @Mock UserSanctionRepository sanctions;
    @Mock UserRepository users;
    @Mock UserSanctionService sanctionService;
    @Mock ModerationAuditService audit;
    @Mock ModerationNotifier notifier;
    @Mock AppealAttachmentStorage attachments;
    AppealService service;
    User requester;
    UserSanction sanction;

    @BeforeEach void setUp() {
        service = new AppealService(reviewCases, sanctions, users, sanctionService, audit, notifier, attachments);
        requester = User.builder().id(7L).build();
        sanction = UserSanction.builder().id(30L).sanctionType("BAN").build();
        when(users.findForProfileUpdate(7L)).thenReturn(Optional.of(requester));
        when(sanctionService.activeSanction(30L, 7L)).thenReturn(sanction);
        when(reviewCases.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void submitValidatesReasonLengthAndEvidenceUrl() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.submit(7L, 30L, "quá ngắn", null));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.submit(7L, 30L, "x".repeat(1001), null));
        for (String bad : new String[] {"ftp://x.vn/a", "javascript:alert(1)", "https://user:pw@x.vn", "not a url",
                "https://x.vn/" + "a".repeat(500)}) {
            assertCode(ErrorCode.BAD_REQUEST, () -> service.submit(7L, 30L, REASON, bad));
        }
        verify(reviewCases, never()).save(any());
    }

    @Test void onlyOneOpenAppealAtATime() {
        when(reviewCases.findFirstByCaseTypeAndRequesterUserIdAndStatusOrderByCreatedAtDesc("APPEAL", 7L, "OPEN"))
                .thenReturn(Optional.of(ReviewCase.builder().id(4L).build()));
        assertThatThrownBy(() -> service.submit(7L, 30L, REASON, null)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT);
            assertThat(e.getMessage()).contains("#4");
        });
    }

    @Test void submitSavesOpenAppealWithTrimmedReasonAndAttachment() {
        var file = new MockMultipartFile("file", "proof.png", "image/png", new byte[] {1});
        when(attachments.store(file)).thenReturn(new AppealAttachmentStorage.Stored("k1", "proof.png", "image/png", 1L));
        var view = service.submit(7L, 30L, "  " + REASON + "  ", " https://drive.test/proof ", file);
        var saved = ArgumentCaptor.forClass(ReviewCase.class);
        verify(reviewCases).save(saved.capture());
        assertThat(saved.getValue().getCaseType()).isEqualTo("APPEAL");
        assertThat(saved.getValue().getTargetId()).isEqualTo(30L);
        assertThat(saved.getValue().getReason()).isEqualTo(REASON);
        assertThat(saved.getValue().getEvidenceFileKey()).isEqualTo("k1");
        assertThat(view.sanctionType()).isEqualTo("BAN");
        assertThat(view.evidenceUrl()).isEqualTo("https://drive.test/proof");
        assertThat(view.evidenceFile().downloadUrl()).endsWith("/file");
    }

    @Test void resolveApproveRevokesActiveSanctionAndNotifies() {
        var appeal = ReviewCase.builder().id(5L).caseType("APPEAL").status("OPEN").targetId(30L).requesterUser(requester).build();
        when(reviewCases.findForDecisionUpdate(5L)).thenReturn(Optional.of(appeal));
        when(users.findById(9L)).thenReturn(Optional.of(User.builder().id(9L).build()));
        when(sanctions.findById(30L)).thenReturn(Optional.of(sanction));
        var view = service.resolve(5L, 9L, true, " Xác minh không vi phạm ");
        assertThat(view.status()).isEqualTo("APPROVED");
        assertThat(appeal.getResolutionType()).isEqualTo("REVOKE_SANCTION");
        verify(sanctionService).revoke(30L, 9L, "Xác minh không vi phạm", 5L);
        verify(notifier).appealResolved(7L, 5L, true, "Xác minh không vi phạm");
        verify(audit).record(eq(9L), any());
    }

    @Test void approvingAlreadyRevokedSanctionDoesNotRevokeAgainAndRejectKeepsIt() {
        sanction.setRevokedAt(LocalDateTime.now());
        var appeal = ReviewCase.builder().id(5L).caseType("APPEAL").status("OPEN").targetId(30L).requesterUser(requester).build();
        when(reviewCases.findForDecisionUpdate(5L)).thenReturn(Optional.of(appeal));
        when(users.findById(9L)).thenReturn(Optional.of(User.builder().id(9L).build()));
        when(sanctions.findById(30L)).thenReturn(Optional.of(sanction));
        service.resolve(5L, 9L, true, "Đã gỡ trước đó");
        verify(sanctionService, never()).revoke(anyLong(), anyLong(), anyString(), anyLong());

        var other = ReviewCase.builder().id(6L).caseType("APPEAL").status("OPEN").targetId(30L).requesterUser(requester).build();
        when(reviewCases.findForDecisionUpdate(6L)).thenReturn(Optional.of(other));
        assertThat(service.resolve(6L, 9L, false, "Vi phạm rõ ràng").status()).isEqualTo("REJECTED");
        assertThat(other.getResolutionType()).isEqualTo("KEEP_SANCTION");
    }

    @Test void resolveRejectsHandledCasesAndMissingNote() {
        when(reviewCases.findForDecisionUpdate(5L)).thenReturn(Optional.of(
                ReviewCase.builder().id(5L).caseType("APPEAL").status("APPROVED").build()));
        when(reviewCases.findForDecisionUpdate(6L)).thenReturn(Optional.of(
                ReviewCase.builder().id(6L).caseType("CONTENT_REVIEW").status("OPEN").build()));
        when(reviewCases.findForDecisionUpdate(7L)).thenReturn(Optional.of(
                ReviewCase.builder().id(7L).caseType("APPEAL").status("OPEN").build()));
        assertCode(ErrorCode.CONFLICT, () -> service.resolve(5L, 9L, true, "ok"));
        assertCode(ErrorCode.CONFLICT, () -> service.resolve(6L, 9L, true, "ok"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.resolve(7L, 9L, true, " "));
        assertCode(ErrorCode.NOT_FOUND, () -> service.resolve(99L, 9L, true, "ok"));
    }

    @Test void attachmentIsVisibleToRequesterAndReviewersOnly() {
        var appeal = ReviewCase.builder().id(5L).caseType("APPEAL").requesterUser(requester).build();
        appeal.setEvidenceFileKey("k1");
        when(reviewCases.findById(5L)).thenReturn(Optional.of(appeal));
        assertThat(service.attachment(5L, 7L, false)).isSameAs(appeal);
        assertThat(service.attachment(5L, 8L, true)).isSameAs(appeal);
        assertCode(ErrorCode.FORBIDDEN, () -> service.attachment(5L, 8L, false));
        when(reviewCases.findById(6L)).thenReturn(Optional.of(ReviewCase.builder().id(6L).caseType("APPEAL").build()));
        assertCode(ErrorCode.NOT_FOUND, () -> service.attachment(6L, 7L, false));
    }

    @Test void listNormalisesStatusFilter() {
        when(reviewCases.findAppeals("OPEN")).thenReturn(java.util.List.of());
        when(reviewCases.findAppeals(null)).thenReturn(java.util.List.of());
        service.list("open");
        service.list(" ");
        verify(reviewCases).findAppeals("OPEN");
        verify(reviewCases).findAppeals(null);
    }
}
