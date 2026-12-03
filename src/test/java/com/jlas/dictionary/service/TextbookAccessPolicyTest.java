package com.jlas.dictionary.service;

import com.jlas.auth.security.UserPrincipal;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.Lesson;
import com.jlas.dictionary.entity.Textbook;
import com.jlas.dictionary.entity.Unit;
import com.jlas.dictionary.repository.LessonRepository;
import com.jlas.dictionary.repository.TextbookRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TextbookAccessPolicyTest {
    private final PremiumAccess premium = mock(PremiumAccess.class);
    private final TextbookRepository textbooks = mock(TextbookRepository.class);
    private final LessonRepository lessons = mock(LessonRepository.class);
    private final TextbookAccessPolicy policy = new TextbookAccessPolicy(premium, textbooks, lessons);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static void login(long id, String role) {
        var authorities = List.of(new SimpleGrantedAuthority(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(id, "u", "x", authorities), null, authorities));
    }

    private static Textbook book(String level, String code) {
        return Textbook.builder().id(1L).jlptLevel(level).sourceCode(code).build();
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void freeLevelsAreIntroN5AndN4ButNotTopicOrHigherLevels() {
        assertThat(TextbookAccessPolicy.isFree(book(null, null), false)).isTrue();
        assertThat(TextbookAccessPolicy.isFree(book(" n4 ", null), false)).isTrue();
        assertThat(TextbookAccessPolicy.isFree(book("N3", null), false)).isFalse();
        assertThat(TextbookAccessPolicy.isFree(book(null, null), true)).isFalse();
    }

    @Test void topicBookByCommunicationPrefixOrSituationTaggedLessons() {
        assertThat(TextbookAccessPolicy.isTopicBook(book("N5", "LP-OWNED-COMM-01"), 0)).isTrue();
        assertThat(TextbookAccessPolicy.isTopicBook(book(null, null), 2)).isTrue();
        assertThat(TextbookAccessPolicy.isTopicBook(book("N5", null), 2)).isFalse();

        assertThat(policy.isTopicBook(book("N5", null))).isFalse();
        verify(textbooks, never()).countSituationTaggedLessonsByTextbookIds(any(), anyString());
        when(textbooks.countSituationTaggedLessonsByTextbookIds(List.of(1L), "SITUATION"))
                .thenReturn(List.<Object[]>of(new Object[] {1L, 3L}));
        assertThat(policy.isTopicBook(book(null, null))).isTrue();
    }

    @Test void guestsCannotStudyAndPremiumIsReadOnlyOnce() {
        var guest = policy.currentViewer();
        assertThat(TextbookAccessPolicy.canStudy(guest, book("N5", null), false)).isFalse();
        assertCode(ErrorCode.UNAUTHORIZED, policy::requireViewer);

        login(7L, "ROLE_LEARNER");
        when(premium.isActive(7L)).thenReturn(false);
        var learner = policy.currentViewer();
        assertThat(TextbookAccessPolicy.canStudy(learner, book("N5", null), false)).isTrue();
        assertThat(TextbookAccessPolicy.canStudy(learner, book("N2", null), false)).isFalse();
        assertThat(learner.hasFullAccess()).isFalse();
        verify(premium, times(1)).isActive(7L);
    }

    @Test void contentReviewersArePremiumFree() {
        login(7L, "ROLE_CONTENT_CREATOR");
        var reviewer = policy.currentViewer();
        assertThat(reviewer.unrestricted()).isTrue();
        assertThat(TextbookAccessPolicy.canStudy(reviewer, book("N1", null), false)).isTrue();
        verify(premium, never()).isActive(anyLong());
    }

    @Test void apiAccessBlocksLockedBooksExceptLearningPathSources() {
        login(7L, "ROLE_LEARNER");
        when(premium.isActive(7L)).thenReturn(false);
        var viewer = policy.currentViewer();
        assertThatThrownBy(() -> policy.requireApiAccess(viewer, book("N2", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN);
                    assertThat(e.getMessage()).isEqualTo(TextbookAccessPolicy.PREMIUM_REQUIRED);
                });
        assertThatCode(() -> policy.requireApiAccess(viewer, book("N2", "LP-OWNED-JLAS-N2"))).doesNotThrowAnyException();
        var flagged = book("N2", null);
        flagged.setIsLearningPathSource(true);
        assertThatCode(() -> policy.requireApiAccess(viewer, flagged)).doesNotThrowAnyException();
        assertThat(TextbookAccessPolicy.isLearningPathBook(book(null, "LP-REVIEWED-X"))).isTrue();
        assertThat(TextbookAccessPolicy.isLearningPathBook(book(null, "SEKAI-N5"))).isFalse();
    }

    @Test void lessonApiAccessChecksTheLessonsBook() {
        login(7L, "ROLE_LEARNER");
        when(premium.isActive(7L)).thenReturn(false);
        var lesson = Lesson.builder().id(3L).unit(Unit.builder().textbook(book("N1", null)).build()).build();
        when(lessons.findWithUnitById(3L)).thenReturn(Optional.of(lesson));
        when(lessons.findWithUnitById(4L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.FORBIDDEN, () -> policy.requireLessonApiAccess(3L));
        assertThatCode(() -> policy.requireLessonApiAccess(4L)).doesNotThrowAnyException();
        assertThatCode(() -> policy.requireLessonApiAccess(null)).doesNotThrowAnyException();
    }
}
