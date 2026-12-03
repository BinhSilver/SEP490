package com.jlas.kaiwa.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.kaiwa.dto.FuriganaTokenDto;
import com.jlas.kaiwa.model.ConversationSession;
import com.jlas.kaiwa.model.FreeChatSupport;
import com.jlas.kaiwa.model.Scenario;
import com.jlas.kaiwa.model.ScenarioCompactDefinition;
import com.jlas.kaiwa.service.learning.JapaneseReadingService;
import com.jlas.kaiwa.service.scenario.ScenarioContentService;
import com.jlas.kaiwa.service.understanding.JapaneseChatInputValidator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** JapaneseText, StageFlowSupport, SceneImageSupport, FreeChatSupport and JapaneseChatInputValidator. */
class KaiwaUtilsTest {
    private static final String STAGE = "{\"code\":\"s1\",\"stateCodes\":[\"a\",\"b\",\"c\"],"
            + "\"imageUrls\":[\"/images/scenes/a.png\",\"https://evil.example/x.png\"]}";

    private static ConversationSession session(String stageJson, int cursor) {
        ConversationSession s = new ConversationSession();
        Scenario scenario = new Scenario();
        scenario.setThumbnail("/images/scenarios/cover.webp");
        s.setScenario(scenario);
        if (stageJson != null) {
            s.setStageCode("s1");
            s.setStageDefinitionJson(stageJson);
        }
        s.setStageCursor(cursor);
        return s;
    }

    @Test void japaneseTextDetectsKanjiAndKeepsOnlyKanaReadings() {
        assertThat(JapaneseText.hasKanji("日々")).isTrue();
        assertThat(JapaneseText.hasKanji("ひらがな")).isFalse();
        assertThat(JapaneseText.hasKanji(null)).isFalse();
        assertThat(JapaneseText.hiraganaReading(" ニホンゴ ")).isEqualTo("にほんご");
        assertThat(JapaneseText.hiraganaReading("ｺｰﾋｰ")).isEqualTo("こーひー");
        assertThat(JapaneseText.hiraganaReading("*")).isEmpty();
        assertThat(JapaneseText.hiraganaReading("nihon")).isEmpty();
    }

    @Test void stageRouteAllowsNextOrEarlierStatesOnly() {
        var s = session(STAGE, 1);
        assertThat(StageFlowSupport.permits(s, "b", "c")).isTrue();
        assertThat(StageFlowSupport.permits(s, "b", "a")).isTrue();
        assertThat(StageFlowSupport.permits(s, "b", "x")).isFalse();
        assertThat(StageFlowSupport.permits(s, "a", "b")).isFalse();
        StageFlowSupport.advance(s, "c");
        assertThat(s.getStageCursor()).isEqualTo(2);
        assertThat(StageFlowSupport.atEnd(s)).isTrue();
        StageFlowSupport.advance(s, "a");
        assertThat(s.getStageCursor()).isZero();
        assertThatThrownBy(() -> StageFlowSupport.advance(s, "zz")).isInstanceOf(IllegalStateException.class);

        var free = session(null, 0);
        assertThat(StageFlowSupport.stage(free)).isNull();
        assertThat(StageFlowSupport.permits(free, "x", "y")).isTrue();
        assertThat(StageFlowSupport.atEnd(free)).isFalse();
        StageFlowSupport.advance(free, "x");
        assertThatThrownBy(() -> StageFlowSupport.stage(session("{bad", 0))).isInstanceOf(IllegalStateException.class);
    }

    @Test void sceneImageUsesLocalStepImageThenStateImageThenThumbnail() throws Exception {
        var flow = new ObjectMapper().readValue("{\"initialState\":\"a\",\"states\":["
                + "{\"code\":\"a\",\"imageUrl\":\"/images/scenes/state-a.png\"},"
                + "{\"code\":\"b\",\"imageUrl\":\"/images/scenarios/b-1.webp\"}]}", ScenarioCompactDefinition.class);
        var stage = StageFlowSupport.stage(session(STAGE, 0));
        assertThat(SceneImageSupport.forStep(stage, 0, flow, null)).isEqualTo("/images/scenes/a.png");
        assertThat(SceneImageSupport.forStep(stage, 1, flow, null)).isEqualTo("/images/scenarios/b-1.webp");
        assertThat(SceneImageSupport.forStep(stage, 2, flow, "/images/scenes/cover.png")).isEqualTo("/images/scenes/cover.png");
        assertThat(SceneImageSupport.forStep(stage, 9, flow, "../etc/passwd")).isNull();

        ScenarioContentService content = mock(ScenarioContentService.class);
        var free = session(null, 0);
        when(content.flow(free.getScenario())).thenReturn(Optional.of(flow));
        assertThat(SceneImageSupport.current(free, content)).isEqualTo("/images/scenes/state-a.png");
        free.setCurrentStateCode("zz");
        assertThat(SceneImageSupport.current(free, content)).isEqualTo("/images/scenarios/cover.webp");
    }

    @Test void freeChatIsRecognisedBySlug() {
        Scenario scenario = new Scenario();
        scenario.setSlug(FreeChatSupport.SCENARIO_SLUG);
        ConversationSession s = new ConversationSession();
        s.setScenario(scenario);
        assertThat(FreeChatSupport.isFreeChat(s)).isTrue();
        assertThat(FreeChatSupport.isFreeChat((ConversationSession) null)).isFalse();
        assertThat(FreeChatSupport.isFreeChat(new Scenario())).isFalse();
    }

    @Test void chatInputMustBeJapanese() {
        JapaneseReadingService readings = mock(JapaneseReadingService.class);
        var validator = new JapaneseChatInputValidator(readings);
        validator.validate("こんにちは！");
        validator.validate("JLPT N5 の勉強をしています");
        validator.validate("ラーメン");
        for (String bad : new String[] {null, " ", "hello", "123!", "xin chào です", "あ\u0007"}) {
            assertThatThrownBy(() -> validator.validate(bad)).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AICALL_JAPANESE_REQUIRED));
        }
        when(readings.annotate("日本")).thenReturn(List.of(new FuriganaTokenDto("日本", "にほん")));
        validator.validate("日本");
        when(readings.annotate(anyString())).thenReturn(List.of(new FuriganaTokenDto("日本", "にほん"),
                new FuriganaTokenDto("東京", "とうきょう")));
        assertThatThrownBy(() -> validator.validate("日本東京")).isInstanceOf(ApiException.class);
        when(readings.annotate("猫")).thenReturn(List.of(new FuriganaTokenDto("猫", "*")));
        assertThatThrownBy(() -> validator.validate("猫")).isInstanceOf(ApiException.class);
    }
}
