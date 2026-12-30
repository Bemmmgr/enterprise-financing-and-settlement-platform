package io.github.bemmmgr.efsp.infrastructure;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.execute;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.reject;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

class CoreConstraintTests {
    @Test
    void D76_identityAndProgramEnforceLocalParentsAndEnrollmentTerms() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("1").load().migrate();
            assertThat(values(owner, """
                    SELECT schemaname || '.' || tablename FROM pg_tables
                    WHERE schemaname IN ('identity','program') AND tableowner = current_user
                    """)).containsExactlyInAnyOrder("identity.organization", "identity.app_user",
                    "program.program", "program.supplier_enrollment");

            var supplier = UUID.randomUUID();
            execute(owner, """
                    INSERT INTO identity.organization (id, name, type, country)
                    VALUES (?, 'Example', 'SUPPLIER', 'PL')
                    """, supplier);
            String user = """
                    INSERT INTO identity.app_user (id, email, organization_id, role)
                    VALUES (gen_random_uuid(), ?, ?, ?)
                    """;
            execute(owner, user, "user@example.test", supplier, "SUPPLIER");
            assertThat(reject(owner, "23505", user, "user@example.test", supplier, "SUPPLIER").getMessage())
                    .contains("uq_app_user_email");
            assertThat(reject(owner, "23503", user, "other@example.test", UUID.randomUUID(), "SUPPLIER").getMessage())
                    .contains("fk_app_user_organization");
            assertThat(reject(owner, "23514", user, "other@example.test", supplier, "INVALID").getMessage())
                    .contains("ck_app_user_role");

            var program = UUID.randomUUID();
            String createProgram = """
                    INSERT INTO program.program (id, buyer_id, funder_id, currency, min_tenor_days, max_tenor_days,
                        stale_days, grace_business_days, execution_window_business_days, notice_lead_business_days,
                        auto_accept, quote_validity_minutes)
                    VALUES (?, gen_random_uuid(), gen_random_uuid(), ?, 20, ?, 30, 3, 2, 10, true, 15)
                    """;
            execute(owner, createProgram, program, "EUR", 180);
            assertThat(reject(owner, "23514", createProgram, UUID.randomUUID(), "EUR", 19).getMessage())
                    .contains("ck_program_tenor");
            assertThat(reject(owner, "23514", createProgram, UUID.randomUUID(), "USD", 180).getMessage())
                    .contains("ck_program_currency");

            String enroll = """
                    INSERT INTO program.supplier_enrollment (id, program_id, supplier_id, status, payout_name, payout_iban)
                    VALUES (gen_random_uuid(), ?, ?, 'ACTIVE', ?, ?)
                    """;
            execute(owner, enroll, program, supplier, "Example Sp. z o.o.", "PL-test");
            assertThat(reject(owner, "23505", enroll, program, supplier, "Example Sp. z o.o.", "PL-test").getMessage())
                    .contains("uq_enrollment_program_supplier");
            assertThat(reject(owner, "23503", enroll, UUID.randomUUID(), supplier, "Example", "PL-test").getMessage())
                    .contains("fk_enrollment_program");
            assertThat(reject(owner, "23514", enroll, program, UUID.randomUUID(), "  ", "PL-test").getMessage())
                    .contains("ck_enrollment_payout_name");
            assertThat(reject(owner, "23514", enroll, program, UUID.randomUUID(), "Example", "  ").getMessage())
                    .contains("ck_enrollment_payout_iban");
        }
    }

    private static final String INSERT_INVOICE = """
            INSERT INTO receivables.invoice
                (id, program_id, buyer_id, supplier_id, invoice_number, face_value, currency,
                 issue_date, due_date, adjusted_due_date, buyer_approved_at, commitment_at, commitment_ref, status)
            VALUES (?, ?, ?, ?, ?, ?, 'EUR', DATE '2026-10-01', DATE '2026-12-19', DATE '2026-12-21',
                    '2026-10-02T09:00:00Z', '2026-10-02T10:00:00Z', 'commit-1', 'OPEN')
            """;

    private static final String ENCUMBER = """
            INSERT INTO receivables.invoice_encumbrance (id, invoice_id, financing_id, status, created_at)
            VALUES (gen_random_uuid(), ?, gen_random_uuid(), 'ACTIVE', '2026-10-05T09:00:00Z')
            """;

    private static UUID newInvoice(Connection owner, String number) throws SQLException {
        var id = UUID.randomUUID();
        execute(owner, INSERT_INVOICE, id, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), number, 100000);
        return id;
    }

    @Test
    void I01_releaseHistoryAllowsAnotherFinancingAndIndependentInvoices() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("2").load().migrate();
            var invoice = newInvoice(owner, "INV-001");
            var other = newInvoice(owner, "INV-002");
            for (int attempt = 0; attempt < 2; attempt++) {
                assertThat(execute(owner, ENCUMBER, invoice)).isOne();
                assertThat(execute(owner, """
                        UPDATE receivables.invoice_encumbrance
                        SET status='RELEASED', released_at='2026-10-05T09:01:00Z', release_reason='PAYMENT_FAILED'
                        WHERE invoice_id=? AND status='ACTIVE'
                        """, invoice)).isOne();
            }
            assertThat(execute(owner, ENCUMBER, invoice)).isOne();
            assertThat(execute(owner, ENCUMBER, other)).isOne();
            assertThat(values(owner, "SELECT status FROM receivables.invoice_encumbrance WHERE invoice_id=?", invoice))
                    .containsExactlyInAnyOrder("RELEASED", "RELEASED", "ACTIVE");
        }
    }

    @Test
    void I01_oneActiveEncumbrancePerInvoice() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("2").load().migrate();
            var invoice = newInvoice(owner, "INV-001");
            assertThat(execute(owner, ENCUMBER, invoice)).isOne();

            // Only the invoice is reused. Each attempt has fresh encumbrance and financing IDs.
            var conflict = reject(owner, "23505", ENCUMBER, invoice);
            var indexes = values(owner, """
                    SELECT indexrelid::regclass::text FROM pg_index
                    WHERE indrelid='receivables.invoice_encumbrance'::regclass
                      AND indisvalid AND indisunique AND indnkeyatts=1 AND indpred IS NOT NULL
                      AND pg_get_indexdef(indexrelid, 1, true) = 'invoice_id'
                    """);
            assertThat(indexes).hasSize(1);
            String index = indexes.getFirst();
            assertThat(conflict.getMessage()).contains(index.substring(index.lastIndexOf('.') + 1));
            assertThat(values(owner, """
                    SELECT pg_get_expr(indpred, indrelid) FROM pg_index WHERE indexrelid=?::regclass
                    """, index)).singleElement().asString().contains("status", "'ACTIVE'");
            assertThat(values(owner, "SELECT status FROM receivables.invoice_encumbrance WHERE invoice_id=?", invoice))
                    .containsExactly("ACTIVE");
        }
    }

    @Test
    void F12_importAndInvoiceKeysAreScopedToTheirOwners() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("2").load().migrate();
            var buyer = UUID.randomUUID();
            var program = UUID.randomUUID();
            var supplier = UUID.randomUUID();
            String batch = """
                    INSERT INTO receivables.import_batch
                        (id, buyer_id, idempotency_key, received_at, accepted_count, rejected_lines)
                    VALUES (gen_random_uuid(), ?, 'batch-1', '2026-10-02T10:00:00Z', 1, '[]')
                    """;
            execute(owner, batch, buyer);
            execute(owner, batch, UUID.randomUUID());
            assertThat(reject(owner, "23505", batch, buyer).getMessage()).contains("uq_batch_buyer_key");

            execute(owner, INSERT_INVOICE, UUID.randomUUID(), program, buyer, supplier, "INV-001", 100000);
            execute(owner, INSERT_INVOICE, UUID.randomUUID(), program, buyer, UUID.randomUUID(), "INV-001", 100000);
            assertThat(reject(owner, "23505", INSERT_INVOICE, UUID.randomUUID(), program, buyer, supplier,
                    "INV-001", 100000).getMessage()).contains("uq_invoice_buyer_supplier_number");
            assertThat(reject(owner, "23503", ENCUMBER, UUID.randomUUID()).getMessage())
                    .contains("fk_encumbrance_invoice");
        }
    }

    @Test
    void F13_invoiceRejectsInvalidAmountsCurrenciesAndStates() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("2").load().migrate();
            var invoice = newInvoice(owner, "INV-001");
            for (String amount : List.of("-1", "0", "0.001", "NaN", "Infinity")) {
                assertThat(reject(owner, "23514", "UPDATE receivables.invoice SET face_value=?::numeric WHERE id=?",
                        amount, invoice).getMessage()).contains("ck_invoice_face_value");
            }
            assertThat(reject(owner, "23514", "UPDATE receivables.invoice SET currency='USD' WHERE id=?", invoice)
                    .getMessage()).contains("ck_invoice_currency");
            assertThat(reject(owner, "23514", "UPDATE receivables.invoice SET status='INVALID' WHERE id=?", invoice)
                    .getMessage()).contains("ck_invoice_status");
            assertThat(reject(owner, "23502", "UPDATE receivables.invoice SET face_value=NULL WHERE id=?", invoice)
                    .getMessage()).contains("face_value");
        }
    }

    @Test
    void F22_replacementQuotesPreserveHistoryAndRequireAPricingVersion() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("2").load().migrate();
            var program = UUID.randomUUID();
            var invoice = UUID.randomUUID();
            execute(owner, INSERT_INVOICE, invoice, program, UUID.randomUUID(), UUID.randomUUID(), "INV-001", 100000);
            var version = UUID.randomUUID();
            execute(owner, """
                    INSERT INTO pricing.pricing_version (id, program_id, annual_rate, day_count_basis, effective_from)
                    VALUES (?, ?, 0.06, 'ACT/360', DATE '2026-01-01')
                    """, version, program);
            String quote = """
                    INSERT INTO pricing.quote (id, invoice_id, pricing_version_id, planned_payment_date,
                        days_financed, discount, purchase_price, valid_until, status)
                    VALUES (gen_random_uuid(), ?, ?, DATE '2026-10-22', 60, 1000, 99000, '2026-10-21T09:15:00Z', ?)
                    """;
            execute(owner, quote, invoice, version, "SUPERSEDED");
            execute(owner, quote, invoice, version, "ISSUED");
            assertThat(values(owner, "SELECT status FROM pricing.quote WHERE invoice_id=?", invoice))
                    .containsExactlyInAnyOrder("SUPERSEDED", "ISSUED");
            assertThat(reject(owner, "23503", quote, invoice, UUID.randomUUID(), "ISSUED").getMessage())
                    .contains("fk_quote_pricing_version");
            assertThat(reject(owner, "23514", quote, invoice, version, "INVALID").getMessage())
                    .contains("ck_quote_status");
        }
    }

    private static final String INSERT_FINANCING = """
            INSERT INTO financing.financing
                (id, invoice_id, quote_id, pricing_version_id, face_value, discount, purchase_price,
                 planned_payment_date, execute_by, locked_at, repayment_reference, status, maturity_status)
            VALUES (?, ?, ?, gen_random_uuid(), 100000, 1000, 99000, DATE '2026-10-22',
                    '2026-10-26T22:59:59Z', '2026-10-21T09:05:00Z', ?, 'ACCEPTED', 'NOT_DUE')
            """;

    @Test
    void I14_I21_financingLocksPricesAndRequiresDistinctQuotesAndReferences() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("3").load().migrate();
            var invoice = UUID.randomUUID();
            var quote = UUID.randomUUID();
            var id = UUID.randomUUID();
            execute(owner, INSERT_FINANCING, id, invoice, quote, "REF-1");
            assertThat(reject(owner, "23505", INSERT_FINANCING, UUID.randomUUID(), invoice, quote, "REF-2")
                    .getMessage()).contains("uq_financing_quote");
            assertThat(reject(owner, "23505", INSERT_FINANCING, UUID.randomUUID(), invoice, UUID.randomUUID(), "REF-1")
                    .getMessage()).contains("uq_financing_reference");
            assertThat(reject(owner, "23514", "UPDATE financing.financing SET purchase_price=99000.01 WHERE id=?", id)
                    .getMessage()).contains("ck_financing_locked_price");
            assertThat(reject(owner, "23514", "UPDATE financing.financing SET status='INVALID' WHERE id=?", id)
                    .getMessage()).contains("ck_financing_status");
            assertThat(reject(owner, "23514", "UPDATE financing.financing SET maturity_status='INVALID' WHERE id=?", id)
                    .getMessage()).contains("ck_financing_maturity");
            execute(owner, "UPDATE financing.financing SET status='REJECTED_BY_FUNDER' WHERE id=?", id);
            assertThat(execute(owner, INSERT_FINANCING, UUID.randomUUID(), invoice, UUID.randomUUID(), "REF-2")).isOne();
        }
    }

    @Test
    void I20_decisionAssignmentAndNoticeEachRequireOneExistingFinancing() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("3").load().migrate();
            var id = UUID.randomUUID();
            execute(owner, INSERT_FINANCING, id, UUID.randomUUID(), UUID.randomUUID(), "REF-1");
            for (String insert : List.of("""
                    INSERT INTO financing.funder_decision (financing_id, decision, checked_conditions, decided_at)
                    VALUES (?, 'APPROVED', '{}', '2026-10-21T09:06:00Z')
                    """, """
                    INSERT INTO financing.assignment (financing_id, effective_at, basis)
                    VALUES (?, '2026-10-22T09:00:00Z', 'V1_EXECUTION_EVIDENCE')
                    """, """
                    INSERT INTO financing.assignment_notice
                        (id, financing_id, content_version, repayment_reference, status, available_at)
                    VALUES (gen_random_uuid(), ?, 'v1', 'REF-1', 'AVAILABLE', '2026-10-22T09:00:00Z')
                    """)) {
                assertThat(execute(owner, insert, id)).isOne();
                reject(owner, "23505", insert, id);
                reject(owner, "23503", insert, UUID.randomUUID());
            }
        }
    }

    @Nested
    class CreditBoundaries {
        private final UUID facilityId = UUID.randomUUID();
        private final UUID reservationId = UUID.randomUUID();
        private final UUID programId = UUID.randomUUID();
        private final UUID financingId = UUID.randomUUID();
        private DatabaseFixture db;
        private Connection owner;

        @BeforeEach
        void prepareCreditRows() throws SQLException {
            db = new DatabaseFixture();
            db.migrations().target("3").load().migrate();
            owner = db.owner();
            execute(owner, """
                    INSERT INTO credit.credit_facility
                        (id, program_id, funder_id, buyer_id, credit_limit, reserved_total, funded_total)
                    VALUES (?, ?, gen_random_uuid(), gen_random_uuid(), 150000.00, 100000.00, 0.00)
                    """, facilityId, programId);
            execute(owner, """
                    INSERT INTO credit.credit_reservation
                        (id, facility_id, financing_id, amount, status, released_amount)
                    VALUES (?, ?, ?, 100000.00, 'RESERVED', 0.00)
                    """, reservationId, facilityId, financingId);
        }

        @AfterEach
        void closeDatabase() throws SQLException {
            try {
                if (owner != null) owner.close();
            } finally {
                if (db != null) db.close();
            }
        }

        private static final String FACILITY = "UPDATE credit.credit_facility SET %s WHERE id = ?";
        private static final String RESERVATION = "UPDATE credit.credit_reservation SET %s WHERE id = ?";

        // 期望成功：恰好改动 1 行。这类改动会真正提交，后面的步骤在它的基础上继续
        private void accepts(String template, UUID id, String assignments) throws SQLException {
            assertThat(execute(owner, template.formatted(assignments), id)).as(assignments).isOne();
        }

        // 期望被拒绝：检查 SQLSTATE 和约束名。reject 无论成败都会回滚，所以数据回到执行之前
        // 一个坏值可能同时违反两条规则，PostgreSQL 只报一条，所以允许命中列出的任意一条
        private void rejects(String template, UUID id, String assignments, String state, String... names)
                throws SQLException {
            var error = reject(owner, state, template.formatted(assignments), id);
            assertThat(error.getMessage()).as(assignments).containsAnyOf(names);
        }

        private void facilityAccepts(String set) throws SQLException {
            accepts(FACILITY, facilityId, set);
        }

        private void facilityRejects(String set, String... constraints) throws SQLException {
            rejects(FACILITY, facilityId, set, "23514", constraints);
        }

        private void reservationAccepts(String set) throws SQLException {
            accepts(RESERVATION, reservationId, set);
        }

        private void reservationRejects(String set, String... constraints) throws SQLException {
            rejects(RESERVATION, reservationId, set, "23514", constraints);
        }

        // NULL 由 NOT NULL 拦截（23502），报错信息里会出现列名
        private void rejectsNull(String template, UUID id, String column) throws SQLException {
            rejects(template, id, column + " = NULL", "23502", column);
        }

        @Test
        void I03_zeroExposureAndExactLimit() throws SQLException {
            // 零敞口：两个计数器都为 0
            facilityAccepts("reserved_total = 0.00, funded_total = 0.00");
            // 恰好用满：50,000 + 100,000 = 150,000 = 上限，必须允许
            facilityAccepts("reserved_total = 50000.00, funded_total = 100000.00");
            assertThat(values(owner, """
                    SELECT (reserved_total + funded_total = credit_limit)::text
                    FROM credit.credit_facility WHERE id = ?
                    """, facilityId)).containsExactly("true");
        }

        @Test
        void I03_negativeCounters() throws SQLException {
            // 合计仍在上限内，只有“非负”这一条被违反
            facilityRejects("reserved_total = -0.01", "ck_facility_reserved_total");
            facilityRejects("funded_total = -0.01", "ck_facility_funded_total");
        }

        @Test
        void I03_combinedExposureOneCentOverLimit() throws SQLException {
            // 单看每个计数器都没超过上限，合起来多 1 分：只有合计规则能发现
            facilityRejects("reserved_total = 100000.00, funded_total = 50000.01", "ck_facility_exposure");
        }

        @Test
        void I03_facilityAmountPrecisionAndNulls() throws SQLException {
            // 精确到分的合法值（会提交）
            facilityAccepts("credit_limit = 150000.01");
            facilityAccepts("reserved_total = 100000.01");
            facilityAccepts("funded_total = 0.01");
            // 分以下的小数：选的值不会让合计超限，所以只会违反本列的格式规则
            facilityRejects("credit_limit = 150000.011", "ck_facility_limit");
            facilityRejects("reserved_total = 100000.011", "ck_facility_reserved_total");
            facilityRejects("funded_total = 0.011", "ck_facility_funded_total");
            // 非有限值和 NULL：逐列检查
            for (String column : List.of("credit_limit", "reserved_total", "funded_total")) {
                String own = column.equals("credit_limit") ? "ck_facility_limit" : "ck_facility_" + column;
                for (String value : List.of("'NaN'", "'Infinity'", "'-Infinity'")) {
                    facilityRejects(column + " = " + value + "::numeric", own, "ck_facility_exposure");
                }
                rejectsNull(FACILITY, facilityId, column);
            }
        }

        @Test
        void I04_zeroPartialAndFullRelease() throws SQLException {
            reservationAccepts("released_amount = 0.00");                                    // 未释放
            reservationAccepts("released_amount = 60000.00, status = 'PARTIALLY_RELEASED'"); // 部分释放
            reservationAccepts("released_amount = 100000.00, status = 'RELEASED'");          // 全额释放：等于原金额，必须允许
        }

        @Test
        void I04_releaseOutsideOriginalAmount() throws SQLException {
            reservationRejects("released_amount = -0.01", "ck_reservation_released_amount");
            reservationRejects("released_amount = 100000.01", "ck_reservation_release_bound");
        }

        @Test
        void I04_originalAmountMustBePositive() throws SQLException {
            reservationAccepts("amount = 0.01");  // 释放额为 0，最小正金额 1 分是合法的
            reservationRejects("amount = 0.00", "ck_reservation_amount");
            // 负金额同时让“释放额 ≤ 原金额”不成立（0 > -0.01），两条都算命中
            reservationRejects("amount = -0.01", "ck_reservation_amount", "ck_reservation_release_bound");
        }

        @Test
        void I04_reservationAmountPrecisionAndNulls() throws SQLException {
            reservationAccepts("amount = 100000.01");
            reservationAccepts("released_amount = 0.01");
            reservationRejects("amount = 100000.011", "ck_reservation_amount");
            reservationRejects("released_amount = 0.011", "ck_reservation_released_amount");
            for (String column : List.of("amount", "released_amount")) {
                for (String value : List.of("'NaN'", "'Infinity'", "'-Infinity'")) {
                    reservationRejects(column + " = " + value + "::numeric",
                            "ck_reservation_" + column, "ck_reservation_release_bound");
                }
                rejectsNull(RESERVATION, reservationId, column);
            }
        }

        @Test
        void I04_reservationStatusDomain() throws SQLException {
            for (String status : List.of("RESERVED", "FUNDED", "PARTIALLY_RELEASED", "RELEASED", "CANCELLED")) {
                reservationAccepts("status = '" + status + "'");
            }
            reservationRejects("status = 'UNKNOWN'", "ck_reservation_status");
            rejectsNull(RESERVATION, reservationId, "status");
        }
    }

    private static final String INSERT_INSTRUCTION = """
            INSERT INTO payment.payment_instruction
                (id, operation_id, financing_id, financing_ref, amount, currency, beneficiary_name,
                 beneficiary_iban, planned_payment_date, execute_by, remittance_info, status, created_at)
            VALUES (gen_random_uuid(), ?, ?, 'FIN-1', 99000.00, 'EUR', 'Polsteel Sp. z o.o.',
                    'PL-test', DATE '2026-10-22', '2026-10-26T22:59:59Z', 'EFSP FIN-1', 'CREATED',
                    '2026-10-21T09:06:00Z')
            """;

    @Test
    void I05_onePaymentOperationPerFinancing() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            var financing = UUID.randomUUID();
            execute(owner, INSERT_INSTRUCTION, "op-1", financing);
            assertThat(reject(owner, "23505", INSERT_INSTRUCTION, "op-1", UUID.randomUUID()).getMessage())
                    .contains("uq_instruction_operation");
            assertThat(reject(owner, "23505", INSERT_INSTRUCTION, "op-2", financing).getMessage())
                    .contains("uq_instruction_financing");
            String update = "UPDATE payment.payment_instruction SET %s WHERE operation_id='op-1'";
            assertThat(reject(owner, "23514", update.formatted("beneficiary_name='  '")).getMessage())
                    .contains("ck_instruction_name");
            assertThat(reject(owner, "23514", update.formatted("attempts=-1")).getMessage())
                    .contains("ck_instruction_attempts");
            assertThat(reject(owner, "23514", update.formatted("status='EXECUTED'")).getMessage())
                    .contains("ck_instruction_execution");
            assertThat(execute(owner, update.formatted(
                    "status='EXECUTED', bank_reference='B-1', executed_at='2026-10-22T09:00:00Z'"))).isOne();
        }
    }

    @Test
    void X35_reportsPreserveOriginalTextAndAllowUnmatchedOperations() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            execute(owner, INSERT_INSTRUCTION, "op-1", UUID.randomUUID());
            String insert = """
                    INSERT INTO payment.payment_status_report
                        (message_id, operation_id, matched_operation_id, external_status, status_sequence,
                         reported_at, received_at, raw_payload)
                    VALUES (?, ?, ?, 'ACCEPTED', 1, '2026-10-22T08:00:00Z', '2026-10-22T08:00:01Z', ?)
                    """;
            var message = UUID.randomUUID();
            String raw = "  {\n  \"traceId\": \"Łódź\", \"messageId\": \"" + message
                    + "\", \"payload\": { \"status\":\"ACCEPTED\", \"operationId\":\"op-1\", \"statusSequence\":1 }}\n";
            execute(owner, insert, message, "op-1", "op-1", raw);
            assertThat(values(owner, "SELECT raw_payload FROM payment.payment_status_report WHERE message_id=?", message))
                    .containsExactly(raw);
            assertThat(execute(owner, insert, UUID.randomUUID(), "op-1", "op-1", "{}")).isOne();
            assertThat(execute(owner, insert, UUID.randomUUID(), "unknown", null, "{}")).isOne();
            reject(owner, "23505", insert, message, "op-1", "op-1", raw);
            assertThat(reject(owner, "23503", insert, UUID.randomUUID(), "unknown", "unknown", "{}").getMessage())
                    .contains("fk_report_instruction");
            assertThat(reject(owner, "23514", insert, UUID.randomUUID(), "unknown", "op-1", "{}").getMessage())
                    .contains("ck_report_match");
        }
    }

    @Test
    void I06_terminalReportsRequireEvidence() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            String report = """
                    INSERT INTO payment.payment_status_report
                        (message_id, operation_id, external_status, status_sequence, reported_at, received_at,
                         executed_at, bank_reference, reason_code, raw_payload)
                    VALUES (gen_random_uuid(), 'external', ?, 3, '2026-10-22T09:00:00Z', '2026-10-22T09:00:01Z',
                            ?::timestamptz, ?, ?, '{}')
                    """;
            String time = "2026-10-22T09:00:00Z";
            assertThat(execute(owner, report, "EXECUTED", time, "B-1", null)).isOne();
            assertThat(reject(owner, "23514", report, "EXECUTED", null, "B-1", null).getMessage())
                    .contains("ck_report_execution");
            assertThat(reject(owner, "23514", report, "EXECUTED", time, null, null).getMessage())
                    .contains("ck_report_execution");
            for (String status : List.of("REJECTED", "CANCELLED")) {
                assertThat(execute(owner, report, status, null, null, "REASON")).isOne();
                assertThat(reject(owner, "23514", report, status, null, null, null).getMessage())
                        .contains("ck_report_reason");
            }
        }
    }

    @Test
    void I08_relaySelectsOnlyPendingMessagesInIdOrder() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            String enqueue = """
                    INSERT INTO shared.outbox (message_id, topic, message_key, envelope, created_at)
                    VALUES (?, 'efsp.payment-instructions.v1', 'op-1', '{}', '2026-10-21T09:06:00Z')
                    """;
            var first = UUID.randomUUID();
            var second = UUID.randomUUID();
            execute(owner, enqueue, first);
            execute(owner, enqueue, second);
            assertThat(reject(owner, "23505", enqueue, first).getMessage()).contains("uq_outbox_message");
            String pending = """
                    SELECT message_id FROM shared.outbox WHERE published_at IS NULL
                    ORDER BY id LIMIT 10 FOR UPDATE SKIP LOCKED
                    """;
            owner.setAutoCommit(false);
            assertThat(values(owner, pending)).containsExactly(first.toString(), second.toString());
            assertThat(execute(owner, """
                    UPDATE shared.outbox SET published_at='2026-10-21T09:07:00Z' WHERE message_id=?
                    """, first)).isOne();
            owner.commit();
            assertThat(values(owner, pending)).containsExactly(second.toString());
            owner.commit();
        }
    }

    @Test
    void I08_outboxHasNonUniquePartialIndexForPendingMessages() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            assertThat(values(owner, """
                    SELECT pg_get_expr(i.indpred, i.indrelid)
                    FROM pg_index i
                    JOIN pg_class c ON c.oid = i.indexrelid
                    JOIN pg_am am ON am.oid = c.relam
                    WHERE i.indrelid = 'shared.outbox'::regclass
                      AND i.indisvalid AND NOT i.indisunique AND i.indpred IS NOT NULL
                      AND am.amname = 'btree' AND i.indnkeyatts = 1
                      AND pg_get_indexdef(i.indexrelid, 1, true) = 'id'
                    """)).containsExactly("(published_at IS NULL)");
        }
    }

    @Test
    void D72_messageDeduplicationSurvivesRollbacksAndHasOneConflictKey() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            assertThat(values(owner, """
                    SELECT indisprimary::text FROM pg_index
                    WHERE indrelid='shared.processed_message'::regclass AND indisunique
                    """)).containsExactly("true");
            String insert = """
                    INSERT INTO shared.processed_message (message_id, processed_at)
                    VALUES (?, '2026-10-22T09:01:00Z')
                    """;
            String consume = insert + " ON CONFLICT DO NOTHING";
            var message = UUID.randomUUID();
            owner.setAutoCommit(false);
            assertThat(execute(owner, consume, message)).isOne();
            owner.rollback();
            owner.setAutoCommit(true);
            assertThat(execute(owner, consume, message)).isOne();
            assertThat(execute(owner, consume, message)).isZero();
            reject(owner, "23505", insert, message);
        }
    }

    @Test
    void D72_requestKeyIsScopedToPrincipalAndPreservesTheOriginalResponse() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("4").load().migrate();
            String insert = """
                    INSERT INTO shared.idempotency_record (principal, idempotency_key, request_digest, created_at)
                    VALUES (?, 'key-1', ?, '2026-10-21T09:00:00Z')
                    """;
            String reserve = insert + " ON CONFLICT (principal, idempotency_key) DO NOTHING";
            owner.setAutoCommit(false);
            assertThat(execute(owner, reserve, "supplier-a", "digest-1")).isOne();
            assertThat(execute(owner, """
                    UPDATE shared.idempotency_record
                    SET response_status=201, response_body='{}', completed_at='2026-10-21T09:00:01Z'
                    WHERE principal='supplier-a' AND idempotency_key='key-1'
                    """)).isOne();
            owner.commit();
            assertThat(execute(owner, reserve, "supplier-a", "digest-2")).isZero();
            assertThat(values(owner, """
                    SELECT concat_ws('|',request_digest,response_status,response_body) FROM shared.idempotency_record
                    WHERE principal='supplier-a' AND idempotency_key='key-1'
                    """)).containsExactly("digest-1|201|{}");
            assertThat(execute(owner, reserve, "supplier-b", "digest-2")).isOne();
            owner.rollback();
            owner.setAutoCommit(true);
            reject(owner, "23505", insert, "supplier-a", "digest-1");
        }
    }

    @Test
    void I10_oneGroupPerSourceWithMultiplePostings() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("5").load().migrate();
            var group = UUID.randomUUID();
            var program = UUID.randomUUID();
            String insertGroup = """
                    INSERT INTO ledger.posting_group (id, source_key, source_type, posting_date, recorded_at)
                    VALUES (?, ?, 'PAYMENT', DATE '2026-10-22', '2026-10-22T09:00:00Z')
                    """;
            String insertPosting = """
                    INSERT INTO ledger.posting
                        (id, posting_group_id, program_id, account, direction, amount, currency)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?::numeric, 'EUR')
                    """;
            owner.setAutoCommit(false);
            execute(owner, insertGroup, group, "op-1:EXECUTED");
            execute(owner, insertPosting, group, program, "PURCHASED_RECEIVABLES", "DEBIT", "100000.00");
            execute(owner, insertPosting, group, program, "CASH_CLEARING", "CREDIT", "99000.00");
            execute(owner, insertPosting, group, program, "UNAMORTIZED_DISCOUNT", "CREDIT", "1000.00");
            owner.commit();
            owner.setAutoCommit(true);
            assertThat(values(owner, "SELECT count(*) FROM ledger.posting WHERE posting_group_id=?", group))
                    .containsExactly("3");
            assertThat(reject(owner, "23505", insertGroup, UUID.randomUUID(), "op-1:EXECUTED")
                    .getMessage()).contains("uq_group_source");
            String deduplicate = insertGroup + " ON CONFLICT (source_key) DO NOTHING";
            assertThat(execute(owner, deduplicate, UUID.randomUUID(), "op-1:EXECUTED")).isZero();
            owner.setAutoCommit(false);
            assertThat(execute(owner, deduplicate, UUID.randomUUID(), "op-2:EXECUTED")).isOne();
            owner.rollback();
            owner.setAutoCommit(true);

            assertThat(reject(owner, "23503", insertPosting, UUID.randomUUID(), program,
                    "CASH_CLEARING", "DEBIT", "1.00").getMessage()).contains("fk_posting_group");
            assertThat(reject(owner, "23514", insertPosting, group, program,
                    "INVALID", "DEBIT", "1.00").getMessage()).contains("ck_posting_account");
            assertThat(reject(owner, "23514", insertPosting, group, program,
                    "CASH_CLEARING", "INVALID", "1.00").getMessage()).contains("ck_posting_direction");
            for (String amount : List.of("0", "-1", "0.001", "NaN", "Infinity")) {
                assertThat(reject(owner, "23514", insertPosting, group, program,
                        "CASH_CLEARING", "DEBIT", amount).getMessage()).contains("ck_posting_amount");
            }
        }
    }

    @Test
    void I17_auditDistinguishesUserAndSystemActorsAndRestrictsDetails() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().target("5").load().migrate();
            String insert = """
                    INSERT INTO operations.audit_entry
                        (id, actor_user_id, actor_role, organization_id, action, subject_type, subject_id, at, details)
                    VALUES (gen_random_uuid(), ?, ?, ?, 'STATUS_CHANGED', 'FINANCING', 'fin-1',
                            '2026-10-22T09:00:00Z', ?::jsonb)
                    """;
            var user = UUID.randomUUID();
            var organization = UUID.randomUUID();
            assertThat(execute(owner, insert, user, "SUPPLIER", organization, "{\"toStatus\":\"ACCEPTED\"}")).isOne();
            assertThat(execute(owner, insert, null, "SYSTEM", null, "{}")).isOne();
            assertThat(reject(owner, "23514", insert, user, "SYSTEM", null, "{}").getMessage())
                    .contains("ck_audit_actor");
            assertThat(reject(owner, "23514", insert, null, "SUPPLIER", organization, "{}").getMessage())
                    .contains("ck_audit_actor");
            for (String details : List.of("{\"email\":\"forbidden\"}", "{\"request\":{}}",
                    "{\"reasonCode\":{\"token\":\"forbidden\"}}", "{\"toStatus\":null}")) {
                assertThat(reject(owner, "23514", insert, null, "SYSTEM", null, details).getMessage())
                        .contains("ck_audit_details");
            }
        }
    }
}
