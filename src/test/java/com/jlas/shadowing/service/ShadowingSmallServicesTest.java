package com.jlas.shadowing.service;

import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.service.PremiumAccess;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import com.jlas.common.util.BirthDates;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import com.jlas.shadowing.config.AzureSpeechPronunciationConfig;
import com.jlas.shadowing.dto.GenreOption;
import com.jlas.shadowing.model.ShadowingGenre;
import com.jlas.shadowing.model.Subtitle;
import com.jlas.shadowing.model.Tag;
import com.jlas.shadowing.model.Video;
import com.jlas.shadowing.model.practice.QuestionEvidencePlan;
import com.jlas.shadowing.repository.TagRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** ShadowingAgeGate, PronunciationRateLimitService, KanjiReadings, ShadowingVideoTags, QuestionTranscript, PronunciationQuotaService. */
class ShadowingSmallServicesTest {
    @BeforeEach @AfterEach void noAuth() {
        SecurityContextHolder.clearContext();
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test void ageGateChecksLoginBirthDateAndAge() {
        UserRepository users = mock(UserRepository.class);
        var gate = new ShadowingAgeGate(users);
        Video video = new Video();
        video.setOwnerId(9L);
        gate.requireAllowed(video, null);
        video.setMinAge(16);
        gate.requireAllowed(video, 9L);
        assertCode(() -> gate.requireAllowed(video, null), ErrorCode.UNAUTHORIZED);
        when(users.findDateOfBirthById(1L)).thenReturn(Optional.empty());
        assertCode(() -> gate.requireAllowed(video, 1L), ErrorCode.BIRTH_DATE_REQUIRED);
        LocalDate today = BirthDates.today();
        when(users.findDateOfBirthById(2L)).thenReturn(Optional.of(today.minusYears(16).plusDays(1)));
        assertCode(() -> gate.requireAllowed(video, 2L), ErrorCode.AGE_RESTRICTED);
        when(users.findDateOfBirthById(3L)).thenReturn(Optional.of(today.minusYears(16)));
        gate.requireAllowed(video, 3L);
    }

    private static AzureSpeechPronunciationConfig config(int perMinute) {
        return new AzureSpeechPronunciationConfig("", "", "ja-JP", 1, 30, perMinute);
    }

    @Test void pronunciationRateLimitIsASlidingMinutePerUser() {
        Instant[] now = {Instant.parse("2026-12-03T00:00:00Z")};
        Clock clock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now[0]; }
        };
        var limiter = new PronunciationRateLimitService(config(2), clock);
        limiter.check(1L);
        limiter.check(1L);
        assertCode(() -> limiter.check(1L), ErrorCode.TOO_MANY_REQUESTS);
        limiter.check(2L);
        now[0] = now[0].plusSeconds(60);
        limiter.check(1L);
        var unlimited = new PronunciationRateLimitService(config(0), clock);
        IntStream.range(0, 50).forEach(i -> unlimited.check(1L));
    }

    @Test void kanjiReadingsCollectKanjidicStyleReadingsAsHiragana() {
        Map<Integer, Set<String>> into = new HashMap<>();
        KanjiReadings.collect(into, "母", "ボ");
        KanjiReadings.collect(into, "母", "はは");
        KanjiReadings.collect(into, "生", "い.きる");
        KanjiReadings.collect(into, "生", "-う");
        KanjiReadings.collect(into, "母子", "ぼし");
        KanjiReadings.collect(into, "母", " - ");
        assertThat(into.get((int) '母')).containsExactly("ぼ", "はは");
        assertThat(into.get((int) '生')).containsExactly("い", "いきる", "う");
        assertThat(into).hasSize(2);
        KanjiReadings.replace(into);
        assertThat(KanjiReadings.of('生')).contains("いきる");
        assertThat(KanjiReadings.of('猫')).isEmpty();
        assertThat(KanjiReadings.size()).isEqualTo(2);
        KanjiReadings.replace(Map.of());
    }

    private static Tag tag(String code, String name) {
        Tag t = new Tag();
        t.setCode(code);
        t.setName(name);
        return t;
    }

    @Test void videoTagsReplaceOnlyTheirOwnGroup() {
        TagRepository repo = mock(TagRepository.class);
        Tag action = tag("VIDEO_GENRE_ACTION", "Hành động");
        when(repo.findByCode("VIDEO_GENRE_ACTION")).thenReturn(Optional.of(action));
        when(repo.findByCode("VIDEO_GENRE_SCHOOL")).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
        var tags = new ShadowingVideoTags(repo);
        var genres = tags.genreTags(java.util.Arrays.asList("action", " ", null, "VIDEO_GENRE_SCHOOL", "ACTION"));
        assertThat(genres).extracting(Tag::getCode).containsExactly("VIDEO_GENRE_ACTION", "VIDEO_GENRE_SCHOOL");
        assertThat(genres.get(1).getName()).isEqualTo("Học đường");
        assertThat(tags.genreTags(null)).isEmpty();
        assertThatThrownBy(() -> tags.genreTags(List.of("NOPE"))).hasMessageContaining("NOPE");
        assertThatThrownBy(() -> tags.genreTags(List.of("ACTION", "ROMANCE", "SCHOOL", "COMEDY", "FOOD", "WORK")))
                .hasMessageContaining("tối đa 5");

        Tag anime = tag("FMT_ANIME", "Anime");
        Tag level = tag("LEVEL_N5", "N5");
        Tag romance = tag("VIDEO_GENRE_ROMANCE", "Lãng mạn");
        var current = List.of(anime, level, romance);
        assertThat(ShadowingVideoTags.withGenres(current, List.of(action))).containsExactly(anime, level, action);
        Tag news = tag("FMT_NEWS", "News");
        assertThat(ShadowingVideoTags.withFormat(current, List.of(news))).containsExactly(news, level, romance);
        assertThat(ShadowingVideoTags.genresOf(List.of(romance, anime, action, action)))
                .containsExactly(GenreOption.of(ShadowingGenre.ACTION), GenreOption.of(ShadowingGenre.ROMANCE));
    }

    private static Subtitle sub(long id, String text) {
        Subtitle s = new Subtitle();
        s.setId(id);
        s.setText(text);
        return s;
    }

    @Test void questionTranscriptBuildsAiViewWindowsAndEvidenceChecks() {
        assertThat(QuestionTranscript.spoken("［拍手］ こんにちは　【笑】  世界")).isEqualTo("こんにちは 世界");
        assertThat(QuestionTranscript.sentenceKey("はい。！ ")).isEqualTo("はい");
        var all = IntStream.rangeClosed(1, 100).mapToObj(i -> sub(i, "文" + i + "。")).toList();
        var windows = QuestionTranscript.windows(all);
        assertThat(windows).hasSize(3);
        assertThat(windows.get(0)).hasSize(48);
        assertThat(windows.get(1).getFirst().getId()).isEqualTo(41L);
        assertThat(windows.getLast().getLast().getId()).isEqualTo(100L);

        var view = QuestionTranscript.diagnosticView(List.of(sub(1, "はい。"), sub(2, "そうです"), sub(3, "はい")), List.of(2L));
        assertThat(view.get(0)).containsEntry("fragment", false).doesNotContainKey("repeatOf");
        assertThat(view.get(1)).containsEntry("fragment", true).containsEntry("marked", true);
        assertThat(view.get(2)).containsEntry("repeatOf", 1L);

        var plan = new QuestionEvidencePlan("DETAIL", List.of(3L, 999L, 4L), "f", "答えです", List.of(), "");
        assertThat(QuestionTranscript.evidence(plan, all)).extracting(Subtitle::getId).containsExactly(3L, 4L);
        assertThat(QuestionTranscript.neighbors(List.of(10L, 11L), all)).containsExactly(6L, 7L, 8L, 9L, 10L, 11L, 12L, 13L, 14L, 15L);
        assertThat(QuestionTranscript.neighbors(List.of(500L), all)).isEmpty();
        Map<Long, Integer> pos = Map.of(1L, 0, 2L, 1, 3L, 2, 4L, 3);
        assertThat(QuestionTranscript.contiguous(List.of(2L, 3L), pos)).isTrue();
        assertThat(QuestionTranscript.contiguous(List.of(1L, 3L), pos)).isFalse();
        assertThat(QuestionTranscript.contiguous(List.of(2L, 2L), pos)).isFalse();
        assertThat(QuestionTranscript.contiguous(List.of(), pos)).isFalse();

        var a = new QuestionEvidencePlan("DETAIL", List.of(1L), "", "東京駅で会いましょう", List.of(), "");
        var b = new QuestionEvidencePlan("DETAIL", List.of(5L), "", "東京駅で会いましょう！", List.of(), "");
        var c = new QuestionEvidencePlan("MAIN", List.of(1L), "", "東京駅で会いましょう", List.of(), "");
        var d = new QuestionEvidencePlan("DETAIL", List.of(7L), "", "明日", List.of(), "");
        assertThat(QuestionTranscript.sameFact(a, b)).isTrue();
        assertThat(QuestionTranscript.sameFact(a, c)).isFalse();
        assertThat(QuestionTranscript.sameFact(a, d)).isFalse();
    }

    @Test void pronunciationQuotaUsesDailySlotsThenCreditsAndRefundsFailures() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PremiumAccess premium = mock(PremiumAccess.class);
        UserCreditService credits = mock(UserCreditService.class);
        var quota = new PronunciationQuotaService(jdbc, premium, credits);

        when(jdbc.update(contains("attempts + 1"), any(Object[].class))).thenReturn(1);
        var slot = quota.reserve(1L, false);
        assertThat(slot.kind()).isEqualTo("QUOTA");
        assertThat(slot.creditCharged()).isZero();
        verify(jdbc).update(contains("attempts < ?"), eq(1L), eq(LocalDate.now()), eq(PronunciationQuotaService.FREE_DAILY));

        when(jdbc.update(contains("attempts + 1"), any(Object[].class))).thenReturn(0);
        assertCode(() -> quota.reserve(1L, false), ErrorCode.PRONUNCIATION_QUOTA_EXCEEDED);
        var paid = quota.reserve(1L, true);
        assertThat(paid.creditCharged()).isEqualTo(PronunciationQuotaService.CREDIT_PRICE);
        verify(credits).spend(eq(1L), eq(5), eq(CreditReason.PRONUNCIATION_CHECK), any(), any(), anyString());

        quota.release(paid);
        verify(credits).earn(eq(1L), eq(5), eq(CreditReason.REFUND), any(), any(), anyString());
        quota.release(slot);
        verify(jdbc).update(contains("attempts - 1"), eq(1L), eq(slot.usageDate()));
        quota.release(null);
        quota.release(new PronunciationQuotaService.Charge(1L, "FREE", null));

        when(premium.isActive(2L)).thenReturn(true);
        when(credits.balance(2L)).thenReturn(40L);
        when(jdbc.queryForList(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(List.of(7));
        assertThat(quota.status(2L)).isEqualTo(new PronunciationQuotaService.Status(7, 100, true, 5, 40L));
        verify(credits, never()).spend(eq(2L), eq(5), any(), any(), any(), anyString());
    }
}
