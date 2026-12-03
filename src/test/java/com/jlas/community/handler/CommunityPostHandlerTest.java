package com.jlas.community.handler;

import com.jlas.community.entity.CommunityPost;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.repository.CommunityPostRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CommunityPostHandlerTest {
    private final CommunityPostRepository posts = mock(CommunityPostRepository.class);
    private final CommunityPostHandler handler = new CommunityPostHandler(posts);

    @Test void cutNeverSplitsSurrogatePairs() {
        assertThat(CommunityPostHandler.cut("abc", 3)).isEqualTo("abc");
        assertThat(CommunityPostHandler.cut("abcd", 3)).isEqualTo("abc…");
        // 𠮟 is two UTF-16 units; cutting at 2 would leave half of it
        assertThat(CommunityPostHandler.cut("a𠮟b", 2)).isEqualTo("a…");
        assertThat(CommunityPostHandler.cut("ab𠮟", 3)).isEqualTo("ab…");
    }

    @Test void excerptCollapsesWhitespaceToOneLineOfEightyChars() {
        assertThat(CommunityPostHandler.excerpt("  Xin\n\nchào   bạn ")).isEqualTo("Xin chào bạn");
        assertThat(CommunityPostHandler.excerpt("x".repeat(100))).hasSize(81).endsWith("…");
        assertThat(CommunityPostHandler.excerpt(null)).isEmpty();
    }

    @Test void resolvesLivePostsWithEditedFlagAndSkipsDeleted() {
        when(posts.findById(1L)).thenReturn(Optional.of(CommunityPost.builder().id(1L).authorId(7L).body("Mẹo\nhọc")
                .jlptLevel("N4").editedAt(LocalDateTime.now()).createdAt(LocalDateTime.of(2026, 12, 1, 8, 0)).build()));
        when(posts.findById(2L)).thenReturn(Optional.of(CommunityPost.builder().id(2L).authorId(7L).body("x")
                .deletedAt(LocalDateTime.now()).build()));
        var source = handler.resolve(1L).orElseThrow();
        assertThat(source.title()).isEqualTo("Mẹo học");
        assertThat(source.ownerId()).isEqualTo(7L);
        assertThat(source.link()).isEqualTo("/community/posts/1");
        assertThat(source.extra()).containsEntry("edited", true);
        assertThat(source.publicAtSource()).isTrue();
        assertThat(handler.resolve(2L)).isEmpty();
        assertThat(handler.resolve(null)).isEmpty();
    }

    @Test void postsHaveNoRatingAndAuthorsSeeRemovedPosts() {
        assertThat(handler.contentType()).isEqualTo(CommunityContentType.POST);
        assertThat(handler.supportsRating()).isFalse();
        assertThat(handler.ownerSeesRemoved()).isTrue();
        assertThat(handler.feedSelectSql()).contains("FROM community_post p WHERE p.deleted_at IS NULL", "LEFT(p.body, 80)");
    }
}
