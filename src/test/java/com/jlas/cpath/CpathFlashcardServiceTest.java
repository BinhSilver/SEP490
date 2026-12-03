package com.jlas.cpath;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.flashcard.dto.FlashcardDtos.FolderDto;
import com.jlas.flashcard.dto.FlashcardDtos.SetDetailDto;
import com.jlas.flashcard.dto.FlashcardDtos.SetRequest;
import com.jlas.flashcard.dto.FlashcardDtos.StudySummaryDto;
import com.jlas.flashcard.service.FlashcardService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CpathFlashcardServiceTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final FlashcardService flashcards = mock(FlashcardService.class);
    private final CpathService paths = mock(CpathService.class);
    private final CpathFlashcardService service = new CpathFlashcardService(db, flashcards);

    @BeforeEach void setUp() {
        service.setPaths(paths);
        service.setTxManager(mock(PlatformTransactionManager.class));
        when(db.queryForList(contains("FROM cpath_situation"), eq("TRV-01"))).thenReturn(List.of(Map.of(
                "code", "TRV-01", "title_vi", "Hỏi đường", "topic_code", "TRV", "goal_code", "TRAVEL", "goal_name", "Du lịch")));
        when(db.queryForObject(contains("FROM cpath_user_path WHERE user_id = ? AND goal_code"), eq(Integer.class), eq(7L), eq("TRAVEL")))
                .thenReturn(1);
        when(flashcards.summary(anyLong(), eq(7L))).thenReturn(StudySummaryDto.builder().remembered(3).total(10).build());
    }

    private void existingSet(Long id) {
        when(db.queryForList(contains("FROM learning_path_flashcard_set m"), eq(Long.class), eq(7L), eq("COMM:TRV-01")))
                .thenReturn(id == null ? List.of() : List.of(id));
    }

    private static void assertCode(ErrorCode code, Executable action) {
        assertThatThrownBy(action::execute).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void unknownSituationOrMissingPathIsNotFound() {
        when(db.queryForList(contains("FROM cpath_situation"), eq("XX"))).thenReturn(List.of());
        assertCode(ErrorCode.NOT_FOUND, () -> service.set(7L, "XX", false));
        when(db.queryForObject(contains("goal_code"), eq(Integer.class), eq(7L), eq("TRAVEL"))).thenReturn(0);
        assertCode(ErrorCode.NOT_FOUND, () -> service.set(7L, "TRV-01", false));
    }

    @Test void existingSetReportsProgressAndStudyUrl() {
        existingSet(40L);
        when(db.queryForList(contains("steps_done"), eq(String.class), eq(7L), eq("TRV-01"))).thenReturn(List.of("INTRO, WORDS"));
        var out = service.set(7L, "TRV-01", false);
        assertThat(out).containsEntry("setId", 40L).containsEntry("remembered", 3).containsEntry("total", 10)
                .containsEntry("wordsStepDone", true)
                .containsEntry("url", "/flashcard/study.html?setId=40&from=comm&studyMode=RECALL&learningPath=1");
        verify(db).execute(contains("CREATE TABLE IF NOT EXISTS learning_path_flashcard_set"));
    }

    @Test void missingSetWithoutCreateReturnsNoSetId() {
        existingSet(null);
        var out = service.set(7L, "TRV-01", false);
        assertThat(out).containsEntry("setId", null).doesNotContainKey("url");
        verify(flashcards, never()).create(any(), anyLong());
    }

    @Test void createBuildsPrivateSetFromPhrasesAndWordsWithoutFurigana() {
        existingSet(null);
        when(db.queryForList(contains("kind = 'PHRASE'"), eq("TRV-01"))).thenReturn(List.of(
                Map.of("ja", "駅はどこですか", "reading", "{駅|えき}はどこですか", "vi", "Ga ở đâu?"),
                Map.of("ja", "", "reading", "", "vi", "bỏ qua")));
        when(db.queryForList(contains("kind = 'WORD'"), eq("TRV"))).thenReturn(List.of(
                Map.of("ja", "きっぷ", "reading", "きっぷ", "vi", "vé")));
        when(flashcards.folders(7L)).thenReturn(List.of(FolderDto.builder().id(3L).name("Lộ trình giao tiếp · Du lịch").build()));
        var created = new SetDetailDto();
        created.setId(41L);
        when(flashcards.create(any(SetRequest.class), eq(7L))).thenReturn(created);
        assertThat(service.set(7L, "TRV-01", true)).containsEntry("setId", 41L);
        var request = ArgumentCaptor.forClass(SetRequest.class);
        verify(flashcards).create(request.capture(), eq(7L));
        assertThat(request.getValue().getTitle()).isEqualTo("Hỏi đường");
        assertThat(request.getValue().getVisibility()).isEqualTo("PRIVATE");
        assertThat(request.getValue().getFolderId()).isEqualTo(3L);
        assertThat(request.getValue().getCards()).hasSize(2);
        assertThat(request.getValue().getCards().get(0).getReading()).isEqualTo("えきはどこですか");
        assertThat(request.getValue().getCards().get(1).getReading()).isNull();
        verify(db).update(contains("INSERT INTO learning_path_flashcard_set"), eq(7L), eq("COMM"), eq("SITUATION"), eq(null),
                eq("COMM:TRV-01"), eq(41L));
    }

    @Test void situationWithoutUsableItemsCannotMakeCards() {
        existingSet(null);
        when(db.queryForList(contains("kind = 'PHRASE'"), eq("TRV-01"))).thenReturn(List.of());
        when(db.queryForList(contains("kind = 'WORD'"), eq("TRV"))).thenReturn(List.of());
        assertCode(ErrorCode.VALIDATION_FAILED, () -> service.set(7L, "TRV-01", true));
    }

    @Test void wordsStepCompletesOnlyWhenEveryCardIsGraded() {
        when(db.queryForList(contains("steps_done"), eq(String.class), eq(7L), eq("TRV-01"))).thenReturn(List.of());
        when(db.queryForObject(contains("flashcard_card_progress"), eq(Integer.class), eq(7L), eq(40L))).thenReturn(2);
        when(db.queryForObject(contains("FROM flashcard_card WHERE set_id"), eq(Integer.class), eq(40L))).thenReturn(10);
        assertThat(service.syncWordsStep(7L, "TRV-01", 40L)).isFalse();
        when(db.queryForObject(contains("flashcard_card_progress"), eq(Integer.class), eq(7L), eq(40L))).thenReturn(0);
        assertThat(service.syncWordsStep(7L, "TRV-01", 40L)).isTrue();
        verify(paths).step(7L, "TRV-01", "WORDS", null);
        when(paths.step(7L, "TRV-01", "WORDS", null)).thenThrow(new ApiException(ErrorCode.CONFLICT, "locked"));
        assertThat(service.syncWordsStep(7L, "TRV-01", 40L)).isFalse();
    }

    @Test void hasWordsReadsCommaSeparatedSteps() {
        assertThat(CpathFlashcardService.hasWords("INTRO, WORDS ,TALK")).isTrue();
        assertThat(CpathFlashcardService.hasWords("WORDSX")).isFalse();
        assertThat(CpathFlashcardService.hasWords(null)).isFalse();
    }
}
