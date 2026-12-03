package com.jlas.community.service;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.community.dto.CommunityDtos.AuthorDto;
import com.jlas.community.entity.CommunityComment;
import com.jlas.community.entity.CommunityContent;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.handler.CommunitySource;
import com.jlas.community.repository.CommunityCommentRepository;
import com.jlas.community.repository.CommunityContentRepository;
import com.jlas.community.service.CommunityAccessService.Target;
import com.jlas.moderation.service.UserActionPolicyPort;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommunityCommentServiceTest {
    private static final long OWNER = 7L, VIEWER = 8L, ROW_ID = 100L;
    @Mock CommunityAccessService access;
    @Mock CommunityContentRepository contents;
    @Mock CommunityCommentRepository comments;
    @Mock UserActionPolicyPort actionPolicy;
    @Mock CommunityNotifier notifier;
    CommunityCommentService service;
    CommunityContent row;
    Target target;

    @BeforeEach void setUp() {
        service = new CommunityCommentService(access, contents, comments, actionPolicy, notifier);
        row = CommunityContent.builder().id(ROW_ID).contentType(CommunityContentType.POST).contentId(5L)
                .status("PUBLISHED").commentCount(0).reportCount(0).build();
        target = new Target(source(true), row, "PUBLISHED");
        when(access.fresh(any())).thenAnswer(inv -> inv.getArgument(0));
        when(access.requireViewable(CommunityContentType.POST, 5L, VIEWER)).thenReturn(target);
        when(access.requireViewable(row, VIEWER)).thenReturn(target);
        when(access.lockInteractable(target)).thenReturn(target);
        when(access.author(VIEWER)).thenReturn(new AuthorDto(VIEWER, "Minh", null));
        when(contents.findById(ROW_ID)).thenReturn(Optional.of(row));
        when(contents.lockById(ROW_ID)).thenReturn(Optional.of(row));
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static CommunitySource source(boolean publicAtSource) {
        return new CommunitySource(CommunityContentType.POST, 5L, "Bài", "", OWNER, null, null, null, null,
                publicAtSource, Map.of(), null);
    }

    private CommunityComment comment(long id, long author, String status) {
        var comment = CommunityComment.builder().id(id).communityContentId(ROW_ID).userId(author).body("hi")
                .status(status).reportCount(0).createdAt(LocalDateTime.of(2026, 12, 1, 8, 0)).build();
        when(comments.findById(id)).thenReturn(Optional.of(comment));
        when(comments.lockById(id)).thenReturn(Optional.of(comment));
        return comment;
    }

    private static void loginModerator() {
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_MODERATOR"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(9L, "m", "x", authorities), null, authorities));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void createValidatesBodyAndPolicyThenNotifiesOwner() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.create(CommunityContentType.POST, 5L, VIEWER, "   "));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.create(CommunityContentType.POST, 5L, VIEWER, "x".repeat(1001)));
        verify(actionPolicy, never()).assertCanAct(any());

        when(comments.saveAndFlush(any())).thenAnswer(inv -> {
            CommunityComment c = inv.getArgument(0);
            c.setId(55L);
            return c;
        });
        var dto = service.create(CommunityContentType.POST, 5L, VIEWER, "  Hay quá  ");
        var saved = ArgumentCaptor.forClass(CommunityComment.class);
        verify(comments).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getBody()).isEqualTo("Hay quá");
        assertThat(saved.getValue().getStatus()).isEqualTo("PUBLISHED");
        assertThat(dto.mine()).isTrue();
        assertThat(dto.canEdit()).isTrue();
        assertThat(dto.canReport()).isFalse();
        verify(actionPolicy).assertCanAct(VIEWER);
        verify(access).refreshCommentCount(row);
        verify(notifier).newComment(target.source(), 55L, VIEWER, "Minh");
    }

    @Test void listUsesVisibleQueryForLearnersAndShowsAuthorFallback() {
        var c = CommunityComment.builder().id(1L).userId(42L).body("x").status("PUBLISHED").build();
        when(comments.findVisible(eq(ROW_ID), eq(VIEWER), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(c)));
        when(access.authors(List.of(42L))).thenReturn(Map.of());
        var page = service.list(CommunityContentType.POST, 5L, VIEWER, -3, 500);
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(CommunityCommentService.MAX_PAGE_SIZE);
        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.author().displayName()).isEqualTo("Người dùng #42");
            assertThat(item.canReport()).isTrue();
        });
        verify(comments, never()).findAllNotDeleted(any(), any());
    }

    @Test void listWithoutCommunityRowIsEmptyAndModeratorsSeeHiddenComments() {
        when(access.requireViewable(CommunityContentType.FLASHCARD_SET, 9L, VIEWER))
                .thenReturn(new Target(source(true), null, "PUBLISHED"));
        assertThat(service.list(CommunityContentType.FLASHCARD_SET, 9L, VIEWER, null, null).items()).isEmpty();

        loginModerator();
        when(comments.findAllNotDeleted(eq(ROW_ID), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        service.list(CommunityContentType.POST, 5L, VIEWER, 0, 10);
        verify(comments).findAllNotDeleted(eq(ROW_ID), any(Pageable.class));
    }

    @Test void updateOnlyByAuthorOnPublicContentAndNotWhenRemoved() {
        comment(1L, OWNER, "PUBLISHED");
        assertCode(ErrorCode.FORBIDDEN, () -> service.update(1L, VIEWER, "sửa"));
        comment(2L, OWNER, "TEMPORARILY_HIDDEN");
        assertCode(ErrorCode.NOT_FOUND, () -> service.update(2L, VIEWER, "sửa"));
        var removed = comment(3L, VIEWER, "REMOVED");
        assertCode(ErrorCode.CONFLICT, () -> service.update(3L, VIEWER, "sửa"));
        assertThat(removed.getBody()).isEqualTo("hi");

        var mine = comment(4L, VIEWER, "PUBLISHED");
        when(access.requireViewable(row, VIEWER)).thenReturn(new Target(source(false), row, "PUBLISHED"));
        assertCode(ErrorCode.CONFLICT, () -> service.update(4L, VIEWER, "sửa"));
        when(access.requireViewable(row, VIEWER)).thenReturn(target);
        var dto = service.update(4L, VIEWER, " sửa lại ");
        assertThat(mine.getBody()).isEqualTo("sửa lại");
        assertThat(dto.edited()).isTrue();
    }

    @Test void deleteAllowsAuthorOrModeratorAndRefreshesCount() {
        comment(1L, OWNER, "PUBLISHED");
        assertCode(ErrorCode.FORBIDDEN, () -> service.delete(1L, VIEWER));
        var mine = comment(2L, VIEWER, "PUBLISHED");
        service.delete(2L, VIEWER);
        assertThat(mine.getDeletedAt()).isNotNull();
        verify(access).refreshCommentCount(row);

        loginModerator();
        var other = comment(3L, OWNER, "TEMPORARILY_HIDDEN");
        service.delete(3L, VIEWER);
        assertThat(other.getDeletedAt()).isNotNull();
        assertCode(ErrorCode.NOT_FOUND, () -> service.delete(2L, VIEWER));
    }

    @Test void dtoFlagsDependOnOwnershipStatusAndContentState() {
        var c = CommunityComment.builder().id(1L).userId(OWNER).status("REMOVED")
                .createdAt(LocalDateTime.of(2026, 1, 1, 0, 0)).updatedAt(LocalDateTime.of(2026, 1, 1, 0, 0, 1)).build();
        var asOwner = CommunityCommentService.toDto(c, null, OWNER, false, true);
        assertThat(asOwner.hidden()).isTrue();
        assertThat(asOwner.canEdit()).isFalse();
        assertThat(asOwner.canDelete()).isTrue();
        assertThat(asOwner.edited()).isFalse();
        assertThat(CommunityCommentService.toDto(c, null, VIEWER, true, true).canRemove()).isFalse();
    }
}
