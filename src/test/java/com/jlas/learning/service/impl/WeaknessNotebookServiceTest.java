package com.jlas.learning.service.impl;

import com.jlas.assessment.entity.AssessmentAttempt;
import com.jlas.assessment.repository.AssessmentAttemptRepository;
import com.jlas.assessment.repository.SmartTestSessionRepository;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.dictionary.entity.GrammarPoint;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.repository.GrammarPointRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import com.jlas.learning.entity.UserKnowledgeWeakness;
import com.jlas.learning.repository.UserKnowledgeWeaknessRepository;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WeaknessNotebookServiceTest {
    @Mock UserKnowledgeWeaknessRepository weaknesses;
    @Mock AssessmentAttemptRepository attempts;
    @Mock SmartTestSessionRepository sessions;
    @Mock UserRepository users;
    @Mock GrammarPointRepository grammar;
    @Mock VocabularyEntryRepository vocabulary;
    @Mock SmartTestLearningProfileSource profiles;
    @Mock WeakTagPolicy policy;
    @Mock WeaknessNotebook notebook;
    WeaknessNotebookService service;

    @BeforeEach void setUp() {
        service = new WeaknessNotebookService(weaknesses, attempts, sessions, users, grammar, vocabulary, profiles, policy, notebook);
        when(users.findForCreditUpdate(7L)).thenReturn(Optional.of(User.builder().id(7L).build()));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private static UserKnowledgeWeakness row(long id, String item, String skill, String status, int wrong, LocalDateTime at) {
        return UserKnowledgeWeakness.builder().id(id).canonicalItem(item).skill(skill).jlptLevel("N5").status(status)
                .wrongCount(wrong).detectedAt(at).build();
    }

    @Test void listValidatesUserAndFilters() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> service.list(null, null, null, null, null, "recent", 0, 10));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, null, null, null, null, "recent", -1, 10));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, null, null, null, null, "recent", 0, 51));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, "SPEAKING", null, null, null, "recent", 0, 10));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, null, "N6", null, null, "recent", 0, 10));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, null, null, "DONE", null, "recent", 0, 10));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, null, null, null, null, "random", 0, 10));
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.list(7L, null, null, null, "x".repeat(201), "recent", 0, 10));
    }

    @Test void listResolvesGrammarAndWordTitlesFiltersAndSorts() {
        var now = LocalDateTime.of(2026, 12, 3, 9, 0);
        when(weaknesses.findByUserId(7L)).thenReturn(List.of(
                row(1, "GP:5", "GRAMMAR", "OPEN", 2, now.minusDays(2)),
                row(2, "VOCAB:たべる", "VOCABULARY", "REVIEWED", 5, now.minusDays(1)),
                row(3, null, "READING", "OPEN", 1, now)));
        when(grammar.findAllById(List.of(5L))).thenReturn(List.of(GrammarPoint.builder().id(5L).pattern("～てもいい")
                .meaning("được phép").build()));
        when(vocabulary.findByNormalizedExpressionInAndDictionaryStatus(any(), eq("PUBLISHED"))).thenReturn(List.of(
                VocabularyEntry.builder().id(1L).normalizedExpression("たべる").meaning("ăn").reading("たべる").build()));
        var all = service.list(7L, null, null, null, null, "wrong", 0, 10);
        assertThat(all.total()).isEqualTo(3);
        assertThat(all.items()).extracting(e -> e.title()).containsExactly("たべる", "～てもいい", "Đọc hiểu");
        assertThat(all.items().get(0).studyUrl()).startsWith("/dictionary/index.html?q=");
        assertThat(all.items().get(0).description()).isEqualTo("ăn");
        assertThat(all.summary().open()).isEqualTo(2);

        var filtered = service.list(7L, "GRAMMAR", null, "OPEN", "được", "recent", 0, 10);
        assertThat(filtered.items()).extracting(e -> e.id()).containsExactly(1L);
        var paged = service.list(7L, null, null, null, null, "recent", 1, 2);
        assertThat(paged.items()).extracting(e -> e.id()).containsExactly(1L);
    }

    @Test void reviewTogglesStatusButNotForMasteredItems() {
        var open = row(1, "GP:5", "GRAMMAR", "OPEN", 1, null);
        when(weaknesses.findByIdAndUserId(1L, 7L)).thenReturn(Optional.of(open));
        service.review(7L, 1L, "REVIEWED");
        assertThat(open.getStatus()).isEqualTo("REVIEWED");
        assertThat(open.getLastReviewedAt()).isNotNull();
        verify(weaknesses).save(open);

        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.review(7L, 1L, "MASTERED"));
        when(weaknesses.findByIdAndUserId(2L, 7L)).thenReturn(Optional.of(row(2, "x", "KANJI", "MASTERED", 1, null)));
        assertCode(ErrorCode.CONFLICT, () -> service.review(7L, 2L, "OPEN"));
        when(weaknesses.findByIdAndUserId(3L, 7L)).thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.review(7L, 3L, "OPEN"));
    }

    @Test void syncNeedsSubmittedSmartTest() {
        when(attempts.findFirstByUserIdAndAttemptTypeAndStatusOrderBySubmittedAtDescIdDesc(7L, "SMART_TEST", "SUBMITTED"))
                .thenReturn(Optional.empty());
        assertCode(ErrorCode.NOT_FOUND, () -> service.syncLatest(7L));
        verify(notebook, never()).record(any(), any(), any());
        verify(profiles, never()).loadForUser(any(), any());
        verify(vocabulary, never()).findByNormalizedExpressionInAndDictionaryStatus(any(), anyString());
    }
}
