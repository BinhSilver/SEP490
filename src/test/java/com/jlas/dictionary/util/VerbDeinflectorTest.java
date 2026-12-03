package com.jlas.dictionary.util;

import com.jlas.dictionary.util.VerbDeinflector.Candidate;
import com.jlas.dictionary.util.VerbDeinflector.Form;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VerbDeinflectorTest {
    private static List<String> terms(String query) {
        return VerbDeinflector.deinflect(query).stream().map(Candidate::term).toList();
    }

    private static Candidate find(String query, String term) {
        return VerbDeinflector.deinflect(query).stream().filter(c -> c.term().equals(term)).findFirst().orElseThrow();
    }

    @Test void politeAndTeFormsGoBackToDictionaryForm() {
        assertThat(terms("食べました")).contains("食べる");
        assertThat(find("食べました", "食べる").forms()).contains(Form.V1);
        assertThat(terms("書いて")).contains("書く");
        assertThat(find("読んでいる", "読む").forms()).contains(Form.V5);
        assertThat(terms("話しませんでした")).contains("話す");
    }

    @Test void ikuIsTriedBeforeOuForItsTaForm() {
        var candidates = terms("行った");
        assertThat(candidates).contains("行く", "行う");
        assertThat(candidates.indexOf("行く")).isLessThan(candidates.indexOf("行う"));
    }

    @Test void suruKuruAndIAdjectives() {
        assertThat(find("勉強しました", "勉強する").forms()).contains(Form.VS);
        assertThat(find("勉強しました", "勉強").forms()).contains(Form.VS);
        assertThat(find("きます", "くる").forms()).contains(Form.VK);
        assertThat(find("高くない", "高い").forms()).contains(Form.ADJ_I);
        assertThat(find("高かった", "高い").forms()).contains(Form.ADJ_I);
        assertThat(terms("食べたい")).contains("食べる");
    }

    @Test void kanjiEndingQueriesDoNotGrowFakeVerbs() {
        assertThat(terms("学校")).doesNotContain("学校る");
        assertThat(VerbDeinflector.deinflect(null)).isEmpty();
        assertThat(VerbDeinflector.deinflect("")).isEmpty();
        assertThat(terms("食べる")).doesNotContain("食べる");
    }

    @Test void partOfSpeechCodesMatchJmdictTags() {
        assertThat(Form.V5.matchesPartOfSpeech("v5k")).isTrue();
        assertThat(Form.V1.matchesPartOfSpeech("v1-s")).isTrue();
        assertThat(Form.VS.matchesPartOfSpeech("vs-i")).isTrue();
        assertThat(Form.ADJ_I.matchesPartOfSpeech("adj-ix")).isTrue();
        assertThat(Form.V1.matchesPartOfSpeech("v5")).isFalse();
        assertThat(Form.TE.matchesPartOfSpeech("v1")).isFalse();
        assertThat(Form.V1.matchesPartOfSpeech(null)).isFalse();
    }
}
