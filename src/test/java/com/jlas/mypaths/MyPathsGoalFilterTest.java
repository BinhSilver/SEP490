package com.jlas.mypaths;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class MyPathsGoalFilterTest {
    private final MyPathsGoalFilter filter = new MyPathsGoalFilter();

    @AfterEach void clear() { MyPathsGoalFilter.clear(); }

    private static MockHttpServletRequest get(String uri, String goal) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        if (goal != null) request.setParameter("goal", goal);
        return request;
    }

    @Test void normalizeAcceptsOnlyUpperSnakeCodes() {
        assertThat(MyPathsGoalFilter.normalize(" travel ")).isEqualTo("TRAVEL");
        assertThat(MyPathsGoalFilter.normalize("DAILY_LIFE")).isEqualTo("DAILY_LIFE");
        assertThat(MyPathsGoalFilter.normalize("BA;DROP")).isNull();
        assertThat(MyPathsGoalFilter.normalize("A".repeat(41))).isNull();
        assertThat(MyPathsGoalFilter.normalize(null)).isNull();
    }

    @Test void goalIsVisibleDuringCommRequestAndRestoredAfter() throws Exception {
        MyPathsGoalFilter.use("BA");
        AtomicReference<String> seen = new AtomicReference<>();
        filter.doFilter(get("/api/learning/comm/today", "travel"), new MockHttpServletResponse(),
                (req, res) -> seen.set(MyPathsGoalFilter.currentGoal()));
        assertThat(seen.get()).isEqualTo("TRAVEL");
        assertThat(MyPathsGoalFilter.currentGoal()).isEqualTo("BA");

        MyPathsGoalFilter.clear();
        filter.doFilter(get("/learning/comm", "x y"), new MockHttpServletResponse(),
                (req, res) -> seen.set(MyPathsGoalFilter.currentGoal()));
        assertThat(seen.get()).isNull();
        assertThat(MyPathsGoalFilter.currentGoal()).isNull();
    }

    @Test void otherPathsAreNotFiltered() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>("unset");
        filter.doFilter(get("/api/learning/path", "TRAVEL"), new MockHttpServletResponse(),
                (req, res) -> seen.set(MyPathsGoalFilter.currentGoal()));
        assertThat(seen.get()).isNull();
    }
}
