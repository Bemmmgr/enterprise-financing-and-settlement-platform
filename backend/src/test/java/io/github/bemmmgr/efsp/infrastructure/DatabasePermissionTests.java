package io.github.bemmmgr.efsp.infrastructure;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.execute;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.reject;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

class DatabasePermissionTests {
    @Test
    void I11_eachAppendOnlyTableIndependentlyDeniesDestructivePrivileges() throws SQLException {
        try (var db = new DatabaseFixture(); var app = db.app()) {
            db.migrations().load().migrate();
            // A joint TRUNCATE can fail on the child even if the parent is wrongly writable.
            for (String table : List.of("ledger.posting_group", "ledger.posting", "operations.audit_entry")) {
                assertThat(values(app, """
                        SELECT privilege FROM unnest(ARRAY['UPDATE', 'DELETE', 'TRUNCATE']) AS p(privilege)
                        WHERE has_table_privilege(current_user, ?, privilege)
                        """, table)).as(table).isEmpty();
                assertThat(values(app, "SELECT has_any_column_privilege(current_user, ?, 'UPDATE')::text", table))
                        .as(table).containsExactly("false");
            }
        }
    }

    @Test
    void I08_runtimeCanDeduplicateAndPublishWithoutRewritingMessages() throws SQLException {
        try (var db = new DatabaseFixture(); var app = db.app()) {
            db.migrations().load().migrate();
            var incoming = UUID.randomUUID();
            String consume = """
                    INSERT INTO shared.processed_message (message_id, processed_at)
                    VALUES (?, '2026-10-22T09:00:00Z') ON CONFLICT DO NOTHING
                    """;
            app.setAutoCommit(false);
            assertThat(execute(app, consume, incoming)).isOne();
            app.rollback();
            app.setAutoCommit(true);
            assertThat(execute(app, consume, incoming)).isOne();
            assertThat(execute(app, consume, incoming)).isZero();
            assertThat(reject(app, "42501", "SELECT message_id FROM shared.processed_message").getMessage())
                    .contains("processed_message");

            var outgoing = UUID.randomUUID();
            assertUpdateColumns(app, "shared.outbox", "published_at");
            assertThat(execute(app, """
                    INSERT INTO shared.outbox (message_id, topic, message_key, envelope, created_at)
                    VALUES (?, 'efsp.payment-instructions.v1', 'op-1', '{"schemaVersion":1}', '2026-10-21T09:06:00Z')
                    """, outgoing)).isOne();
            app.setAutoCommit(false);
            assertThat(values(app, """
                    SELECT message_id FROM shared.outbox WHERE published_at IS NULL
                    ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
                    """)).containsExactly(outgoing.toString());
            assertThat(execute(app, """
                    UPDATE shared.outbox SET published_at='2026-10-21T09:07:00Z' WHERE message_id=?
                    """, outgoing)).isOne();
            app.commit();
            app.setAutoCommit(true);
            assertThat(reject(app, "42501", "UPDATE shared.outbox SET envelope='{}' WHERE message_id=?", outgoing)
                    .getMessage()).contains("outbox");
            assertThat(reject(app, "42501", "SELECT setval('shared.outbox_id_seq', 100)").getMessage())
                    .contains("outbox_id_seq");
            assertThat(values(app, """
                    SELECT envelope->>'schemaVersion' FROM shared.outbox
                    WHERE message_id=? AND published_at IS NOT NULL
                    """, outgoing)).containsExactly("1");
        }
    }

    @Test
    void I17_runtimeCanRecordAndReadAuditEvents() throws SQLException {
        try (var db = new DatabaseFixture(); var app = db.app()) {
            db.migrations().load().migrate();
            var id = UUID.randomUUID();
            assertThat(execute(app, """
                    INSERT INTO operations.audit_entry (id, actor_role, action, subject_type, subject_id, at, details)
                    VALUES (?, 'SYSTEM', 'PAYMENT_CONFIRMED', 'PAYMENT', 'op-1', '2026-10-22T09:00:00Z',
                            '{"fromStatus":"DISPATCHED","toStatus":"EXECUTED"}')
                    """, id)).isOne();
            String read = "SELECT to_jsonb(a)::text FROM operations.audit_entry a WHERE id=?";
            var original = values(app, read, id);
            assertThat(original).singleElement().asString().contains("PAYMENT_CONFIRMED", "EXECUTED", "op-1");
            for (String statement : List.of("UPDATE operations.audit_entry SET action='OTHER' WHERE id=?",
                    "DELETE FROM operations.audit_entry WHERE id=?")) {
                assertThat(reject(app, "42501", statement, id).getMessage()).contains("audit_entry");
                assertThat(values(app, read, id)).isEqualTo(original);
            }
            assertThat(reject(app, "42501", "TRUNCATE operations.audit_entry").getMessage()).contains("audit_entry");
            assertThat(values(app, read, id)).isEqualTo(original);
        }
    }

    @Test
    void D76_receivablesAndQuotesPermitOnlyLifecycleUpdates() throws SQLException {
        try (var db = new DatabaseFixture(); var app = db.app()) {
            db.migrations().load().migrate();
            var invoice = UUID.randomUUID();
            var other = UUID.randomUUID();
            var quote = UUID.randomUUID();
            var encumbrance = UUID.randomUUID();
            for (UUID id : List.of(invoice, other)) {
                assertThat(execute(app, """
                        INSERT INTO receivables.invoice
                            (id, program_id, buyer_id, supplier_id, invoice_number, face_value, currency,
                             issue_date, due_date, adjusted_due_date, buyer_approved_at, status)
                        VALUES (?, '30000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000001',
                                '10000000-0000-4000-8000-000000000002', ?, 100000, 'EUR', DATE '2026-10-01',
                                DATE '2026-12-19', DATE '2026-12-21', '2026-10-02T09:00:00Z', 'OPEN')
                        """, id, "INV-" + id)).isOne();
            }
            assertThat(execute(app, """
                    INSERT INTO pricing.quote (id, invoice_id, pricing_version_id, planned_payment_date,
                        days_financed, discount, purchase_price, valid_until, status)
                    VALUES (?, ?, '60000000-0000-4000-8000-000000000001', DATE '2026-10-22', 60, 1000, 99000,
                            '2026-10-21T09:15:00Z', 'ISSUED')
                    """, quote, invoice)).isOne();
            assertThat(execute(app, """
                    INSERT INTO receivables.invoice_encumbrance (id, invoice_id, financing_id, status, created_at)
                    VALUES (?, ?, gen_random_uuid(), 'ACTIVE', '2026-10-21T09:05:00Z')
                    """, encumbrance, invoice)).isOne();

            assertUpdateColumns(app, "receivables.invoice", "status", "version");
            assertUpdateColumns(app, "pricing.quote", "status");
            assertUpdateColumns(app, "receivables.invoice_encumbrance", "status", "released_at", "release_reason");

            String invoiceState = "SELECT concat_ws('|',status,version,face_value) FROM receivables.invoice WHERE id=?";
            assertThat(values(app, invoiceState, invoice)).containsExactly("OPEN|0|100000");
            assertThat(reject(app, "42501", """
                    UPDATE receivables.invoice SET status='IN_FINANCING', face_value=200000 WHERE id=?
                    """, invoice).getMessage()).contains("invoice");
            assertThat(values(app, invoiceState, invoice)).containsExactly("OPEN|0|100000");
            assertThat(execute(app, """
                    UPDATE receivables.invoice SET status='IN_FINANCING', version=version+1
                    WHERE id=? AND status='OPEN'
                    """, invoice)).isOne();
            assertThat(reject(app, "42501", "UPDATE receivables.invoice SET face_value=200000 WHERE id=?", invoice)
                    .getMessage()).contains("invoice");
            assertThat(values(app, invoiceState, invoice)).containsExactly("IN_FINANCING|1|100000");

            String quoteState = """
                    SELECT concat_ws('|', status, (valid_until='2026-10-21T09:15:00Z')::text)
                    FROM pricing.quote WHERE id=?
                    """;
            assertThat(values(app, quoteState, quote)).containsExactly("ISSUED|true");
            assertThat(execute(app, """
                    UPDATE pricing.quote SET status='ACCEPTED'
                    WHERE id=? AND status='ISSUED' AND valid_until > '2026-10-21T09:05:00Z'
                    """, quote)).isOne();
            assertThat(reject(app, "42501", "UPDATE pricing.quote SET valid_until='2026-10-22T09:15:00Z' WHERE id=?",
                    quote).getMessage()).contains("quote");
            assertThat(values(app, quoteState, quote)).containsExactly("ACCEPTED|true");

            String encumbranceState = """
                    SELECT concat_ws('|', invoice_id, status, release_reason, (released_at='2026-10-22T10:00:00Z')::text)
                    FROM receivables.invoice_encumbrance WHERE id=?
                    """;
            assertThat(values(app, encumbranceState, encumbrance)).containsExactly(invoice + "|ACTIVE");
            assertThat(execute(app, """
                    UPDATE receivables.invoice_encumbrance SET status='RELEASED', released_at='2026-10-22T10:00:00Z',
                        release_reason='PAYMENT_FAILED' WHERE id=? AND status='ACTIVE'
                    """, encumbrance)).isOne();
            assertThat(reject(app, "42501", "UPDATE receivables.invoice_encumbrance SET invoice_id=? WHERE id=?",
                    other, encumbrance).getMessage()).contains("invoice_encumbrance");
            assertThat(values(app, encumbranceState, encumbrance))
                    .containsExactly(invoice + "|RELEASED|PAYMENT_FAILED|true");
        }
    }

    @Test
    void I03_runtimeCanMoveCreditCountersButNotTheLimitOrOwnership() throws SQLException {
        try (var db = new DatabaseFixture(); var app = db.app()) {
            db.migrations().load().migrate();
            // V6 种子数据里的额度：应用不能新增额度，所以直接使用它
            var facility = UUID.fromString("50000000-0000-4000-8000-000000000001");
            String owner = "30000000-0000-4000-8000-000000000001|10000000-0000-4000-8000-000000000001"
                    + "|10000000-0000-4000-8000-000000000004";
            String state = """
                    SELECT concat_ws('|', program_id, buyer_id, funder_id, credit_limit, reserved_total, funded_total)
                    FROM credit.credit_facility WHERE id = ?
                    """;

            // ① 权限本身：整表只有 SELECT；能 UPDATE 的列恰好是两个计数器
            assertThat(values(app, """
                    SELECT privilege FROM unnest(ARRAY['SELECT', 'INSERT', 'UPDATE', 'DELETE', 'TRUNCATE']) AS p(privilege)
                    WHERE has_table_privilege(current_user, 'credit.credit_facility', privilege)
                    """)).containsExactly("SELECT");
            assertUpdateColumns(app, "credit.credit_facility", "reserved_total", "funded_total");
            assertThat(values(app, state, facility)).containsExactly(owner + "|5000000.00|0|0");

            // ② 允许：W-8 接受报价时的条件更新（读旧值、加金额、带上限条件）
            assertThat(execute(app, """
                    UPDATE credit.credit_facility SET reserved_total = reserved_total + 100000.00
                    WHERE id = ? AND reserved_total + funded_total + 100000.00 <= credit_limit
                    """, facility)).isOne();
            // 允许：放款成功后，预留转为已融资（两个计数器一起改）
            assertThat(execute(app, """
                    UPDATE credit.credit_facility
                    SET reserved_total = reserved_total - 100000.00, funded_total = funded_total + 100000.00
                    WHERE id = ?
                    """, facility)).isOne();
            String expected = owner + "|5000000.00|0.00|100000.00";
            assertThat(values(app, state, facility)).containsExactly(expected);

            // ③ 拒绝：改上限、改归属、混在计数器里偷改上限、新增、删除、清空；每次都复查数据没变
            for (String sql : List.of(
                    "UPDATE credit.credit_facility SET credit_limit = 9999999.00 WHERE id = ?",
                    "UPDATE credit.credit_facility SET program_id = gen_random_uuid() WHERE id = ?",
                    "UPDATE credit.credit_facility SET buyer_id = gen_random_uuid() WHERE id = ?",
                    "UPDATE credit.credit_facility SET funder_id = gen_random_uuid() WHERE id = ?",
                    "UPDATE credit.credit_facility SET reserved_total = 0.00, credit_limit = 1.00 WHERE id = ?",
                    "DELETE FROM credit.credit_facility WHERE id = ?")) {
                assertThat(reject(app, "42501", sql, facility).getMessage()).as(sql).contains("credit_facility");
                assertThat(values(app, state, facility)).as(sql).containsExactly(expected);
            }
            for (String sql : List.of("""
                    INSERT INTO credit.credit_facility (id, program_id, buyer_id, funder_id, credit_limit)
                    VALUES (gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 1.00)
                    """, "TRUNCATE credit.credit_facility")) {
                assertThat(reject(app, "42501", sql).getMessage()).as(sql).contains("credit_facility");
                assertThat(values(app, state, facility)).as(sql).containsExactly(expected);
            }
        }
    }

    private static void assertUpdateColumns(Connection app, String table, String... columns) throws SQLException {
        assertThat(values(app, "SELECT has_table_privilege(current_user, ?, 'UPDATE')::text", table))
                .as(table).containsExactly("false");
        assertThat(values(app, """
                SELECT attname FROM pg_attribute WHERE attrelid=?::regclass AND attnum>0 AND NOT attisdropped
                  AND has_column_privilege(current_user, attrelid, attnum, 'UPDATE')
                """, table)).as(table).containsExactlyInAnyOrder(columns);
    }
}
