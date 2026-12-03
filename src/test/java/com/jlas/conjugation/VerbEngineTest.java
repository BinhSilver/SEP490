package com.jlas.conjugation;

import com.jlas.conjugation.VerbCatalog.Verb;
import com.jlas.conjugation.VerbEngine.Form;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VerbEngineTest {
    private static final Verb KAKU = new Verb("kaku", "書く", "かく", "viết", 1, "N5");
    private static final Verb YOMU = new Verb("yomu", "読む", "よむ", "đọc", 1, "N5");
    private static final Verb KAU = new Verb("kau", "買う", "かう", "mua", 1, "N5");
    private static final Verb HANASU = new Verb("hanasu", "話す", "はなす", "nói", 1, "N5");
    private static final Verb IKU = new Verb("iku", "行く", "いく", "đi", 1, "N5");
    private static final Verb ARU = new Verb("aru", "ある", "ある", "có", 1, "N5");
    private static final Verb TABERU = new Verb("taberu", "食べる", "たべる", "ăn", 2, "N5");
    private static final Verb BENKYOU = new Verb("benkyou", "勉強する", "べんきょうする", "học", 3, "N5");
    private static final Verb KURU = new Verb("kuru", "来る", "くる", "đến", 3, "N5");
    private static final Verb DEKIRU = new Verb("dekiru", "できる", "できる", "có thể", 2, "N4");

    @Test void godanFormsFollowTheRowRules() {
        assertThat(VerbEngine.conjugate(KAKU, Form.MASU, false)).isEqualTo("書きます");
        assertThat(VerbEngine.conjugate(KAKU, Form.TE, false)).isEqualTo("書いて");
        assertThat(VerbEngine.conjugate(YOMU, Form.TA, true)).isEqualTo("よんだ");
        assertThat(VerbEngine.conjugate(KAU, Form.NAI, false)).isEqualTo("買わない");
        assertThat(VerbEngine.conjugate(KAU, Form.NAKATTA, false)).isEqualTo("買わなかった");
        assertThat(VerbEngine.conjugate(HANASU, Form.TE, false)).isEqualTo("話して");
        assertThat(VerbEngine.conjugate(KAKU, Form.POTENTIAL, false)).isEqualTo("書ける");
        assertThat(VerbEngine.conjugate(KAKU, Form.VOLITIONAL, false)).isEqualTo("書こう");
        assertThat(VerbEngine.conjugate(KAKU, Form.BA, false)).isEqualTo("書けば");
        assertThat(VerbEngine.conjugate(KAKU, Form.TARA, false)).isEqualTo("書いたら");
        assertThat(VerbEngine.conjugate(KAU, Form.PASSIVE, false)).isEqualTo("買われる");
        assertThat(VerbEngine.conjugate(KAKU, Form.CAUSATIVE_PASSIVE, false)).isEqualTo("書かせられる");
    }

    @Test void exceptionsIkuAruAndIrregularVerbs() {
        assertThat(VerbEngine.conjugate(IKU, Form.TE, false)).isEqualTo("行って");
        assertThat(VerbEngine.conjugate(IKU, Form.TA, false)).isEqualTo("行った");
        assertThat(VerbEngine.conjugate(ARU, Form.NAI, false)).isEqualTo("ない");
        assertThat(VerbEngine.conjugate(ARU, Form.NAKATTA, false)).isEqualTo("なかった");
        assertThat(VerbEngine.conjugate(TABERU, Form.POTENTIAL, false)).isEqualTo("食べられる");
        assertThat(VerbEngine.conjugate(BENKYOU, Form.POTENTIAL, false)).isEqualTo("勉強できる");
        assertThat(VerbEngine.conjugate(KURU, Form.NAI, true)).isEqualTo("こない");
        assertThat(VerbEngine.conjugate(KURU, Form.MASU, false)).isEqualTo("来ます");
        assertThat(VerbEngine.conjugate(KURU, Form.BA, true)).isEqualTo("くれば");
    }

    @Test void unsupportedFormsAreRejected() {
        assertThat(VerbEngine.supports(ARU, Form.POTENTIAL)).isFalse();
        assertThat(VerbEngine.supports(DEKIRU, Form.PASSIVE)).isFalse();
        assertThat(VerbEngine.supports(new Verb("wakaru", "分かる", "わかる", "hiểu", 1, "N5"), Form.POTENTIAL)).isFalse();
        assertThatThrownBy(() -> VerbEngine.conjugate(ARU, Form.VOLITIONAL, false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VerbEngine.conjugate(new Verb("x", "x", "x", "x", 1, "N5"), Form.MASU, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void answersAcceptKanjiKanaRomajiAndShortCausativePassive() {
        assertThat(VerbEngine.correct(KAKU, Form.TE, "書いて")).isTrue();
        assertThat(VerbEngine.correct(KAKU, Form.TE, "かいて")).isTrue();
        assertThat(VerbEngine.correct(KAKU, Form.TE, "カイテ")).isTrue();
        assertThat(VerbEngine.correct(KAKU, Form.TE, " kaite ")).isTrue();
        assertThat(VerbEngine.correct(KAKU, Form.TE, "かきて")).isFalse();
        assertThat(VerbEngine.answers(KAKU, Form.CAUSATIVE_PASSIVE)).contains("書かされる", "かかされる");
        assertThat(VerbEngine.answers(HANASU, Form.CAUSATIVE_PASSIVE)).doesNotContain("話さされる");
    }

    @Test void romajiNormalizationHandlesDoubleConsonantsAndN() {
        assertThat(VerbEngine.normalize("kitte")).isEqualTo("きって");
        assertThat(VerbEngine.normalize("yonda")).isEqualTo("よんだ");
        assertThat(VerbEngine.normalize("kon'ya")).isEqualTo("こんや");
        assertThat(VerbEngine.normalize("shinbun")).isEqualTo("しんぶん");
        assertThat(VerbEngine.normalize("kyou")).isEqualTo("きょう");
        assertThat(VerbEngine.normalize("書く")).isEqualTo("書く");
        assertThat(VerbEngine.normalize(null)).isEmpty();
    }

    @Test void explanationNamesTheRuleThatApplies() {
        assertThat(VerbEngine.explanation(IKU, Form.TE)).startsWith("行く → 行って.").contains("ngoại lệ");
        assertThat(VerbEngine.explanation(TABERU, Form.MASU)).contains("Nhóm 2");
        assertThat(VerbEngine.explanation(KAKU, Form.MASU)).contains("hàng い");
        assertThat(VerbEngine.explanation(BENKYOU, Form.NAI)).contains("nhóm 3");
    }
}
