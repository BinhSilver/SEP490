package com.jlas.moderation.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.moderation.dto.ModerationTargetSnapshot;
import com.jlas.moderation.entity.ModerationAuditLog;
import com.jlas.moderation.entity.ReviewCase;
import com.jlas.moderation.entity.UserSanction;
import com.jlas.moderation.repository.ReviewCaseRepository;
import com.jlas.moderation.repository.UserSanctionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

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
class DecisionRevisionServiceTest {
    @Mock ModerationAuditService audit;
    @Mock ReviewCaseRepository reviewCases;
    @Mock UserRepository users;
    @Mock ModerationTargetHandler handler;
    @Mock UserCreditService credits;
    @Mock UserSanctionRepository sanctions;
    @Mock UserSanctionService sanctionService;
    @Mock ModerationNotifier notifier;
    DecisionRevisionService service;
    User owner = User.builder().id(7L).build();

    @BeforeEach void setUp() {
        service = new DecisionRevisionService(audit, reviewCases, users, List.of(handler), credits, sanctions,
                sanctionService, notifier);
        when(audit.requireRevisable(1L, 9L, false)).thenReturn(ModerationAuditLog.builder().id(1L).caseId(5L).build());
        when(users.findById(9L)).thenReturn(Optional.of(User.builder().id(9L).build()));
        when(audit.record(eq(9L), any())).thenReturn(100L);
        when(handler.supports(any())).thenAnswer(inv -> !"UNKNOWN".equals(inv.getArgument(0)));
        when(handler.snapshot(any(), any())).thenReturn(new ModerationTargetSnapshot("推し 【おし】", "/x"));
    }

    private ReviewCase item(String caseType, String status, String targetType) {
        var item = ReviewCase.builder().id(5L).caseType(caseType).status(status).targetType(targetType).targetId(50L)
                .ownerUser(owner).requesterUser(owner).build();
        when(reviewCases.findForDecisionUpdate(5L)).thenReturn(Optional.of(item));
        return item;
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void onlyDecidedCasesCanBeRevised() {
        item("CONTENT_REVIEW", "OPEN", "COMMENT");
        assertCode(ErrorCode.CONFLICT, () -> service.revise(1L, 9L, false, "x"));
        item("OTHER", "APPROVED", "COMMENT");
        assertCode(ErrorCode.BAD_REQUEST, () -> service.revise(1L, 9L, false, "x"));
        item("CONTENT_REVIEW", "APPROVED", "UNKNOWN");
        assertCode(ErrorCode.BAD_REQUEST, () -> service.revise(1L, 9L, false, "x"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.revise(1L, 9L, false, " "));
    }

    @Test void rejectedContentFlipsToApprovedAndNotifiesWithTargetLink() {
        var item = item("CONTENT_REVIEW", "REJECTED", "COMMENT");
        var revision = service.revise(1L, 9L, false, "Không vi phạm");
        assertThat(revision).isEqualTo(new DecisionRevisionService.Revision(100L, 5L, "REJECTED", "APPROVED"));
        assertThat(item.getResolutionType()).isEqualTo("ALLOW");
        verify(handler).revise("COMMENT", 50L, true, "Không vi phạm");
        verify(notifier).queueRevised(7L, "COMMENT", true, "Không vi phạm", "/x", 100L);
        verify(credits, never()).settle(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any(), any(), any());
    }

    @Test void revisedContributionSettlesCreditToRewardOrZero() {
        item("CONTENT_REVIEW", "APPROVED", "WORD_CONTRIBUTION");
        when(credits.settle(eq(7L), eq(0), eq(CreditReason.WORD_CONTRIBUTION_REWARD), eq(CreditReason.WORD_CONTRIBUTION_REVOKED),
                eq("WORD_CONTRIBUTION"), eq(50L), eq(100L), anyString())).thenReturn(-10);
        assertThat(service.revise(1L, 9L, false, "Sai nghĩa").toState()).isEqualTo("REJECTED");
        verify(notifier).contributionRevised(7L, "推し", false, -10, "Sai nghĩa", 100L);
    }

    @Test void appealRevisionRevokesOrReinstatesSanction() {
        var sanction = UserSanction.builder().id(30L).endsAt(LocalDateTime.now().plusDays(3)).build();
        when(sanctions.findById(50L)).thenReturn(Optional.of(sanction));
        item("APPEAL", "REJECTED", "USER_SANCTION");
        service.revise(1L, 9L, false, "Chấp nhận");
        verify(sanctionService).revoke(30L, 9L, "Chấp nhận", 5L);

        item("APPEAL", "APPROVED", "USER_SANCTION");
        when(sanctionService.reinstate(30L, 9L, "Áp lại", 5L)).thenReturn(true);
        service.revise(1L, 9L, false, "Áp lại");
        verify(notifier).appealRevised(7L, 5L, false, true, sanction.getEndsAt(), "Áp lại", 100L);
    }
}
