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
}
