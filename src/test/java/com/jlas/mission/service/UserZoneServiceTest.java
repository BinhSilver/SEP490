package com.jlas.mission.service;

import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.mission.config.MissionProperties;
import com.jlas.mission.repository.MissionJdbcRepository;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class UserZoneServiceTest {
    private final MissionJdbcRepository jdbc = mock(MissionJdbcRepository.class);
    private final UserZoneService service = new UserZoneService(jdbc,
            new MissionProperties("Asia/Ho_Chi_Minh", 5, 50, 2, 7, 60000, false));

    @Test
    void resolvesSavedZoneAndFallsBackForAbsentOrCorruptValue() {
        when(jdbc.findZone(7L)).thenReturn(Optional.of("Asia/Tokyo"), Optional.empty(), Optional.of("invalid"));
        assertThat(service.zoneOf(7L)).isEqualTo(ZoneId.of("Asia/Tokyo"));
        assertThat(service.zoneOf(7L)).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
        assertThat(service.zoneOf(7L)).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    @Test
    void updateStoresCanonicalZoneAndRejectsInvalidInput() {
        assertThat(service.update(7L, " Asia/Tokyo ")).isEqualTo(ZoneId.of("Asia/Tokyo"));
        verify(jdbc).saveZone(7L, "Asia/Tokyo");
        assertThatThrownBy(() -> service.update(7L, "invalid"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verifyNoMoreInteractions(jdbc);
    }
}
