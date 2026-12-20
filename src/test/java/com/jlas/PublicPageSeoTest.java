package com.jlas;

import com.jlas.auth.controller.AuthPageController;
import com.jlas.billing.controller.PremiumController;
import com.jlas.dictionary.controller.DictionaryPageController;
import com.jlas.dictionary.entity.Kanji;
import com.jlas.dictionary.entity.VocabularyEntry;
import com.jlas.dictionary.kanjimap.KanjiMapController;
import com.jlas.dictionary.repository.KanjiRepository;
import com.jlas.dictionary.repository.VocabularyEntryRepository;
import com.jlas.dictionary.service.DictionaryPageMetadata;
import com.jlas.dictionary.service.impl.GrammarDictionaryService;
import com.jlas.jlptpath.controller.SiteInfoPageController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import javax.xml.parsers.DocumentBuilderFactory;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig
class PublicPageSeoTest {
    @Configuration
    @EnableWebMvc
    @Import({AuthPageController.class, SiteInfoPageController.class, PremiumController.Pages.class})
    static class Pages {
        @Bean DictionaryPageController dictionary() {
            var grammar = mock(GrammarDictionaryService.class);
            when(grammar.findSummary("G1")).thenReturn(Optional.of(
                    new GrammarDictionaryService.Summary("G1", "～たい", "N5", "muốn", false)));
            var words = mock(VocabularyEntryRepository.class);
            when(words.findFirstByNormalizedExpressionAndDictionaryStatus("旅行", "PUBLISHED"))
                    .thenReturn(Optional.of(VocabularyEntry.builder().expression("旅行").build()));
            when(words.findFirstByNormalizedExpressionAndDictionaryStatus("こーひー", "PUBLISHED"))
                    .thenReturn(Optional.of(VocabularyEntry.builder().expression("コーヒー").build()));
            var kanji = mock(KanjiRepository.class);
            when(kanji.findByCharacter("猫")).thenReturn(Optional.of(Kanji.builder().character("猫").build()));
            return new DictionaryPageController(null, null, null, null, null,
                    new DictionaryPageMetadata(words, kanji, grammar));
        }
        @Bean KanjiMapController kanjiMap() { return new KanjiMapController(null, null, null); }
        @Bean Allowance aiAllowanceService() { return new Allowance(); }
        public record Allowance() { public boolean enabled() { return false; } }

        @Bean ThymeleafViewResolver views() {
            var templates = new ClassLoaderTemplateResolver();
            templates.setPrefix("templates/");
            templates.setSuffix(".html");
            templates.setCharacterEncoding("UTF-8");
            var engine = new SpringTemplateEngine();
            engine.setTemplateResolver(templates);
            var views = new ThymeleafViewResolver();
            views.setTemplateEngine(engine);
            views.setCharacterEncoding("UTF-8");
            return views;
        }
    }

    private final MockMvc mvc;

    @Autowired PublicPageSeoTest(WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    private String html(String path) throws Exception {
        return mvc.perform(get(path)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test void sitemapPagesHaveDistinctMetadataBeforeJavaScriptRuns() throws Exception {
        var titles = new HashSet<String>();
        var descriptions = new HashSet<String>();
        try (var xml = getClass().getResourceAsStream("/static/sitemap.xml")) {
            var urls = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml).getElementsByTagName("loc");
            assertThat(urls.getLength()).isPositive();
            for (int i = 0; i < urls.getLength(); i++) {
                String url = urls.item(i).getTextContent();
                String page = html(URI.create(url).getPath());
                String head = page.substring(0, page.indexOf("</head>"));
                assertThat(head).as(url).containsOnlyOnce("rel=\"canonical\" href=\"" + url + "\"")
                        .contains("property=\"og:url\" content=\"" + url + "\"",
                                "property=\"og:image\" content=\"https://kotsukotsu.id.vn/images/kotsukotsu-share.jpg\"",
                                "name=\"twitter:card\" content=\"summary_large_image\"")
                        .doesNotContain("noindex");
                String title = value(head, "<title>([^<]+)</title>");
                String description = value(head, "name=\"description\" content=\"([^\"]+)\"");
                assertThat(titles.add(title)).as(title).isTrue();
                assertThat(descriptions.add(description)).as(description).isTrue();
                assertThat(head).contains("property=\"og:title\" content=\"" + title + "\"",
                        "property=\"og:description\" content=\"" + description + "\"");
            }
        }
    }

    private static String value(String head, String regex) {
        var matcher = Pattern.compile(regex).matcher(head);
        assertThat(matcher.find()).as(regex).isTrue();
        return matcher.group(1);
    }

    @Test void homeShowsAllToolGroupsBeforeJavaScriptRuns() throws Exception {
        assertThat(html("/")).contains("Học tiếng Nhật cùng KotsuKotsu", "application/ld+json", "\"@type\": \"WebSite\"")
                .doesNotContainPattern("<div[^>]*class=\"(lp lp-guest|lp-tools__pane)\"[^>]*hidden");
    }

    @Test void dictionaryRootPermanentlyRedirects() throws Exception {
        mvc.perform(get("/dictionary"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "/search"));
        mvc.perform(get("/dictionary/"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "/search"));
        mvc.perform(get("/dictionary").param("q", "食べる"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "/search/word/%E9%A3%9F%E3%81%B9%E3%82%8B"));
    }

    @Test void dictionaryAliasesAndDeepLinksStillRender() throws Exception {
        for (String path : new String[]{"/dictionary/index.html", "/search/word"}) {
            assertThat(html(path)).contains("rel=\"canonical\" href=\"https://kotsukotsu.id.vn/search\"");
        }
        assertThat(html("/search/kanji/猫")).contains("<title>猫 – Tra cứu Kanji", "name=\"description\" content=\"猫 – ");
        assertThat(html("/search/word/旅行")).contains("<title>旅行 – Từ điển Nhật–Việt").doesNotContain("noindex");
        assertThat(html("/search/word/コーヒー")).contains("<title>コーヒー – Từ điển Nhật–Việt");
        assertThat(html("/search/grammar_details/G1"))
                .contains("<title>Ngữ pháp ～たい (N5) – muốn – Cấu trúc và ví dụ | KotsuKotsu</title>",
                        "class=\"dict-hero__title\">Ngữ pháp ～たい (N5)", "rel=\"canonical\"")
                .doesNotContain("noindex");
    }

    @Test void unverifiedSearchesDoNotReflectInputOrAdvertiseAnIndexableUrl() throws Exception {
        for (String path : new String[]{"/search/word/spam-text", "/search/kanji/猫spam-text",
                "/search/kanji/犬", "/search/grammar_details/spam-text", "/search/grammar/spam-text",
                "/search/example/spam-text", "/dictionary/index.html?q=spam-text"}) {
            assertThat(html(path)).as(path).containsOnlyOnce("name=\"robots\" content=\"noindex\"")
                    .doesNotContain("spam-text", "rel=\"canonical\"", "property=\"og:url\"");
        }
    }

    @Test void accountAndLoginOnlyPagesOptOutOfIndexing() throws Exception {
        for (String path : new String[]{"/login", "/register", "/forgot-password", "/verify-email",
                "/profile", "/profile/security/email", "/goals", "/learning/goals", "/streak",
                "/credit-history", "/kana-connect", "/retention-demo"}) {
            assertThat(html(path)).as(path).containsOnlyOnce("name=\"robots\" content=\"noindex\"");
        }
        for (String file : new String[]{"templates/verb-practice.html", "static/flashcard/library.html",
                "static/flashcard/review.html", "static/flashcard/quiz.html", "static/flashcard/study.html"}) {
            try (var stream = getClass().getResourceAsStream("/" + file)) {
                assertThat(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).as(file)
                        .containsOnlyOnce("name=\"robots\" content=\"noindex\"");
            }
        }
    }

    @Test void homepageReferencesSquareFavicon() throws Exception {
        assertThat(html("/")).contains("rel=\"icon\" href=\"/images/jlab.png\"");
        try (var stream = getClass().getResourceAsStream("/static/images/jlab.png")) {
            var image = javax.imageio.ImageIO.read(stream);
            assertThat(image.getWidth()).isEqualTo(256);
            assertThat(image.getHeight()).isEqualTo(256);
            assertThat(image.getColorModel().hasAlpha()).isTrue();
        }
    }

    @Test void publicLinksWorkWithoutJavaScript() throws Exception {
        for (String path : new String[]{"/", "/about", "/policy"}) {
            assertThat(html(path)).contains("href=\"/search\"").doesNotContain("href=\"/dictionary\"");
        }
        String dictionary = html("/search");
        for (String path : new String[]{"/search", "/search/kanji", "/search/example", "/search/grammar"}) {
            assertThat(dictionary).containsPattern("<a [^>]*href=\"" + path + "\"");
        }
    }

    @Test void publicPricingPagesHaveContentBeforeScriptsRun() throws Exception {
        for (String path : new String[]{"/premium", "/credits"}) {
            assertThat(html(path)).containsOnlyOnce("<h1>").contains("<p>").doesNotContain("Đang tải…");
        }
    }

    @Test void socialImageMatchesDeclaredDimensions() throws Exception {
        try (var stream = getClass().getResourceAsStream("/static/images/kotsukotsu-share.jpg")) {
            var image = javax.imageio.ImageIO.read(stream);
            assertThat(image.getWidth()).isEqualTo(1200);
            assertThat(image.getHeight()).isEqualTo(630);
        }
    }
}
