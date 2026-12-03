package com.jlas.dictionary.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.dto.ContributionRequest;
import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.repository.DictionaryCommentReportRepository;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import com.jlas.moderation.dto.ModerationResult;
import com.jlas.moderation.entity.ContentComment;
import com.jlas.moderation.model.ModerationReviewQueue;
import com.jlas.moderation.model.ModerationVerdict;
import com.jlas.moderation.repository.ContentCommentRepository;
import com.jlas.moderation.repository.ContentCommentVoteRepository;
import com.jlas.moderation.repository.ModerationReviewQueueRepository;
import com.jlas.moderation.service.ContentModerationPort;
import com.jlas.moderation.service.UserActionPolicyPort;
import java.util.List;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DictionaryContributionServiceTest {
    @Mock VocabularyEntryRepository vocabulary;
    @Mock KanjiRepository kanji;
    @Mock UserRepository users;
    @Mock ContentCommentRepository comments;
    @Mock ContentCommentVoteRepository votes;
    @Mock DictionaryCommentReportRepository reports;
    @Mock ModerationReviewQueueRepository reviewQueue;
    @Mock ContentModerationPort moderation;
    @Mock UserActionPolicyPort actionPolicy;
    DictionaryContributionService service;
    User author = User.builder().id(7L).fullName("Lan").username("lan").build();

    @BeforeEach void setUp() {
        service = new DictionaryContributionService(vocabulary, kanji, users, comments, votes, reports, reviewQueue,
                moderation, actionPolicy);
        when(vocabulary.existsById(5L)).thenReturn(true);
        when(users.findById(7L)).thenReturn(Optional.of(author));
        when(comments.save(any())).thenAnswer(inv -> {
            ContentComment c = inv.getArgument(0);
            c.setId(60L);
            return c;
        });
    }

    private static ContributionRequest request(String content) {
        var request = new ContributionRequest();
        request.setContent(content);
        return request;
    }

    private static ModerationResult verdict(ModerationVerdict verdict) {
        return ModerationResult.builder().verdict(verdict).summary("tóm tắt").build();
    }

    private ContentComment comment(long id, String type, boolean hidden) {
        var c = ContentComment.builder().id(id).targetType(type).targetId(5L).user(author).content("x").isHidden(hidden).build();
        when(comments.findById(id)).thenReturn(Optional.of(c));
        when(comments.findForUpdateById(id)).thenReturn(Optional.of(c));
        return c;
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void addRequiresLoginKnownTargetAndValidContent() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> service.addVocabulary(5L, request("ok"), null));
        when(vocabulary.existsById(6L)).thenReturn(false);
        assertCode(ErrorCode.NOT_FOUND, () -> service.addVocabulary(6L, request("ok"), 7L));
        when(kanji.findByCharacter("龘")).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.addKanji("龘", request("ok"), 7L));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.addVocabulary(5L, request(" "), 7L));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.addVocabulary(5L, request("x".repeat(2001)), 7L));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.addVocabulary(5L, null, 7L));
    }

    @Test void blockedContentIsLoggedAndRejected() {
        when(moderation.scanText("chửi bậy")).thenReturn(verdict(ModerationVerdict.BLOCKED));
        assertCode(ErrorCode.CONTENT_BLOCKED, () -> service.addVocabulary(5L, request(" chửi bậy "), 7L));
        verify(moderation).checkComment("7");
        verify(moderation).persistLog("DICTIONARY_COMMENT", 5L, 7L, "COMMENT", "chửi bậy", verdict(ModerationVerdict.BLOCKED));
        verify(comments, never()).save(any());
    }

    @Test void safeContentIsVisibleAndReviewContentIsHiddenAndQueued() {
        when(moderation.scanText("nghĩa khác")).thenReturn(verdict(ModerationVerdict.SAFE));
        var visible = service.addVocabulary(5L, request("nghĩa khác"), 7L);
        assertThat(visible.getAuthorName()).isEqualTo("Lan");
        assertThat(visible.isMine()).isTrue();
        verify(moderation, never()).enqueueReview(any(), any(), any(), any(), any(), any());

        when(kanji.findByCharacter("日")).thenReturn(Optional.of(Kanji.builder().id(3L).build()));
        when(moderation.scanText("nghi vấn")).thenReturn(verdict(ModerationVerdict.REVIEW));
        when(moderation.persistLog(eq("DICTIONARY_COMMENT"), eq(60L), eq(7L), eq("COMMENT"), eq("nghi vấn"), any())).thenReturn(80L);
        service.addKanji("日", request("nghi vấn"), 7L);
        var saved = ArgumentCaptor.forClass(ContentComment.class);
        verify(comments, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getValue().getTargetType()).isEqualTo("KANJI");
        assertThat(saved.getValue().getIsHidden()).isTrue();
        verify(moderation).enqueueReview(80L, "DICTIONARY_COMMENT", 60L, 7L, "Ý kiến đóng góp từ điển", "tóm tắt");
    }

    @Test void voteValidatesValueAndHiddenComments() {
        comment(1L, "VOCABULARY", false);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.vote(1L, 2, 8L));
        comment(2L, "VOCABULARY", true);
        assertCode(ErrorCode.NOT_FOUND, () -> service.vote(2L, 1, 8L));
        comment(3L, "LESSON", false);
        assertCode(ErrorCode.NOT_FOUND, () -> service.vote(3L, 1, 8L));

        when(votes.countsForComments(List.of(1L), 8L)).thenReturn(List.of());
        var response = service.vote(1L, 0, 8L);
        verify(votes).deleteById(new com.jlas.moderation.entity.ContentCommentVote.Id(1L, 8L));
        assertThat(response.getLikes()).isZero();
        assertThat(response.isMine()).isFalse();
    }

    @Test void onlyAuthorCanDelete() {
        var c = comment(1L, "KANJI", false);
        assertCode(ErrorCode.FORBIDDEN, () -> service.delete(1L, 8L));
        service.delete(1L, 7L);
        verify(comments).delete(c);
    }

    @Test void reportRejectsOwnHiddenDuplicateAndLongReasons() {
        comment(1L, "VOCABULARY", false);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.report(1L, "spam", 7L));
        comment(2L, "VOCABULARY", true);
        assertCode(ErrorCode.NOT_FOUND, () -> service.report(2L, "spam", 8L));
        when(reports.existsByCommentIdAndReporterId(1L, 8L)).thenReturn(true);
        assertCode(ErrorCode.CONFLICT, () -> service.report(1L, "spam", 8L));
        when(reports.existsByCommentIdAndReporterId(1L, 8L)).thenReturn(false);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.report(1L, "x".repeat(501), 8L));
        doThrow(new DataIntegrityViolationException("uk")).when(reports).saveAndFlush(any());
        assertCode(ErrorCode.CONFLICT, () -> service.report(1L, "spam", 8L));
    }

    @Test void thirdOpenReportHidesCommentAndQueuesReviewOnce() {
        var c = comment(1L, "VOCABULARY", false);
        when(reports.countByCommentIdAndStatus(1L, "OPEN")).thenReturn(3L);
        when(reviewQueue.findFirstByTargetTypeAndTargetIdAndStatus("DICTIONARY_COMMENT", 1L, "OPEN")).thenReturn(Optional.empty());
        service.report(1L, " sai nghĩa ", 8L);
        assertThat(c.getIsHidden()).isTrue();
        var queued = ArgumentCaptor.forClass(ModerationReviewQueue.class);
        verify(reviewQueue).save(queued.capture());
        assertThat(queued.getValue().getSummary()).isEqualTo("Người dùng báo cáo: sai nghĩa");
        assertThat(queued.getValue().getOwnerUserId()).isEqualTo(7L);
        verify(actionPolicy).assertCanAct(8L);
    }

    @Test void belowThresholdKeepsCommentVisible() {
        var c = comment(1L, "VOCABULARY", false);
        when(reports.countByCommentIdAndStatus(1L, "OPEN")).thenReturn(2L);
        service.report(1L, null, 8L);
        assertThat(c.getIsHidden()).isFalse();
        verify(reviewQueue, never()).save(any());
    }

    @Test void listPagesVisibleIdsInLikeOrder() {
        when(comments.findVisibleIdsByLikes(eq("VOCABULARY"), eq(5L), any())).thenReturn(new PageImpl<>(List.of(2L, 1L)));
        var first = ContentComment.builder().id(1L).user(author).content("a").build();
        var second = ContentComment.builder().id(2L).user(User.builder().id(9L).username("minh").build()).content("b").build();
        when(comments.findWithAuthorByIdIn(List.of(2L, 1L))).thenReturn(List.of(first, second));
        when(votes.countsForComments(List.of(2L, 1L), 7L)).thenReturn(List.of());
        var page = service.vocabularyComments(5L, -1, 500, 7L);
        assertThat(page.getContent()).extracting(r -> r.getId()).containsExactly(2L, 1L);
        assertThat(page.getContent().get(0).getAuthorName()).isEqualTo("minh");
    }
}
