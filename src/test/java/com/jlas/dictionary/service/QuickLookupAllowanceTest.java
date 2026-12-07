package com.jlas.dictionary.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jlas.auth.service.PremiumAccess;
import com.jlas.moderation.credit.model.UserCreditTransaction.CreditReason;
import com.jlas.moderation.credit.service.UserCreditService;
import java.sql.Connection;
import java.sql.SQLException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

class QuickLookupAllowanceTest {
    private static final long BUYER = 42L;
    private Connection keeper;
    private JdbcTemplate jdbc;
    private UserCreditService credits;
    private QuickLookupAllowance allowance;

    @BeforeEach
    void setUp() throws SQLException {
        var database = new JdbcDataSource();
        database.setURL("jdbc:h2:mem:quick_lookup_" + System.nanoTime() + ";MODE=MySQL");
        keeper = database.getConnection();
        jdbc = new JdbcTemplate(database);
        jdbc.execute("""
                CREATE TABLE quick_lookup_wallet (
                    user_id BIGINT PRIMARY KEY,
                    remaining INT NOT NULL,
                    updated_at TIMESTAMP(6) NOT NULL
                )
                """);
        jdbc.execute("CREATE TABLE test_credit_balance (user_id BIGINT PRIMARY KEY, balance INT NOT NULL)");
        jdbc.update("INSERT INTO quick_lookup_wallet VALUES (1, 7, CURRENT_TIMESTAMP(6))");
        jdbc.update("INSERT INTO quick_lookup_wallet VALUES (?, 0, CURRENT_TIMESTAMP(6))", BUYER);
        jdbc.update("INSERT INTO test_credit_balance VALUES (?, 10000)", BUYER);

        credits = mock(UserCreditService.class);
        // The test debit participates in the same transaction as the wallet update.
        when(credits.balance(BUYER)).thenAnswer(call -> balance());
        when(credits.spend(eq(BUYER), eq(2), eq(CreditReason.QUICK_LOOKUP_PACK), isNull(), isNull(), anyString()))
                .thenAnswer(call -> {
                    jdbc.update("UPDATE test_credit_balance SET balance = balance - 2 WHERE user_id = ?", BUYER);
                    return new UserCreditService.CreditResult(true, balance(), -2);
                });
        var advice = new TransactionInterceptor();
        advice.setTransactionManager(new JdbcTransactionManager(database));
        advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        advice.afterPropertiesSet();
        var proxy = new ProxyFactory(new QuickLookupAllowance(jdbc, mock(PremiumAccess.class), credits));
        proxy.addAdvice(advice);
        allowance = (QuickLookupAllowance) proxy.getProxy();
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        keeper.close();
    }

    @Test
    void purchaseDebitsTwoCreditsAndCreditsOnlyTheBuyersWallet() {
        var pack = allowance.buyPack(BUYER);

        assertEquals(9_998, pack.creditBalance());
        assertEquals(9_998, balance());
        assertEquals(1, pack.remaining());
        assertEquals(7, allowance.status(1L).remaining());
    }

    @Test
    void walletWriteFailureRollsBackTheDebit() {
        jdbc.update("UPDATE quick_lookup_wallet SET remaining = 1 WHERE user_id = ?", BUYER);
        jdbc.execute("ALTER TABLE quick_lookup_wallet ADD CHECK (user_id <> 42 OR remaining <= 1)");

        assertThrows(DataIntegrityViolationException.class, () -> allowance.buyPack(BUYER));

        verify(credits).spend(eq(BUYER), eq(2), eq(CreditReason.QUICK_LOOKUP_PACK), isNull(), isNull(), anyString());
        assertEquals(10_000, balance());
        assertEquals(1, allowance.status(BUYER).remaining());
    }

    private long balance() {
        return jdbc.queryForObject("SELECT balance FROM test_credit_balance WHERE user_id = ?", Long.class, BUYER);
    }
}
