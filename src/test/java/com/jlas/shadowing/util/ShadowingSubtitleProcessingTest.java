package com.jlas.shadowing.util;

import com.jlas.shadowing.dto.SubtitleDto;
import com.jlas.shadowing.util.youtube.SubtitleParser;
import com.jlas.shadowing.util.youtube.ThemeSongDetector;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** ThemeSongDetector, LibrarySearch, SubtitleSegmenter and SubtitleParser. */
class ShadowingSubtitleProcessingTest {
    private static SubtitleDto cue(String text, double start, double end) {
        SubtitleDto d = new SubtitleDto();
        d.setText(text);
        d.setStartTime(start);
        d.setEndTime(end);
        return d;
    }

    private static String ts(double s) {
        int h = (int) (s / 3600), m = (int) (s % 3600 / 60);
        return String.format(Locale.ROOT, "%02d:%02d:%06.3f", h, m, s % 60);
    }

    private static String vttBlock(double start, double end, String text) {
        return ts(start) + " --> " + ts(end) + "\n" + text + "\n\n";
    }

    // ---- theme songs ----

    private static String episode(int musicBlocks, double firstStart, double videoEnd) {
        StringBuilder vtt = new StringBuilder("WEBVTT\n\n");
        for (int i = 0; i < musicBlocks; i++) {
            double s = firstStart + i * 7;
            vtt.append(vttBlock(s, s + 6.5, "[音楽]"));
        }
        vtt.append(vttBlock(videoEnd - 3, videoEnd, "おわり"));
        return vtt.toString();
    }

    @Test void openingSongIsDetectedFromMusicBlocksAndItsCuesDropped() {
        var songs = ThemeSongDetector.detect(episode(12, 10, 1400));
        assertThat(songs).singleElement().satisfies(s -> {
            assertThat(s.kind()).isEqualTo("OP");
            assertThat(s.start()).isEqualTo(10);
            assertThat(s.end()).isCloseTo(93.5, within(1e-9));
        });
        var kept = ThemeSongDetector.dropSongCues(List.of(cue("歌", 20, 22), cue("台詞", 92, 100), cue("後", 200, 202),
                cue("時間なし", 0, 0)), songs);
        assertThat(kept).extracting(SubtitleDto::getText).containsExactly("台詞", "後", "時間なし");

        var ending = ThemeSongDetector.detect(episode(12, 1300, 1400));
        assertThat(ending).singleElement().extracting(ThemeSongDetector.Interval::kind).isEqualTo("ED");
    }

    @Test void shortVideosFewBlocksAndMidEpisodeMusicAreNotSongs() {
        assertThat(ThemeSongDetector.detect(episode(12, 10, 100))).isEmpty();
        assertThat(ThemeSongDetector.detect(episode(5, 10, 1400))).isEmpty();
        assertThat(ThemeSongDetector.detect(episode(12, 600, 1400))).isEmpty();
        assertThat(ThemeSongDetector.detect(null)).isEmpty();
        List<SubtitleDto> cues = List.of(cue("a", 0, 1));
        assertThat(ThemeSongDetector.dropSongCues(cues, List.of())).isSameAs(cues);
    }

    // ---- library search ----

    @Test void searchMatchesWholeWordsAndFoldsDiacriticsOnlyWhenTypedWithout() {
        assertThat(LibrarySearch.of(" ")).isNull();
        assertThat(LibrarySearch.of("!!")).isNull();
        var ga = LibrarySearch.of("ga");
        assertThat(ga.score("Gặp bạn ở ga tàu", List.of(), List.of())).isPositive();
        assertThat(ga.score("Gặp bạn", List.of(), List.of())).isZero();
        assertThat(LibrarySearch.of("gà").score("ga tàu", List.of(), List.of())).isZero();
        assertThat(LibrarySearch.of("gà").score("con gà", List.of(), List.of())).isPositive();
    }

    @Test void searchTreatsKatakanaHiraganaAndRomajiAsOneWord() {
        assertThat(LibrarySearch.of("コーヒー").score("こーひーを飲む", null, null)).isPositive();
        var romaji = LibrarySearch.of("arigatou");
        assertThat(romaji.terms()).contains("arigatou", "ありがとう");
        assertThat(romaji.score("", List.of(), List.of("ありがとうございます"))).isPositive();
        assertThat(LibrarySearch.of("toi").terms()).containsExactly("toi");
    }

    @Test void searchRanksWholePhraseAndTitleAboveScatteredWords() {
        var s = LibrarySearch.of("ga tau");
        int phraseInTitle = s.score("Ga tàu Tokyo", List.of(), List.of());
        int scattered = s.score("Tàu đến ga", List.of(), List.of());
        int onlyText = s.score("Khác", List.of(), List.of("ga tàu"));
        assertThat(phraseInTitle).isGreaterThan(scattered).isGreaterThan(onlyText);
        assertThat(s.score("x", List.of("ga tàu"), List.of())).isPositive();
    }

    // ---- segmenter ----

    @Test void longCuesAreSplitIntoTimedPartsAtSentenceEnds() {
        String text = "今日はとても良い天気ですね。" + "明日は雨が降るかもしれないので傘を持っていきましょう。" + "それではまた会いましょう。";
        var parts = SubtitleSegmenter.splitLongCues(List.of(cue(text, 0, 12)));
        assertThat(parts).hasSizeGreaterThan(1);
        assertThat(parts).allSatisfy(p -> assertThat(p.getText().codePointCount(0, p.getText().length()))
                .isLessThanOrEqualTo(SubtitleSegmenter.MAX_CODE_POINTS));
        assertThat(String.join("", parts.stream().map(SubtitleDto::getText).toList())).isEqualTo(text);
        assertThat(parts.getFirst().getStartTime()).isZero();
        assertThat(parts.getLast().getEndTime()).isEqualTo(12);
        for (int i = 1; i < parts.size(); i++) {
            assertThat(parts.get(i).getStartTime()).isGreaterThanOrEqualTo(parts.get(i - 1).getStartTime());
        }
        assertThat(SubtitleSegmenter.splitLongCues(null)).isEmpty();
    }

    @Test void heldCuesAreTrimmedAndShortCuesStretchedOrMerged() {
        var held = SubtitleSegmenter.splitLongCues(List.of(cue("はい", 0, 40)));
        assertThat(held.getFirst().getEndTime()).isCloseTo(2 * 0.25 + 1.5, within(1e-9));

        var stretched = SubtitleSegmenter.ensureMinimumDuration(List.of(cue("あ", 5, 5.4), cue("次の台詞です", 8, 10)));
        assertThat(stretched.getFirst().getEndTime() - stretched.getFirst().getStartTime()).isCloseTo(1.0, within(1e-9));
        assertThat(stretched.getFirst().getStartTime()).isEqualTo(5);

        var merged = SubtitleSegmenter.ensureMinimumDuration(List.of(cue("前の台詞", 0, 2), cue("ね", 2, 2.3), cue("後の長い台詞です", 2.3, 6)));
        assertThat(merged).extracting(SubtitleDto::getText).containsExactly("前の台詞ね", "後の長い台詞です");
        assertThat(merged.getFirst().getEndTime()).isEqualTo(2.3);
    }

    // ---- parser ----

    @Test void vttCuesAreParsedCleanedAndShortFragmentsMerged(@TempDir Path dir) throws Exception {
        String vtt = "﻿WEBVTT\n\nNOTE comment\n\n1\n00:00:01.000 --> 00:00:03.500 align:start\n今日は\n良い天気です\n\n"
                + "00:05.000 --> 00:07,000\n[拍手]\n\n"
                + "00:00:08.000 --> 00:00:09.200\nはい\n00:00:09.200 --> 00:00:11.000\nそうですね\n\n"
                + "00:00:20.000 --> 00:00:19.000\n逆\n";
        Path file = dir.resolve("a.vtt");
        Files.writeString(file, vtt, StandardCharsets.UTF_8);
        var cues = SubtitleParser.parseVtt(file);
        assertThat(cues).extracting(SubtitleDto::getText).containsExactly("今日は 良い天気です", "はいそうですね");
        assertThat(cues.getFirst().getStartTime()).isEqualTo(1.0);
        assertThat(cues.getLast().getEndTime()).isEqualTo(11.0);
        assertThat(SubtitleParser.parseVttContent(" ")).isEmpty();
    }

    @Test void rollingAutoCaptionsAreCollapsedWithoutRepeatingText() {
        var rolling = List.of(cue("今日は", 0, 2), cue("今日は良い天気", 2, 4), cue("良い天気ですね", 4, 6));
        var out = SubtitleParser.collapseRollingCaptions(rolling);
        String joined = String.join("", out.stream().map(SubtitleDto::getText).toList());
        assertThat(joined).contains("今日は").contains("良い天気");
        assertThat(joined.indexOf("今日は")).isEqualTo(joined.lastIndexOf("今日は"));
        assertThat(SubtitleParser.collapseRollingCaptions(null)).isNull();
    }
}
