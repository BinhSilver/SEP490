package com.jlas.moderation.service;

import com.jlas.admin.enums.SystemConfigKey;
import com.jlas.admin.service.SystemConfigService;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.moderation.dto.ModerationTargetSnapshot;
import com.jlas.moderation.entity.ReviewCase;
import com.jlas.moderation.repository.ReviewCaseRepository;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ModerationAdminServiceTest {
    @Mock ReviewCaseRepository reviewCases;
    @Mock UserRepository users;
    @Mock UserCreditService credits;
    @Mock ModerationTargetHandler handler;
    @Mock ModerationAuditService audit;
    @Mock ContentModerationService scanner;
    @Mock ModerationNotifier notifier;
    @Mock SystemConfigService config;
    ModerationAdminService service;
    User owner = User.builder().id(7L).build();

    @BeforeEach void setUp() {
        service = new ModerationAdminService(reviewCases, users, credits, List.of(handler), audit, scanner, notifier, config);
        when(handler.supports(any())).thenAnswer(inv -> !"UNKNOWN".equals(inv.getArgument(0)));
        when(users.findById(9L)).thenReturn(Optional.of(User.builder().id(9L).build()));
        when(config.intValue(SystemConfigKey.MODERATION_WORD_CONTRIBUTION_DAILY_PAID)).thenReturn(3);
    }

    private ReviewCase open(long id, String targetType) {
        var item = ReviewCase.builder().id(id).caseType("CONTENT_REVIEW").status("OPEN").targetType(targetType)
                .targetId(50L).ownerUser(owner).build();
        when(reviewCases.findForDecisionUpdate(id)).thenReturn(Optional.of(item));
        return item;
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void queuesSplitContentFromDictionaryContributions() {
        when(reviewCases.findOpenModerationQueue()).thenReturn(List.of(
                ReviewCase.builder().id(1L).targetType("COMMENT").targetId(1L).build(),
                ReviewCase.builder().id(2L).targetType("WORD_CONTRIBUTION").targetId(2L).build()));
        when(handler.snapshot(any(), any())).thenReturn(new ModerationTargetSnapshot("preview", "/x"));
        assertThat(service.listContentQueue()).extracting(i -> i.id()).containsExactly(1L);
        assertThat(service.listDictionaryContributions()).extracting(i -> i.id()).containsExactly(2L);
    }

    @Test void resolveRejectsWrongCaseHandledItemUnsupportedTypeAndBlankNote() {
        when(reviewCases.findForDecisionUpdate(1L)).thenReturn(Optional.of(
                ReviewCase.builder().id(1L).caseType("APPEAL").status("OPEN").build()));
        when(reviewCases.findForDecisionUpdate(2L)).thenReturn(Optional.of(
                ReviewCase.builder().id(2L).caseType("CONTENT_REVIEW").status("APPROVED").build()));
        open(3L, "UNKNOWN");
        open(4L, "COMMENT");
        assertCode(ErrorCode.BAD_REQUEST, () -> service.resolve(1L, 9L, true, "ok"));
        assertCode(ErrorCode.CONFLICT, () -> service.resolve(2L, 9L, true, "ok"));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.resolve(3L, 9L, true, "ok"));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.resolve(4L, 9L, true, ""));
        assertCode(ErrorCode.NOT_FOUND, () -> service.resolve(99L, 9L, true, "ok"));
        verify(handler, never()).resolve(any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());
    }

    @Test void rejectingContentBlocksItAndNotifiesOwnerWithTargetLink() {
        var item = open(4L, "COMMENT");
        when(handler.snapshot("COMMENT", 50L)).thenReturn(new ModerationTargetSnapshot("text", "/community/1"));
        var result = service.resolve(4L, 9L, false, "Ngôn từ xúc phạm");
        assertThat(result.status()).isEqualTo("REJECTED");
        assertThat(item.getResolutionType()).isEqualTo("BLOCK");
        verify(handler).resolve("COMMENT", 50L, false, "Ngôn từ xúc phạm");
        verify(notifier).queueDecision(7L, "COMMENT", 50L, false, "Ngôn từ xúc phạm", "/community/1", 4L);
        verify(credits, never()).earn(any(), anyInt(), any(), any(), any(), any());
    }

    @Test void avatarDecisionLinksToProfile() {
        open(5L, "USER_AVATAR");
        when(handler.snapshot("USER_AVATAR", 50L)).thenReturn(new ModerationTargetSnapshot(null, "/admin"));
        service.resolve(5L, 9L, true, "Ảnh hợp lệ");
        verify(notifier).queueDecision(7L, "USER_AVATAR", 50L, true, "Ảnh hợp lệ", "/profile", 5L);
    }

    @Test void approvedContributionPaysRewardUntilDailyCap() {
        open(6L, "WORD_CONTRIBUTION");
        when(handler.snapshot("WORD_CONTRIBUTION", 50L)).thenReturn(new ModerationTargetSnapshot("推し 【おし】 idol", null));
        when(credits.countEarnedToday(7L, CreditReason.WORD_CONTRIBUTION_REWARD)).thenReturn(2L);
        var paid = service.resolve(6L, 9L, true, "Từ hợp lệ");
        assertThat(paid.creditReward()).isEqualTo(10);
        assertThat(paid.creditedToUserId()).isEqualTo(7L);
        verify(credits).earn(7L, 10, CreditReason.WORD_CONTRIBUTION_REWARD, "WORD_CONTRIBUTION", 50L,
                "Đóng góp từ vựng đã được duyệt");
        verify(notifier).contributionDecision(7L, "推し", true, 10, "Từ hợp lệ", 6L);

        open(7L, "WORD_CONTRIBUTION");
        when(credits.countEarnedToday(7L, CreditReason.WORD_CONTRIBUTION_REWARD)).thenReturn(3L);
        var unpaid = service.resolve(7L, 9L, true, "Từ hợp lệ");
        assertThat(unpaid.creditReward()).isZero();
        assertThat(unpaid.creditedToUserId()).isNull();
        verify(notifier).contributionDecision(7L, "推し", true, 0, "Từ hợp lệ", 7L);
    }

    @Test void rejectedContributionEarnsNothing() {
        open(8L, "WORD_CONTRIBUTION");
        when(handler.snapshot("WORD_CONTRIBUTION", 50L)).thenReturn(new ModerationTargetSnapshot("語", null));
        var result = service.resolve(8L, 9L, false, "Trùng từ có sẵn");
        assertThat(result.creditReward()).isNull();
        verify(credits, never()).earn(anyLong(), anyInt(), any(), any(), any(), any());
        verify(audit).record(eq(9L), any());
    }

    @Test void wordKeepsHeadwordBeforeReadingBracket() {
        assertThat(ModerationAdminService.word("推し 【おし】 idol")).isEqualTo("推し");
        assertThat(ModerationAdminService.word(" 語 ")).isEqualTo("語");
        assertThat(ModerationAdminService.word("【x】")).isEqualTo("【x】");
        assertThat(ModerationAdminService.word(null)).isNull();
    }
}
