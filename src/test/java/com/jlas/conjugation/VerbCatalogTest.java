package com.jlas.conjugation;

import com.jlas.conjugation.VerbCatalog.Context;
import com.jlas.conjugation.VerbCatalog.Data;
import com.jlas.conjugation.VerbCatalog.Verb;
import com.jlas.conjugation.VerbEngine.Form;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class VerbCatalogTest {
    private final VerbPracticeCatalogVerbRepository verbs = mock(VerbPracticeCatalogVerbRepository.class);
    private final VerbPracticeCatalogContextRepository contexts = mock(VerbPracticeCatalogContextRepository.class);
    private final VerbCatalog catalog = new VerbCatalog(verbs, contexts);

    private static final Verb KAKU = new Verb("kaku", "書く", "かく", "viết", 1, "N5");

    private void rejects(Data data, String message) {
        assertThatThrownBy(() -> catalog.replace(data, 1L)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(message);
    }

    @Test void emptyDatabaseCatalogExplainsHowToSeedIt() {
        assertThatThrownBy(catalog::verbs).isInstanceOf(IllegalStateException.class).hasMessageContaining("seed_data_verb_practice");
    }

    @Test void replaceValidatesVerbsAndContextsBeforeWriting() {
        rejects(new Data(List.of(), List.of()), "ít nhất một động từ");
        rejects(new Data(List.of(new Verb("Bad Id", "書く", "かく", "viết", 1, "N5")), List.of()), "không hợp lệ");
        rejects(new Data(List.of(new Verb("x", "見る", "みる", "xem", 2, "N9")), List.of()), "không hợp lệ");
        rejects(new Data(List.of(new Verb("x", "会う", "あう", "gặp", 2, "N5")), List.of()), "nhóm 2 phải kết thúc bằng る");
        rejects(new Data(List.of(new Verb("x", "見る", "みる", "xem", 3, "N5")), List.of()), "nhóm 3");
        rejects(new Data(List.of(new Verb("x", "x", "かな", "x", 1, "N5")), List.of()), "Đuôi đọc");
        rejects(new Data(List.of(KAKU, KAKU), List.of()), "Trùng mã");
        rejects(new Data(List.of(KAKU, new Verb("kaku2", "書く", "かく", "viết", 1, "N5")), List.of()), "Trùng cách viết");
        rejects(new Data(List.of(KAKU), List.of(new Context("c1", "kaku", Form.TE, "手紙を___", "x"),
                new Context("c1", "kaku", Form.TE, "手紙を___", "x"))), "Trùng mã câu");
        rejects(new Data(List.of(KAKU), List.of(new Context("c1", "kaku", Form.TE, "no blank", "x"))), "Câu ngữ cảnh");
        rejects(new Data(List.of(KAKU), List.of(new Context("c1", "other", Form.TE, "___", "x"))), "Câu ngữ cảnh");
        rejects(new Data(List.of(new Verb("aru", "ある", "ある", "có", 1, "N5")),
                List.of(new Context("c1", "aru", Form.POTENTIAL, "___", "x"))), "Câu ngữ cảnh");
        rejects(null, "không được để trống");
        verify(verbs, never()).saveAllAndFlush(anyList());
    }

    @Test void validReplacementIsPersistedAndServed() {
        var context = new Context("c1", "kaku", Form.TE, "手紙を___ください", "Hãy viết thư");
        var metadata = catalog.replace(new Data(List.of(KAKU), List.of(context)), 9L);
        assertThat(metadata.updatedBy()).isEqualTo(9L);
        verify(contexts).deleteAllInBatch();
        verify(verbs).saveAllAndFlush(anyList());
        assertThat(catalog.verb("kaku")).isEqualTo(KAKU);
        assertThat(catalog.context("c1")).isEqualTo(context);
        assertThat(catalog.context(null)).isNull();
        assertThatThrownBy(() -> catalog.verb("missing")).isInstanceOf(NullPointerException.class);
    }
}
