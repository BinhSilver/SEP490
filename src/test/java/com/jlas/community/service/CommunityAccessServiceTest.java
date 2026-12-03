package com.jlas.community.service;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.community.entity.CommunityContent;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.handler.CommunityContentTypeHandler;
import com.jlas.community.handler.CommunitySource;
import com.jlas.community.repository.CommunityCommentRepository;
import com.jlas.community.repository.CommunityContentRepository;
import com.jlas.community.service.CommunityAccessService.Target;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommunityAccessServiceTest {
    private final CommunityContentTypeHandler posts = mock(CommunityContentTypeHandler.class);
    private final CommunityContentRepository contents = mock(CommunityContentRepository.class);
    private final CommunityCommentRepository comments = mock(CommunityCommentRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final CommunityAccessService access = new CommunityAccessService(List.of(posts), contents, comments, users);

    @BeforeEach void setUp() {
        ReflectionTestUtils.setField(access, "entityManager", mock(EntityManager.class));
        when(posts.supports(CommunityContentType.POST)).thenReturn(true);
        when(posts.contentType()).thenReturn(CommunityContentType.POST);
        when(posts.ownerSeesRemoved()).thenReturn(true);
    }

    private static CommunitySource source(boolean publicAtSource) {
        return new CommunitySource(CommunityContentType.POST, 5L, "t", "", 7L, null, null, null, null, publicAtSource, Map.of(), null);
    }

    private static CommunityContent row(String status) {
        return CommunityContent.builder().id(100L).contentType(CommunityContentType.POST).contentId(5L).status(status)
                .commentCount(0).reportCount(0).build();
    }

    @Test void loadUsesHandlerAndDefaultsToPublishedWithoutRow() {
        when(posts.resolve(5L)).thenReturn(Optional.of(source(true)));
        when(contents.findByContentTypeAndContentId(CommunityContentType.POST, 5L)).thenReturn(Optional.empty());
        var target = access.load(CommunityContentType.POST, 5L);
        assertThat(target.status()).isEqualTo("PUBLISHED");
        assertThat(target.publicNow()).isTrue();
        assertThatThrownBy(() -> access.load("NOPE", 5L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        when(posts.resolve(6L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> access.load(CommunityContentType.POST, 6L)).isInstanceOf(ApiException.class);
        assertThat(access.handler(" ")).isEmpty();
    }

    @Test void removedContentIsVisibleToModeratorsAndItsOwnerOnly() {
        var removed = new Target(source(true), row("REMOVED"), "REMOVED");
        assertThat(access.canView(removed, 9L, true)).isTrue();
        assertThat(access.canView(removed, 7L, false)).isTrue();
        assertThat(access.canView(removed, 8L, false)).isFalse();
        var hidden = new Target(source(true), row("TEMPORARILY_HIDDEN"), "TEMPORARILY_HIDDEN");
        when(posts.canViewNonPublic(any(), eq(7L), eq(false))).thenReturn(true);
        assertThat(access.canView(hidden, 7L, false)).isTrue();
        assertThat(access.canView(hidden, 8L, false)).isFalse();
    }

    @Test void lockInteractableCreatesRowAndRejectsNonPublicContent() {
        when(contents.lockBySource(CommunityContentType.POST, 5L)).thenReturn(Optional.of(row("PUBLISHED")));
        var locked = access.lockInteractable(new Target(source(true), null, "PUBLISHED"));
        assertThat(locked.row().getId()).isEqualTo(100L);
        verify(contents).ensureRow(CommunityContentType.POST, 5L);
        when(contents.lockBySource(CommunityContentType.POST, 5L)).thenReturn(Optional.of(row("REMOVED")));
        assertThatThrownBy(() -> access.lockInteractable(new Target(source(true), null, "PUBLISHED")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test void commentCountIsRecountedFromPublishedComments() {
        var row = row("PUBLISHED");
        when(comments.countByCommunityContentIdAndStatusAndDeletedAtIsNull(100L, "PUBLISHED")).thenReturn(4L);
        access.refreshCommentCount(row);
        assertThat(row.getCommentCount()).isEqualTo(4);
        verify(contents).save(row);
    }

    @Test void authorNamesFallBackFromFullNameToUsernameToId() {
        assertThat(CommunityAccessService.displayName(7L, " Lan ", "lan")).isEqualTo("Lan");
        assertThat(CommunityAccessService.displayName(7L, " ", "lan")).isEqualTo("lan");
        assertThat(CommunityAccessService.displayName(7L, null, null)).isEqualTo("Người dùng #7");
        when(users.findById(8L)).thenReturn(Optional.empty());
        assertThat(access.author(8L).displayName()).isEqualTo("Người dùng #8");
        assertThat(access.author((Long) null)).isNull();
        when(users.findAllById(List.of(7L))).thenReturn(List.of(User.builder().id(7L).username("lan").build()));
        assertThat(access.authors(Arrays.asList(7L, null, 7L))).containsOnlyKeys(7L);
    }
}
