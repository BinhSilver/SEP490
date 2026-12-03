package com.jlas.conjugation;

import com.jlas.auth.entity.User;
import com.jlas.auth.repository.UserRepository;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.conjugation.VerbCatalog.Verb;
import com.jlas.conjugation.VerbEngine.Form;
import com.jlas.conjugation.VerbPracticeService.Mode;
import com.jlas.conjugation.VerbPracticeService.Settings;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VerbPracticeServiceTest {
    private static final Verb KAKU = new Verb("kaku", "書く", "かく", "viết", 1, "N5");
    private static final Verb TABERU = new Verb("taberu", "食べる", "たべる", "ăn", 2, "N5");
    private final VerbCatalog catalog = mock(VerbCatalog.class);
    private final VerbSessionRepository sessions = mock(VerbSessionRepository.class);
    private final VerbProgressRepository progress = mock(VerbProgressRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final VerbPracticeService service = new VerbPracticeService(catalog, sessions, progress, users);
    private VerbPracticeSession saved;

    @BeforeEach void setUp() {
        service.clock = Clock.fixed(Instant.parse("2026-12-03T03:00:00Z"), ZoneOffset.UTC);
        when(users.findForCreditUpdate(7L)).thenReturn(Optional.of(User.builder().id(7L).build()));
        when(catalog.verbs()).thenReturn(List.of(KAKU, TABERU));
        when(catalog.verb("kaku")).thenReturn(KAKU);
        when(catalog.verb("taberu")).thenReturn(TABERU);
        when(sessions.findByUserIdAndFinishedAtIsNull(7L)).thenReturn(List.of());
        when(sessions.save(any())).thenAnswer(inv -> saved = inv.getArgument(0));
        when(progress.findByUserIdAndVerbIdAndFormCode(any(), any(), any())).thenReturn(Optional.empty());
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void startValidatesSettingsAndLogin() {
        assertCode(ErrorCode.UNAUTHORIZED, () -> service.start(null, new Settings(Mode.INPUT, List.of(Form.TE), 0, "ALL", 5)));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.start(7L, new Settings(Mode.INPUT, List.of(), 0, "ALL", 5)));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.start(7L, new Settings(Mode.INPUT, List.of(Form.TE), 0, "ALL", 4)));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.start(7L, new Settings(Mode.INPUT, List.of(Form.TE), 4, "ALL", 5)));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.start(7L, new Settings(Mode.INPUT, List.of(Form.TE), 0, "N6", 5)));
        assertCode(ErrorCode.BAD_REQUEST, () -> service.start(7L, new Settings(Mode.REVIEW, List.of(Form.TE), 0, "ALL", 5)));
        verify(sessions, never()).save(any());
    }

    @Test void choiceRoundOffersTheAnswerAmongDistinctOptions() {
        var view = service.start(7L, new Settings(Mode.CHOICE, List.of(Form.TE), 1, "N5", 5));
        assertThat(view.total()).isEqualTo(1);
        assertThat(view.question().word()).isEqualTo("書く");
        assertThat(view.question().choices()).contains("書いて").doesNotHaveDuplicates().hasSizeLessThanOrEqualTo(4);
        assertThat(saved.getMode()).isEqualTo("CHOICE");
    }

    @Test void answeringGradesRecordsProgressAndFinishesRound() {
        var view = service.start(7L, new Settings(Mode.INPUT, List.of(Form.TE), 1, "ALL", 5));
        when(sessions.findByIdAndUserId(saved.getId(), 7L)).thenReturn(Optional.of(saved));
        String questionId = view.question().id();
        assertCode(ErrorCode.BAD_REQUEST, () -> service.answer(7L, saved.getId(), questionId, " ", false));
        assertCode(ErrorCode.CONFLICT, () -> service.answer(7L, saved.getId(), "other", "kaite", false));

        var graded = service.answer(7L, saved.getId(), questionId, "kaite", false);
        assertThat(graded.feedback().correct()).isTrue();
        assertThat(graded.finished()).isTrue();
        assertThat(graded.results()).hasSize(1);
        var row = ArgumentCaptor.forClass(VerbPracticeProgress.class);
        verify(progress).save(row.capture());
        assertThat(row.getValue().getAttempts()).isEqualTo(1);
        assertThat(row.getValue().isNeedsReview()).isFalse();

        // a retried request returns the first grade without counting twice
        var retry = service.answer(7L, saved.getId(), questionId, "wrong", false);
        assertThat(retry.feedback().correct()).isTrue();
        assertThat(saved.getAnsweredCount()).isEqualTo(1);
    }

    @Test void skippedAnswerIsWrongAndMarkedForReview() {
        var view = service.start(7L, new Settings(Mode.INPUT, List.of(Form.MASU), 2, "ALL", 5));
        when(sessions.findByIdAndUserId(saved.getId(), 7L)).thenReturn(Optional.of(saved));
        var graded = service.answer(7L, saved.getId(), view.question().id(), "", true);
        assertThat(graded.feedback().supplied()).isEqualTo("(Bỏ qua)");
        assertThat(graded.feedback().expected()).isEqualTo("食べます");
        var row = ArgumentCaptor.forClass(VerbPracticeProgress.class);
        verify(progress).save(row.capture());
        assertThat(row.getValue().isNeedsReview()).isTrue();
    }

    @Test void speedRoundHasSixtySecondDeadlineAndStartingClosesOldRounds() {
        var old = new VerbPracticeSession();
        when(sessions.findByUserIdAndFinishedAtIsNull(7L)).thenReturn(List.of(old));
        var view = service.start(7L, new Settings(Mode.SPEED, List.of(Form.TE, Form.MASU), 0, "ALL", 5));
        assertThat(view.total()).isEqualTo(200);
        assertThat(view.deadline()).isEqualTo(Instant.parse("2026-12-03T03:01:00Z"));
        assertThat(old.getFinishedAt()).isNotNull();
        assertCode(ErrorCode.NOT_FOUND, () -> service.get(7L, "missing"));
    }
}
