package com.jlas.learning.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.assessment.repository.SmartTestSkillResultRepository;
import com.jlas.learning.dto.LearningProfileSnapshot;
import com.jlas.learning.dto.LearningResourceCandidate;
import com.jlas.learning.dto.ScheduledLearningResource;
import com.jlas.learning.dto.WeaknessEvidence;
import com.jlas.learning.enums.LearningPhase;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LearningPathPlanGeneratorTest {
    private final AiJsonGenerator ai = mock(AiJsonGenerator.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<SmartTestSkillResultRepository> skills = mock(ObjectProvider.class);
    private final LearningPathPlanGenerator generator = new LearningPathPlanGenerator(ai, skills);
    private final LearningProfileSnapshot profile = new LearningProfileSnapshot(1L, 2L, 3L, "v1", true, true,
            "N5", "N4", "JLPT", 30, List.of(), List.of(), "N5", null);

    private static ScheduledLearningResource lesson(int day, LearningPhase phase) {
        var resource = new LearningResourceCandidate(10L, "Bài " + day, 1L, 1L, Set.of(), "N5", 20, 1, day, null, null, "VOCABULARY");
        return new ScheduledLearningResource(resource, phase, "WEAK_VOCAB", "x", Set.of(), day, day, 20);
    }

    @Test void promptDescribesProfileWeaknessesAndScheduleWithoutLettingAiDecide() throws Exception {
        when(ai.generateJson(anyString(), anyString())).thenReturn(new ObjectMapper().readTree(
                "{\"overview\":\"  Cố lên \",\"phases\":[{\"phase\":\"WARM_UP\",\"strategy\":\" ôn \"},{\"strategy\":\"không có phase\"}],"
                        + "\"extra\":\"bỏ\"}"));
        var narrative = generator.generate(profile,
                List.of(WeaknessEvidence.item("VOCABULARY", "VOCAB:ねこ", 4, 3, "N5")),
                List.of(lesson(1, LearningPhase.WARM_UP), lesson(2, LearningPhase.GOAL_LEARNING)));
        var system = ArgumentCaptor.forClass(String.class);
        var user = ArgumentCaptor.forClass(String.class);
        verify(ai).generateJson(system.capture(), user.capture());
        assertThat(system.getValue()).contains("KHÔNG được bịa nội dung bài học");
        assertThat(user.getValue()).contains("Trình độ kết luận: N5 → mục tiêu: N4", "30 phút/ngày",
                "VOCABULARY [VOCAB:ねこ]: sai 3/4, cấp N5", "Ngày 1 [Khởi động] Bài 1", "Ngày 2 [Mục tiêu] Bài 2");
        assertThat(narrative.get("overview").asText()).isEqualTo("Cố lên");
        assertThat(narrative.get("phases")).hasSize(1);
        assertThat(narrative.get("phases").get(0).get("strategy").asText()).isEqualTo("ôn");
        assertThat(narrative.has("extra")).isFalse();
    }

    @Test void aiFailureOrWrongShapeGivesNoNarrative() throws Exception {
        when(ai.generateJson(anyString(), anyString())).thenReturn(null);
        assertThat(generator.generate(profile, null, null)).isNull();
        when(ai.generateJson(anyString(), anyString())).thenReturn(new ObjectMapper().readTree("[1,2]"));
        assertThat(generator.generate(profile, List.of(), List.of())).isNull();
        when(ai.generateJson(anyString(), anyString())).thenReturn(new ObjectMapper().readTree("{\"phases\":[]}"));
        assertThat(generator.generate(profile, List.of(), List.of())).isNull();
    }

    @Test void missingProfileSkipsTheAiCall() {
        assertThat(generator.generate(null, List.of(), List.of())).isNull();
        verify(ai, never()).generateJson(anyString(), anyString());
    }
}
