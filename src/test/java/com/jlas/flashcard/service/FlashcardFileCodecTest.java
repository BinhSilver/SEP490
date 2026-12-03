package com.jlas.flashcard.service;

import com.jlas.flashcard.service.FlashcardFileCodec.CardRow;
import com.jlas.flashcard.service.FlashcardFileCodec.Format;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class FlashcardFileCodecTest {
    private final FlashcardFileCodec codec = new FlashcardFileCodec();

    @Test
    void formatRecognizesCaseAndTsvAliasButRejectsUnknownExtensions() {
        assertThat(Format.ofFilename("deck.CSV")).isEqualTo(Format.CSV);
        assertThat(Format.of(" tXt ")).isEqualTo(Format.TXT);
        assertThat(Format.of("tsv")).isEqualTo(Format.TXT);
        assertBadRequest(() -> Format.ofFilename("deck.exe"));
    }

    @Test
    void csvRoundTripPreservesJapaneseQuotesCommasAndNewlines() {
        byte[] file = codec.write(List.of(new CardRow("日,本", "に\"ほん", "line\nnext", "Nhật")), Format.CSV);
        assertThat(file).startsWith((byte) 0xef, (byte) 0xbb, (byte) 0xbf);
        assertThat(codec.toImportText("cards.csv", file)).isEqualTo("日,本\tに\"ほん\tline next\tNhật");
    }

    @Test
    void csvExportGuardsSpreadsheetFormulasAndImportRestoresOriginalValues() {
        byte[] file = codec.write(List.of(new CardRow("=1+1", "+SUM(A1)", "@user", "-1")), Format.CSV);
        assertThat(new String(file, StandardCharsets.UTF_8)).contains("'=1+1", "'+SUM(A1)", "'@user", "'-1");
        assertThat(codec.toImportText("cards.csv", file)).isEqualTo("=1+1\t+SUM(A1)\t@user\t-1");
    }

    @Test
    void threeColumnExportAndLegacyHeaderImportKeepTheirLayouts() {
        byte[] file = codec.write(List.of(new CardRow("日本", "にほん", "Japan", "ignored")), Format.CSV, false);
        assertThat(codec.toImportText("cards.csv", file)).isEqualTo("日本\tにほん\tJapan");
        String legacy = "front,back,han viet\r\nabc,def,ghi\r\n";
        assertThat(codec.toImportText("legacy.csv", legacy.getBytes(StandardCharsets.UTF_8))).isEqualTo("abc\tdef\tghi");
    }

    @Test
    void txtNormalizesLineEndingsAndPreservesFreeFormSyntax() {
        byte[] file = "\uFEFF  日本 - にほん : Japan\r\n  学校 - がっこう : school  \r\n".getBytes(StandardCharsets.UTF_8);
        assertThat(codec.toImportText("cards.txt", file)).isEqualTo("日本 - にほん : Japan\n  学校 - がっこう : school");
    }

    @Test
    void xlsxRoundTripPreservesFourFields() {
        byte[] file = codec.write(List.of(new CardRow("学校", "がっこう", "school", "Học hiệu")), Format.XLSX);
        assertThat(codec.toImportText("cards.xlsx", file)).isEqualTo("学校\tがっこう\tschool\tHọc hiệu");
    }

    @Test
    void emptyOversizeTooManyRowsAndMalformedExcelAreRejected() {
        assertBadRequest(() -> codec.toImportText("empty.csv", new byte[0]));
        assertBadRequest(() -> codec.toImportText("large.csv", new byte[(int) FlashcardFileCodec.MAX_IMPORT_BYTES + 1]));
        assertBadRequest(() -> codec.toImportText("many.txt", "a\n".repeat(FlashcardFileCodec.MAX_IMPORT_ROWS + 1)
                .getBytes(StandardCharsets.UTF_8)));
        assertBadRequest(() -> codec.toImportText("bad.xlsx", "not a workbook".getBytes(StandardCharsets.UTF_8)));
    }

    private static void assertBadRequest(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
