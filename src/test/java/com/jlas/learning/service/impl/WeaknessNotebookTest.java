package com.jlas.learning.service.impl;

import com.jlas.auth.entity.User;
import com.jlas.learning.dto.WeaknessEvidence;
import com.jlas.learning.entity.UserKnowledgeWeakness;
import com.jlas.learning.repository.UserKnowledgeWeaknessRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WeaknessNotebookTest {
    @Mock UserKnowledgeWeaknessRepository weaknesses;
    @Mock EntityManager em;
    @InjectMocks WeaknessNotebook notebook;

    @Test void ignoresMissingEvidenceWithoutLoadingOrSaving() {
        notebook.record(User.builder().id(7L).build(), 12L, List.of());
        verifyNoInteractions(weaknesses, em);
    }

    @Test void insertsCanonicalItemWithAccuracyAndAttemptSource() {
        var user = User.builder().id(7L).build();
        when(weaknesses.findByUserId(7L)).thenReturn(List.of());
        notebook.record(user, 12L, List.of(WeaknessEvidence.item("KANJI", "KANJI:食", 3, 2, "N5")));
        var saved = ArgumentCaptor.forClass(UserKnowledgeWeakness.class);
        verify(weaknesses).save(saved.capture());
        assertThat(saved.getValue()).satisfies(row -> {
            assertThat(row.getUser()).isSameAs(user);
            assertThat(row.getCanonicalItem()).isEqualTo("KANJI:食");
            assertThat(row.getJlptLevel()).isEqualTo("N5");
            assertThat(row.getWrongCount()).isEqualTo(2);
            assertThat(row.getScorePercent()).isEqualByComparingTo("33.33");
            assertThat(row.getSource()).isEqualTo("SMART_TEST:12");
            assertThat(row.getStatus()).isEqualTo("OPEN");
            assertThat(row.getSeverity()).isEqualTo("WEAK");
        });
    }

    @Test void replayDoesNotResetReviewStateButNewerAttemptDoes() {
        var user = User.builder().id(7L).build();
        var existing = UserKnowledgeWeakness.builder().user(user).canonicalItem("KANJI:食")
                .skill("KANJI").jlptLevel("N5").source("SMART_TEST:12")
                .status("MASTERED").masteryScore(new BigDecimal("90")).build();
        when(weaknesses.findByUserId(7L)).thenReturn(List.of(existing));
        var evidence = WeaknessEvidence.item("KANJI", "KANJI:食", 2, 1, "N5");
        notebook.record(user, 12L, List.of(evidence));
        verify(weaknesses, never()).save(any());
        assertThat(existing.getStatus()).isEqualTo("MASTERED");
        notebook.record(user, 13L, List.of(evidence));
        verify(weaknesses).save(existing);
        assertThat(existing.getStatus()).isEqualTo("OPEN");
        assertThat(existing.getMasteryScore()).isNull();
        assertThat(existing.getSource()).isEqualTo("SMART_TEST:13");
        assertThat(existing.getScorePercent()).isEqualByComparingTo("50.00");
    }

    @Test void splitsComprehensionByOutcomeAndDropsUnmappedQuestion() {
        var user = User.builder().id(7L).build();
        when(weaknesses.findByUserId(7L)).thenReturn(List.of());
        var evidence = WeaknessEvidence.comprehension("READING", 5, 4, null, null,
                List.of(new WeaknessEvidence.OutcomeBreakdown("A", 1L, 3, 2),
                        new WeaknessEvidence.OutcomeBreakdown("B", 2L, 2, 2),
                        new WeaknessEvidence.OutcomeBreakdown("UNMAPPED_QUESTION:3", null, 1, 1)),
                null, null, "N5");
        notebook.record(user, 3L, List.of(evidence));
        var saved = ArgumentCaptor.forClass(UserKnowledgeWeakness.class);
        verify(weaknesses, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(UserKnowledgeWeakness::getScorePercent)
                .containsExactlyInAnyOrder(new BigDecimal("33.33"), new BigDecimal("0.00"));
        verify(em).getReference(com.jlas.dictionary.entity.Outcome.class, 1L);
        verify(em).getReference(com.jlas.dictionary.entity.Outcome.class, 2L);
    }
}
