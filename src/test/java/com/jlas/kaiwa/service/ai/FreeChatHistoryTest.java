package com.jlas.kaiwa.service.ai;

import com.jlas.kaiwa.model.ConversationMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FreeChatHistoryTest {
    private static ConversationMessage msg(String role, String content) {
        ConversationMessage m = new ConversationMessage();
        m.setRole(role);
        m.setContent(content);
        return m;
    }

    @Test void keepsRecentTurnsAndRelevantOlderExchangeWithoutRepeatingTheQuery() {
        List<ConversationMessage> t = new ArrayList<>();
        t.add(msg("user", "猫の名前を決めた"));
        t.add(msg("assistant", "どんな猫ですか"));
        t.add(msg("user", "天気はどう"));
        t.add(msg("assistant", "晴れです"));
        for (int i = 0; i < 12; i++) t.add(msg(i % 2 == 0 ? "user" : "assistant", "話" + i));
        t.add(msg("user", "猫の名前は"));

        var out = FreeChatHistory.select(t, "猫の名前は");
        assertThat(out).hasSize(14);
        assertThat(out.get(0)).isEqualTo(Map.of("role", "user", "content", "猫の名前を決めた"));
        assertThat(out.get(1)).isEqualTo(Map.of("role", "assistant", "content", "どんな猫ですか"));
        assertThat(out).extracting(m -> m.get("content")).doesNotContain("天気はどう", "猫の名前は");
        assertThat(out.getLast().get("content")).isEqualTo("話11");
    }

    @Test void dropsMessagesThatWouldExceedTheRecentCharacterBudget() {
        var t = List.of(msg("user", "あ".repeat(6000)), msg("assistant", "短い"));
        assertThat(FreeChatHistory.select(t, "質問")).extracting(m -> m.get("content")).containsExactly("短い");
        assertThat(FreeChatHistory.select(List.of(), "質問")).isEmpty();
    }
}
