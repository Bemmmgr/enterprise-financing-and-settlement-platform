package io.github.bemmmgr.efsp.infrastructure;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.execute;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.reject;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

class LedgerAppendOnlyTests {
    private final UUID groupId = UUID.randomUUID();
    private final UUID receivableId = UUID.randomUUID();
    private final UUID cashId = UUID.randomUUID();
    private final UUID discountId = UUID.randomUUID();
    private final UUID financingId = UUID.randomUUID();
    private final UUID programId = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private final String sourceKey = "op-" + UUID.randomUUID() + ":EXECUTED";

    // 账组 + 三条分录拼成一行一条，按科目排序，用来对比“原数据有没有被改动”
    private static final String SNAPSHOT = """
            SELECT g.source_key || '|' || p.account || '|' || p.direction || '|' || p.amount::text
            FROM ledger.posting_group g
            JOIN ledger.posting p ON p.posting_group_id = g.id
            WHERE g.id = ?
            ORDER BY p.account
            """;

    @Test
    void I11_postingGroupsAndPostingsAreAppendOnly() throws SQLException {
        try (var db = new DatabaseFixture()) {
            db.migrations().load().migrate();
            try (var app = db.app()) {
                // ① 先确认身份：必须是应用账号连到核心库，否则后面的“被拒绝”证明不了任何事
                assertThat(values(app, "SELECT current_user || '@' || current_database()"))
                        .containsExactly("efsp_core_app@efsp_core");
                // ② 在一个事务里写入账组和三条平衡分录，每条 INSERT 都恰好影响 1 行
                app.setAutoCommit(false);
                assertThat(insertGroup(app, groupId, sourceKey)).isOne();
                assertThat(insertPosting(app, receivableId, "PURCHASED_RECEIVABLES", "DEBIT", 100000)).isOne();
                assertThat(insertPosting(app, cashId, "CASH_CLEARING", "CREDIT", 99000)).isOne();
                assertThat(insertPosting(app, discountId, "UNAMORTIZED_DISCOUNT", "CREDIT", 1000)).isOne();
                app.commit();
            }
            try (var app = db.app()) {
                // ③ 换一个新连接读回：证明数据真的提交了，而不是只停留在上一个连接的事务里
                assertThat(values(app, "SELECT source_key FROM ledger.posting_group WHERE id = ?", groupId))
                        .containsExactly(sourceKey);
                assertOriginal(app);

                // ④ 四个反例：对真实存在的行执行合法的 UPDATE / DELETE，只因为没有权限而被拒绝
                rejectAndRecheck(app, "UPDATE ledger.posting_group SET source_type = 'CHANGED' WHERE id = ?", groupId);
                rejectAndRecheck(app, "DELETE FROM ledger.posting_group WHERE id = ?", groupId);
                rejectAndRecheck(app, "UPDATE ledger.posting SET amount = 1.00 WHERE id = ?", cashId);
                rejectAndRecheck(app, "DELETE FROM ledger.posting WHERE id = ?", cashId);

                // ⑤ TRUNCATE：分录表可以单独清；账组表被分录引用，必须和分录表一起清，
                //    否则外键规则会抢先报另一种错误，就证明不了“是权限拦下的”
                rejectAndRecheck(app, "TRUNCATE ledger.posting");
                rejectAndRecheck(app, "TRUNCATE ledger.posting_group, ledger.posting");
            }
        }
    }

    // 原数据必须一字不差：来源键、科目、借贷方向、金额
    private void assertOriginal(Connection app) throws SQLException {
        assertThat(values(app, SNAPSHOT, groupId)).containsExactly(
                sourceKey + "|CASH_CLEARING|CREDIT|99000",
                sourceKey + "|PURCHASED_RECEIVABLES|DEBIT|100000",
                sourceKey + "|UNAMORTIZED_DISCOUNT|CREDIT|1000");
    }

    // 期望 42501（权限不足），并且执行后原数据不变。reject 无论成败都会回滚
    private void rejectAndRecheck(Connection app, String sql, Object... args) throws SQLException {
        var error = reject(app, "42501", sql, args);
        assertThat(error.getMessage()).as(sql).contains("permission denied");
        assertOriginal(app);
    }

    private int insertGroup(Connection app, UUID id, String key) throws SQLException {
        return execute(app, """
                INSERT INTO ledger.posting_group (id, source_key, source_type, posting_date, recorded_at)
                VALUES (?, ?, 'PAYMENT', DATE '2026-10-22', '2026-10-22T09:00:00Z')
                """, id, key);
    }

    private int insertPosting(Connection app, UUID id, String account, String direction, int euros)
            throws SQLException {
        return execute(app, """
                INSERT INTO ledger.posting
                    (id, posting_group_id, program_id, financing_id, account, direction, amount, currency)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'EUR')
                """, id, groupId, programId, financingId, account, direction, euros);
    }
}
