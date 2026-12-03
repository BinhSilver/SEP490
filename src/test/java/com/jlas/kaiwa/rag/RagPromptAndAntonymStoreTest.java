package com.jlas.kaiwa.rag;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** RagPromptComposer and TutorAntonymStore. */
class RagPromptAndAntonymStoreTest {
    private static RagRetriever.Context context() {
        var kanji = new RagLexiconLookup.KanjiEntry(1, "駅", "DỊCH", "nhà ga", "N5", List.of("エキ"), List.of());
        var word = new RagLexiconLookup.WordEntry(2, "駅員", "えきいん", null, "noun", null, List.of("Ví dụ: 駅員に聞く"));
        var grammar = new RagRetriever.Passage("p1", 0.9, "JLPT_GRAMMAR", "〜てください", "Dùng để nhờ.", Map.of("level", "N5"));
        var book = new RagRetriever.Passage("p2", 0.5, "TEXTBOOK", "Bài 3", "Nội dung.",
                Map.of("textbook", "Minna", "lesson", "Bài 3", "jlpt_level", "N5"));
        return new RagRetriever.Context(List.of(grammar, book), new RagLexiconLookup.Result(List.of(word), List.of(kanji)));
    }

    @Test void promptNumbersDictionaryAndPassageSources() {
        String prompt = RagPromptComposer.systemPrompt(context(), List.of(new RomajiKana.Hint("eki", "えき")));
        assertThat(prompt).startsWith(RagPromptComposer.BASE);
        assertThat(prompt).contains("\"eki\" = えき");
        assertThat(prompt).contains("[D1] Kanji 駅 | Hán Việt: DỊCH | On: エキ | Kun: - | Nghĩa: nhà ga | N5");
        assertThat(prompt).contains("[D2] Từ 駅員 (えきいん) | Nghĩa: - | Loại: noun\n    Ví dụ: 駅員に聞く");
        assertThat(prompt).contains("[S1] Lộ trình JLPT N5 · Ngữ pháp\nDùng để nhờ.");
        assertThat(prompt).contains("[S2] Minna › Bài 3 · N5");

        var empty = new RagRetriever.Context(List.of(), new RagLexiconLookup.Result(List.of(), List.of()));
        assertThat(RagPromptComposer.systemPrompt(empty)).endsWith("NGUỒN:\n(không có nguồn phù hợp)\n");
        var onlyWords = new RagRetriever.Context(List.of(), context().lexicon());
        assertThat(RagPromptComposer.systemPrompt(onlyWords)).contains("[S] (không có đoạn giáo trình nào khớp câu hỏi)");
    }

    @Test void citationsFollowTheSameNumbering() {
        assertThat(RagPromptComposer.citations(context())).containsExactly(
                new RagPromptComposer.Citation("D1", "KANJI", "駅", "Hán Việt: DỊCH"),
                new RagPromptComposer.Citation("D2", "WORD", "駅員 (えきいん)", "-"),
                new RagPromptComposer.Citation("S1", "JLPT_GRAMMAR", "〜てください", "Lộ trình JLPT N5 · Ngữ pháp"),
                new RagPromptComposer.Citation("S2", "TEXTBOOK", "Bài 3", "Minna › Bài 3 · N5"));
    }

    @SuppressWarnings("unchecked")
    @Test void antonymStoreCountsAsksAndTreatsMissingTableAsEmpty() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var store = new TutorAntonymStore(jdbc);
        var saved = new TutorAntonymStore.Saved("APPROVED", new RagLexiconLookup.WordEntry(3, "寒い", "さむい", "lạnh", null, "N5"));
        when(jdbc.query(anyString(), any(RowMapper.class), eq(7L))).thenReturn(List.of(saved));
        assertThat(store.find(7L)).contains(saved);
        assertThat(saved.approved()).isTrue();
        assertThat(saved.rejected()).isFalse();
        verify(jdbc).update(contains("ask_count + 1"), eq(7L));

        when(jdbc.query(anyString(), any(RowMapper.class), eq(8L))).thenReturn(List.of());
        assertThat(store.find(8L)).isEmpty();
        verify(jdbc, never()).update(contains("ask_count + 1"), eq(8L));

        when(jdbc.query(anyString(), any(RowMapper.class), eq(9L))).thenThrow(new DataAccessResourceFailureException("no table"));
        assertThat(store.find(9L)).isEmpty();

        store.save(7L, 3L, "m");
        verify(jdbc).update(contains("INSERT IGNORE"), eq(7L), eq(3L), eq("m"));
        doThrow(new DataAccessResourceFailureException("no table")).when(jdbc).update(contains("INSERT IGNORE"), any(Object[].class));
        store.save(7L, null, "m");
    }
}
