package com.jlas.kaiwa.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.kaiwa.model.Scenario;
import com.jlas.kaiwa.model.ScenarioLearningContent;
import com.jlas.kaiwa.util.ScenarioIcons;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** ScenarioIcons and ScenarioJsonMapper. */
class ScenarioIconsAndJsonTest {
    private static Scenario scenario(String slug, String flow) {
        Scenario s = new Scenario();
        s.setSlug(slug);
        s.setFlowJson(flow);
        return s;
    }

    @Test void iconsComeFromAuthoredFlowThenTheRootScenarioCatalog() {
        Scenario root = scenario("restaurant-order-and-pay", null);
        assertThat(ScenarioIcons.topic(root)).isEqualTo("fa-solid fa-utensils");
        assertThat(ScenarioIcons.step(root, "BILL")).isEqualTo("fa-solid fa-receipt");
        assertThat(ScenarioIcons.step(root, "UNKNOWN")).isEqualTo("fa-solid fa-utensils");
        assertThat(ScenarioIcons.hasStep(root, "BILL")).isTrue();
        assertThat(ScenarioIcons.hasStep(root, "UNKNOWN")).isFalse();

        Scenario variant = scenario("restaurant-variant", "{\"states\":[{\"code\":\"X\",\"allowedGoalCodes\":[\"G1\"],"
                + "\"icon\":\"fa-regular fa-star\"},{\"code\":\"Y\",\"icon\":\"<script>\"}]}");
        variant.setParentScenario(root);
        assertThat(ScenarioIcons.topic(variant)).isEqualTo("fa-solid fa-utensils");
        assertThat(ScenarioIcons.step(variant, "G1")).isEqualTo("fa-regular fa-star");
        assertThat(ScenarioIcons.step(variant, "Y")).isEqualTo("fa-solid fa-utensils");
        assertThat(ScenarioIcons.hasStep(variant, "X")).isTrue();

        Scenario unknown = scenario("other", "{not json");
        assertThat(ScenarioIcons.topic(unknown)).isEqualTo("fa-solid fa-comments");
        assertThat(ScenarioIcons.step(unknown, "A")).isEqualTo("fa-solid fa-comment-dots");
    }

    @Test void jsonMapperIgnoresInvalidJsonAndMergesParentLearningContent() {
        var mapper = new ScenarioJsonMapper(new ObjectMapper());
        assertThat(mapper.readFlow(" ")).isEmpty();
        assertThat(mapper.readFlow("{bad")).isEmpty();
        assertThat(mapper.readFlow("{\"initialState\":\"a\"}")).get().extracting(f -> f.initialState()).isEqualTo("a");

        Scenario parent = new Scenario();
        parent.setLearningContentJson("{\"vocabulary\":[{\"word\":\"水\",\"meaning\":\"nước\"},{\"term\":\"店\",\"meaning\":\"quán\"}],"
                + "\"grammar\":[{\"pattern\":\"〜ください\"}],\"exampleDialogue\":[{}]}");
        Scenario child = new Scenario();
        child.setParentScenario(parent);
        child.setLearningContentJson("{\"vocabulary\":[{\"term\":\"水\",\"meaning\":\"nước lọc\"}]}");
        ScenarioLearningContent merged = mapper.readLearningContent(child).orElseThrow();
        assertThat(merged.vocabulary()).extracting(ScenarioLearningContent.Vocabulary::term, ScenarioLearningContent.Vocabulary::meaning)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("水", "nước lọc"), org.assertj.core.groups.Tuple.tuple("店", "quán"));
        assertThat(merged.grammar()).extracting(ScenarioLearningContent.Grammar::pattern).containsExactly("〜ください");
        assertThat(merged.exampleDialogue()).isEmpty();
        assertThat(merged.branchDialogues()).isEmpty();

        Scenario orphanChild = new Scenario();
        orphanChild.setParentScenario(new Scenario());
        assertThat(mapper.readLearningContent(orphanChild)).get().satisfies(c -> assertThat(c.vocabulary()).isEmpty());
        assertThat(mapper.readLearningContent(new Scenario())).isEmpty();
    }
}
