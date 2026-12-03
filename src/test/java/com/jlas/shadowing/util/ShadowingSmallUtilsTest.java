package com.jlas.shadowing.util;

import com.jlas.shadowing.dto.SubtitleDto;
import com.jlas.shadowing.model.Video;
import com.jlas.shadowing.util.youtube.SubtitleAligner;
import com.jlas.shadowing.util.youtube.YoutubeUrlValidator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Small shadowing helpers: null checks, ownership, filters, moderation state, age ratings, popularity, YouTube, subtitles. */
class ShadowingSmallUtilsTest {
    private static SubtitleDto cue(String text, double start, double end) {
        SubtitleDto d = new SubtitleDto();
        d.setText(text);
        d.setStartTime(start);
        d.setEndTime(end);
        return d;
    }

    @Test void nullSafeAndOwnership() {
        assertThatThrownBy(() -> NullSafe.longId(null)).isInstanceOf(NullPointerException.class).hasMessage("id");
        assertThat(NullSafe.str("a")).isEqualTo("a");
        Video v = new Video();
        v.setOwnerId(5L);
        assertThat(VideoOwnership.isOwner(v, 5L)).isTrue();
        assertThat(VideoOwnership.isOwner(v, 6L)).isFalse();
        assertThat(VideoOwnership.isOwner(null, 5L)).isFalse();
        assertThat(VideoOwnership.isOwner(v, null)).isFalse();
    }

    @Test void libraryFiltersSplitValuesAndSortUnknownDurationsLast() {
        assertThat(LibraryFilters.values(" N5, n4 ,,N5")).containsExactly("n5", "n4");
        assertThat(LibraryFilters.values(" ")).isEmpty();
        List<Double> durations = new ArrayList<>(java.util.Arrays.asList(null, 30.0, 0.0, 10.0, Double.NaN));
        durations.sort(LibraryFilters.duration(d -> d, false));
        assertThat(durations.subList(0, 2)).containsExactly(10.0, 30.0);
        durations.sort(LibraryFilters.duration(d -> d, true));
        assertThat(durations.subList(0, 2)).containsExactly(30.0, 10.0);
    }

    @Test void moderationStateAndAgeRatings() {
        assertThat(ShadowingModerationState.isRemoved("removed")).isTrue();
        assertThat(ShadowingModerationState.isLocked("reported")).isTrue();
        assertThat(ShadowingModerationState.isLocked("ACTIVE")).isFalse();
        assertThat(ShadowingModerationState.isLocked(null)).isFalse();

        assertThat(VideoAgeRatings.parse(0)).isNull();
        assertThat(VideoAgeRatings.parse(16)).isEqualTo(16);
        assertThatThrownBy(() -> VideoAgeRatings.parse(12)).isInstanceOf(IllegalArgumentException.class);
        assertThat(VideoAgeRatings.fromYoutubeAgeLimit(17)).isEqualTo(16);
        assertThat(VideoAgeRatings.fromYoutubeAgeLimit(0)).isNull();
        assertThat(VideoAgeRatings.stricter(13, 18)).isEqualTo(18);
        assertThat(VideoAgeRatings.stricter(null, 13)).isEqualTo(13);
        assertThat(VideoAgeRatings.stricter(16, null)).isEqualTo(16);
    }

    @Test void popularityBlendsBayesianRatingWithCappedViews() {
        assertThat(LibraryPopularity.p95(new double[0])).isEqualTo(1);
        assertThat(LibraryPopularity.p95(new double[] {0, 0})).isEqualTo(1);
        var caps = LibraryPopularity.caps(List.of(
                new LibraryPopularity.Metrics(5, 100, 1000, 100),
                new LibraryPopularity.Metrics(1, 1, 10, 0)));
        // no ratings → prior 4/5; views at the cap → full view score
        double unrated = LibraryPopularity.score(new LibraryPopularity.Metrics(Double.NaN, 0, 0, 0), caps);
        assertThat(unrated).isCloseTo(0.65 * 0.8, within(1e-9));
        double top = LibraryPopularity.score(new LibraryPopularity.Metrics(5, 1_000_000, 100_000, 100_000), caps);
        assertThat(top).isCloseTo(1.0, within(1e-4));
        var good = new LibraryPopularity.Metrics(5, 50, 100, 10);
        var bad = new LibraryPopularity.Metrics(1, 50, 100, 10);
        assertThat(Comparator.comparingDouble((LibraryPopularity.Metrics m) -> LibraryPopularity.score(m, caps))
                .compare(good, bad)).isPositive();
    }

    @Test void youtubeUrlsAreRecognisedAndNormalised() {
        assertThat(YoutubeUrlValidator.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=3")).contains("dQw4w9WgXcQ");
        assertThat(YoutubeUrlValidator.extractVideoId("https://www.youtube.com/shorts/abcdefghijk")).contains("abcdefghijk");
        assertThat(YoutubeUrlValidator.extractVideoId("https://youtube.com/watch?list=1")).isEmpty();
        assertThat(YoutubeUrlValidator.normalizeWatchUrl(" https://www.youtube.com/embed/abcdefghijk "))
                .isEqualTo("https://www.youtube.com/watch?v=abcdefghijk");
        assertThatThrownBy(() -> YoutubeUrlValidator.normalizeWatchUrl("https://vimeo.com/1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> YoutubeUrlValidator.requireValid("https://vimeo.com/1")).hasMessageContaining("YouTube hợp lệ");
        assertThatThrownBy(() -> YoutubeUrlValidator.requireValid("https://youtube.com/")).hasMessageContaining("ID video");
        YoutubeUrlValidator.requireValid("https://youtu.be/abcdefghijk");
    }

    @Test void translationsAttachByLargestTimeOverlap() {
        var ja = List.of(cue("こんにちは", 0, 2), cue("さようなら", 5, 6));
        SubtitleAligner.attachTranslations(ja, List.of(cue("Xin chào", 1.5, 3), cue(" Chào bạn ", 0, 1.8), cue(" ", 5, 6)));
        assertThat(ja.get(0).getTranslation()).isEqualTo("Chào bạn");
        assertThat(ja.get(1).getTranslation()).isNull();
        SubtitleAligner.attachTranslations(null, List.of());
    }

    @Test void qualityComparatorScoresTranscriptAroundTheCue() {
        assertThat(SubtitleQualityComparator.similarity("こんにちは。", "こんにちは")).isEqualTo(1d);
        assertThat(SubtitleQualityComparator.similarity("abcd", "abcf")).isCloseTo(0.75, within(1e-9));
        assertThat(SubtitleQualityComparator.similarity("", "a")).isZero();
        var cmp = SubtitleQualityComparator.compare(cue("おはよう ございます", 10, 12),
                List.of(cue("おはよう", 9.6, 10.5), cue("ございます", 11, 12), cue("遠い", 20, 21)), 0.5);
        assertThat(cmp.transcriptionText()).isEqualTo("おはよう ございます");
        assertThat(cmp.similarityScore()).isEqualTo(1d);
        assertThat(SubtitleQualityComparator.compare(cue(" ", 0, 1), null, 0)).isEqualTo(
                new SubtitleQualityComparator.Comparison(0d, ""));
    }

    @Test void subtitleTextCleansSoundTagsScreamsAndReadings() {
        assertThat(SubtitleText.cleanImportedCue("[拍手] こんにちは ♪")).isEqualTo("こんにちは");
        assertThat(SubtitleText.cleanImportedCue("(Music)")).isEmpty();
        assertThat(SubtitleText.cleanImportedCue("あああああああ！")).isEmpty();
        assertThat(SubtitleText.cleanImportedCue("すごーーーーーい")).isEqualTo("すごーーーい");
        assertThat(SubtitleText.cleanImportedCue("（田中）今日は")).isEqualTo("今日は");
        assertThat(SubtitleText.cleanImportedCue("＜はい＞ーーー")).isEqualTo("はい");
        assertThat(SubtitleText.cleanImportedCue(null)).isEmpty();
        assertThat(SubtitleText.tidyAssembledCue(" ねねねねねね ")).isEmpty();
        assertThat(SubtitleText.hasRepeatedRun("あああ")).isTrue();
        assertThat(SubtitleText.hasRepeatedRun("ーーー")).isFalse();
        assertThat(SubtitleText.hasLatinInJapanese("今日はOK")).isTrue();
        assertThat(SubtitleText.hasLatinInJapanese("OK")).isFalse();
        assertThat(SubtitleText.normalizeJapanese("、 こんにちは ")).isEqualTo("こんにちは");
        assertThat(SubtitleText.sanitizeAiField(" 。…はい")).isEqualTo("はい");
        assertThat(SubtitleText.stripLeadingSentencePunctuation(null)).isEmpty();
    }

    @Test void languageDetectorSeparatesJapaneseChineseAndLatin() {
        assertThat(JapaneseLanguageDetector.inspect("今日はいい天気です").japanese()).isTrue();
        assertThat(JapaneseLanguageDetector.inspect("我们今天学习中文").nonJapanese()).isTrue();
        assertThat(JapaneseLanguageDetector.inspect("Hello world, how are you").nonJapanese()).isTrue();
        assertThat(JapaneseLanguageDetector.inspect("123 !!").isUnknown()).isTrue();
        assertThat(JapaneseLanguageDetector.inspect((List<String>) null).isUnknown()).isTrue();
        assertThat(JapaneseLanguageDetector.inspect(List.of("こ", "れ")).japanese()).isTrue();
        assertThat(JapaneseLanguageDetector.inspect("Привет мир").nonJapanese()).isTrue();
    }
}
