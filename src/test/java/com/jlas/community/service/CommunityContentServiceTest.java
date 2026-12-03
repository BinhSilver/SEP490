package com.jlas.community.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.community.dto.CommunityDtos.AuthorDto;
import com.jlas.community.entity.CommunityContent;
import com.jlas.community.entity.CommunityRating;
import com.jlas.community.enums.CommunityContentType;
import com.jlas.community.handler.CommunityContentTypeHandler;
import com.jlas.community.handler.CommunitySource;
import com.jlas.community.handler.SourceRatingSupport;
import com.jlas.community.handler.SourceRatingSupport.RatingSnapshot;
import com.jlas.community.repository.CommunityContentRepository;
import com.jlas.community.repository.CommunityRatingRepository;
import com.jlas.community.repository.CommunitySavedPostRepository;
import com.jlas.community.service.CommunityAccessService.Target;
import com.jlas.moderation.service.UserActionPolicyPort;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommunityContentServiceTest {
    private static final long OWNER = 7L, VIEWER = 8L, ROW_ID = 100L;
    @Mock CommunityAccessService access;
    @Mock CommunityContentRepository contents;
    @Mock CommunityRatingRepository ratings;
    @Mock UserActionPolicyPort actionPolicy;
    @Mock CommunitySavedPostRepository saved;
    @Mock CommunityContentTypeHandler setHandler;
    CommunityContentService service;
    CommunityContent row;

    @BeforeEach void setUp() {
        service = new CommunityContentService(access, contents, ratings, actionPolicy, saved);
        row = CommunityContent.builder().id(ROW_ID).contentType(CommunityContentType.FLASHCARD_SET).contentId(5L)
                .status("PUBLISHED").ratingAvg(BigDecimal.ZERO).ratingCount(0).commentCount(3).reportCount(0).build();
        when(setHandler.supportsRating()).thenReturn(true);
        when(setHandler.contentType()).thenReturn(CommunityContentType.FLASHCARD_SET);
        when(access.handler(CommunityContentType.FLASHCARD_SET)).thenReturn(Optional.of(setHandler));
        when(access.author(OWNER)).thenReturn(new AuthorDto(OWNER, "Lan", null));
        when(access.fresh(any())).thenAnswer(inv -> inv.getArgument(0));
        stub(target(true, "PUBLISHED"));
    }

    private Target target(boolean publicAtSource, String status) {
        var source = new CommunitySource(CommunityContentType.FLASHCARD_SET, 5L, "N5", "", OWNER, null, null, null,
                null, publicAtSource, Map.of(), null);
        return new Target(source, row, status);
    }

    private void stub(Target target) {
        when(access.requireViewable(CommunityContentType.FLASHCARD_SET, 5L, VIEWER)).thenReturn(target);
        when(access.requireViewable(CommunityContentType.FLASHCARD_SET, 5L, OWNER)).thenReturn(target);
        when(access.lockInteractable(target)).thenReturn(target);
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void detailFlagsForViewerOwnerAndHiddenContent() {
        when(ratings.findByCommunityContentIdAndUserId(ROW_ID, VIEWER))
                .thenReturn(Optional.of(CommunityRating.builder().score((byte) 4).build()));
        var viewer = service.detail(CommunityContentType.FLASHCARD_SET, 5L, VIEWER);
        assertThat(viewer.contentTypeLabel()).isEqualTo("Bộ flashcard");
        assertThat(viewer.myRating()).isEqualTo(4);
        assertThat(viewer.commentCount()).isEqualTo(3);
        assertThat(viewer.canRate()).isTrue();
        assertThat(viewer.canReport()).isTrue();
        assertThat(viewer.notice()).isNull();

        var owner = service.detail(CommunityContentType.FLASHCARD_SET, 5L, OWNER);
        assertThat(owner.owner()).isTrue();
        assertThat(owner.canRate()).isFalse();

        stub(target(true, "TEMPORARILY_HIDDEN"));
        var hidden = service.detail(CommunityContentType.FLASHCARD_SET, 5L, VIEWER);
        assertThat(hidden.canComment()).isFalse();
        assertThat(hidden.notice()).isEqualTo("Nội dung đang tạm ẩn do bị báo cáo");

        stub(target(false, "PUBLISHED"));
        assertThat(service.detail(CommunityContentType.FLASHCARD_SET, 5L, OWNER).notice())
                .isEqualTo("Nội dung đang ở chế độ riêng tư nên không hiển thị trong cộng đồng");
    }

    @Test void rateValidatesScoreOwnershipAndRatingSupport() {
        assertCode(ErrorCode.BAD_REQUEST, () -> service.rate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER, 0));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.rate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER, 6));
        verify(actionPolicy, never()).assertCanAct(any());
        assertCode(ErrorCode.FORBIDDEN, () -> service.rate(CommunityContentType.FLASHCARD_SET, 5L, OWNER, 5));
        when(setHandler.supportsRating()).thenReturn(false);
        assertCode(ErrorCode.BAD_REQUEST, () -> service.rate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER, 5));
    }

    @Test void rateUpsertsAndRecomputesAverageRoundedToTwoDecimals() {
        when(ratings.findByCommunityContentIdAndUserId(ROW_ID, VIEWER)).thenReturn(Optional.empty());
        when(ratings.countByCommunityContentId(ROW_ID)).thenReturn(3L);
        when(ratings.averageScore(ROW_ID)).thenReturn(11 / 3.0);
        var result = service.rate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER, 4);
        assertThat(result.ratingAvg()).isEqualTo(3.67);
        assertThat(result.ratingCount()).isEqualTo(3);
        assertThat(result.myRating()).isEqualTo(4);
        verify(ratings).saveAndFlush(any(CommunityRating.class));
        verify(contents).save(row);
    }

    @Test void sourceRatingIsUsedAndRequiresPublicContent() {
        var videoHandler = mock(CommunityContentTypeHandler.class, withSettings().extraInterfaces(SourceRatingSupport.class));
        when(videoHandler.supportsRating()).thenReturn(true);
        when(access.handler(CommunityContentType.FLASHCARD_SET)).thenReturn(Optional.of(videoHandler));
        when(((SourceRatingSupport) videoHandler).rate(5L, 5)).thenReturn(new RatingSnapshot(4.5, 2, 5));
        when(((SourceRatingSupport) videoHandler).supportsUnrate()).thenReturn(false);
        assertThat(service.rate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER, 5).ratingAvg()).isEqualTo(4.5);
        verify(ratings, never()).saveAndFlush(any());
        assertCode(ErrorCode.BAD_REQUEST, () -> service.unrate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER));

        stub(target(false, "PUBLISHED"));
        assertCode(ErrorCode.CONFLICT, () -> service.rate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER, 5));
    }

    @Test void unrateDeletesOwnRatingAndHandlesMissingRow() {
        when(contents.lockById(ROW_ID)).thenReturn(Optional.of(row));
        var mine = CommunityRating.builder().score((byte) 3).build();
        when(ratings.findByCommunityContentIdAndUserId(ROW_ID, VIEWER)).thenReturn(Optional.of(mine));
        when(ratings.countByCommunityContentId(ROW_ID)).thenReturn(0L);
        var result = service.unrate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER);
        assertThat(result.ratingAvg()).isZero();
        assertThat(result.myRating()).isNull();
        verify(ratings).delete(mine);

        var noRow = new Target(target(true, "PUBLISHED").source(), null, "PUBLISHED");
        when(access.requireViewable(CommunityContentType.FLASHCARD_SET, 5L, VIEWER)).thenReturn(noRow);
        assertThat(service.unrate(CommunityContentType.FLASHCARD_SET, 5L, VIEWER).ratingCount()).isZero();
    }

    @Test void saveIsIdempotentAndUnsaveNeedsKnownType() {
        when(saved.existsByUserIdAndContentTypeAndContentId(VIEWER, CommunityContentType.FLASHCARD_SET, 5L)).thenReturn(true);
        assertThat(service.save(CommunityContentType.FLASHCARD_SET, 5L, VIEWER)).isTrue();
        verify(saved, never()).saveAndFlush(any());

        when(saved.existsByUserIdAndContentTypeAndContentId(VIEWER, CommunityContentType.FLASHCARD_SET, 5L)).thenReturn(false);
        doThrow(new DataIntegrityViolationException("uk")).when(saved).saveAndFlush(any());
        assertThat(service.save(CommunityContentType.FLASHCARD_SET, 5L, VIEWER)).isTrue();

        assertThat(service.unsave(CommunityContentType.FLASHCARD_SET, 5L, VIEWER)).isFalse();
        verify(saved).deleteSaved(VIEWER, CommunityContentType.FLASHCARD_SET, 5L);
        when(access.handler("NOPE")).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.unsave("NOPE", 5L, VIEWER));
    }
}
