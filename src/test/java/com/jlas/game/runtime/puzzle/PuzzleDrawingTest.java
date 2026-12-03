package com.jlas.game.runtime.puzzle;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.dto.PuzzleDtos.InkAction;
import com.jlas.game.dto.PuzzleDtos.InkEdit;
import com.jlas.game.dto.PuzzleDtos.Segment;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PuzzleDrawingTest {
    private final PuzzleDrawing drawing = new PuzzleDrawing();
    private final Segment line = new Segment(1, 2, 3, 4, 0, 2, false);

    @Test void strokeUndoRedoAndClearMaintainHistory() {
        drawing.apply(new InkAction(1, false, List.of(line), 5L, null));
        drawing.apply(new InkAction(1, false, List.of(line), 5L, null));
        assertThat(drawing.segments()).hasSize(2);
        drawing.apply(new InkAction(1, false, List.of(), null, InkEdit.UNDO));
        assertThat(drawing.segments()).isEmpty();
        assertThat(drawing.canRedo()).isTrue();
        drawing.apply(new InkAction(1, false, List.of(), null, InkEdit.REDO));
        assertThat(drawing.segments()).hasSize(2);
        drawing.apply(new InkAction(1, true, List.of()));
        assertThat(drawing.segments()).isEmpty();
        drawing.apply(new InkAction(1, false, List.of(), null, InkEdit.UNDO));
        assertThat(drawing.segments()).hasSize(2);
        drawing.reset();
        assertThat(drawing.sequence()).isZero();
        assertThat(drawing.canUndo()).isFalse();
    }

    @Test void rejectsConflictingActionShapesAndInvalidFill() {
        assertThatThrownBy(() -> drawing.apply(new InkAction(1, true, List.of(line))))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
        var invalidFill = new Segment(1, 2, 3, 4, 0, 2, false, true);
        assertThatThrownBy(() -> drawing.apply(new InkAction(1, false, List.of(invalidFill))))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST));
    }
}
