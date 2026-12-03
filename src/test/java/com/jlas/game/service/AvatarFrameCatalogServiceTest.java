package com.jlas.game.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.game.repository.AvatarFrameCatalogRepository;
import com.jlas.game.util.AvatarFrameCatalog.Frame;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AvatarFrameCatalogServiceTest {
    @Mock AvatarFrameCatalogRepository repository;
    AvatarFrameCatalogService service;

    @BeforeEach void setUp() { service = new AvatarFrameCatalogService(repository); }

    private Frame frame(boolean active, boolean deleted) {
        return new Frame(7, "frame-cosmic", "Cosmic", "", 400,
                "/images/avatar-frames/cosmic.webp", "cosmic", "cosmic", "Cosmic", null, 1, active, deleted);
    }

    @Test void cachesRowsButHidesDeletedAndKeepsInactivePurchasesVisible() {
        when(repository.all()).thenReturn(List.of(frame(false, false), frame(false, true)));
        assertThat(service.all()).containsExactly(frame(false, false));
        assertThat(service.adminAll()).hasSize(2);
        assertThat(service.unlocking("cosmic")).hasSize(1);
        verify(repository).all();
    }

    @Test void missingAndInvalidInputsHaveExactErrorCodes() {
        when(repository.all()).thenReturn(List.of(frame(true, false)));
        assertThatThrownBy(() -> service.require("missing"))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        var invalid = new AvatarFrameCatalogService.FrameInput("frame-new", "New", "", 1,
                "/outside/new.webp", "cosmic", 2, true);
        assertThatThrownBy(() -> service.create(invalid))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        var renamed = new AvatarFrameCatalogService.FrameInput("frame-new", "New", "", 1,
                "/images/avatar-frames/new.webp", "cosmic", 2, true);
        assertThatThrownBy(() -> service.update("frame-cosmic", renamed))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test void purchasedFrameCannotBeDeleted() {
        when(repository.all()).thenReturn(List.of(frame(true, false)));
        when(repository.owners("frame-cosmic")).thenReturn(1);
        assertThatThrownBy(() -> service.delete("frame-cosmic"))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        verify(repository, never()).delete(anyString());
    }

    @Test void duplicateCreationMapsToConflict() {
        doThrow(new DuplicateKeyException("duplicate")).when(repository).create(any());
        var input = new AvatarFrameCatalogService.FrameInput("frame-new", " New ", "", 1,
                "/images/avatar-frames/new.webp", "cosmic", 2, true);
        assertThatThrownBy(() -> service.create(input))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
    }
}
