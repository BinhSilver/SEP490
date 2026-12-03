package com.jlas.common.history;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ViewHistorySchemaInitializerTest {
    @Test void createsHistoryTableIdempotentlyWithAllowedItemTypes() {
        var jdbc = mock(JdbcTemplate.class);
        new ViewHistorySchemaInitializer(jdbc).run(null);
        var sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).execute(sql.capture());
        assertThat(sql.getValue()).startsWith("CREATE TABLE IF NOT EXISTS user_view_history")
                .contains("PRIMARY KEY (user_id, item_type, item_id)", "ON DELETE CASCADE",
                        "'FLASHCARD_SET', 'SHADOWING_VIDEO'");
    }
}
