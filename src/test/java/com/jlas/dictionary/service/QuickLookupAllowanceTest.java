package com.jlas.dictionary.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.jlas.auth.service.PremiumAccess;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class QuickLookupAllowanceTest {
    @Test
    void purchaseCreditsOnlyTheBuyersWallet() throws Exception {
        var database = new JdbcDataSource();
        database.setURL("jdbc:h2:mem:quick_lookup_" + System.nanoTime() + ";MODE=MySQL");
        try (var connection = database.getConnection()) {
            var jdbc = new JdbcTemplate(database);
            var credits = mock(UserCreditService.class);
            var allowance = new QuickLookupAllowance(jdbc, mock(PremiumAccess.class), credits);
            long buyer = 42L;
            jdbc.execute("""
                    CREATE TABLE quick_lookup_wallet (
                        user_id BIGINT PRIMARY KEY,
                        remaining INT NOT NULL,
                        updated_at TIMESTAMP(6) NOT NULL
                    )
                    """);
            jdbc.update("INSERT INTO quick_lookup_wallet VALUES (1, 7, CURRENT_TIMESTAMP(6))");
            jdbc.update("INSERT INTO quick_lookup_wallet VALUES (?, 0, CURRENT_TIMESTAMP(6))", buyer);

            var pack = allowance.buyPack(buyer);

            assertEquals(1, pack.remaining());
            assertEquals(7, allowance.status(1L).remaining());
            verify(credits).spend(eq(buyer), eq(2), eq(CreditReason.QUICK_LOOKUP_PACK), isNull(), isNull(), anyString());
        }
    }
}
