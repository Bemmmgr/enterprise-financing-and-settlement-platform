package io.github.bemmmgr.efsp.infrastructure;

import java.sql.SQLException;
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
}
