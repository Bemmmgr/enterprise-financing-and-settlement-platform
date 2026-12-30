package io.github.bemmmgr.efsp.infrastructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

import org.junit.jupiter.api.Test;

import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

class DatabaseMigrationTests {
    @Test
    void D76_coreTablesBelongToMigratorAndOnlyReferenceLocalParents() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().load().migrate();
            assertThat(values(owner, """
                    SELECT schemaname || '.' || tablename FROM pg_tables
                    WHERE schemaname NOT IN ('pg_catalog', 'information_schema', 'flyway_meta')
                      AND tableowner = 'efsp_core_migrate'
                    """)).containsExactlyInAnyOrder(
                    "identity.organization", "identity.app_user", "program.program", "program.supplier_enrollment",
                    "receivables.import_batch", "receivables.invoice", "receivables.invoice_encumbrance",
                    "pricing.pricing_version", "pricing.quote", "financing.financing", "financing.funder_decision",
                    "financing.assignment", "financing.assignment_notice", "credit.credit_facility",
                    "credit.credit_reservation", "payment.payment_instruction", "payment.payment_status_report",
                    "shared.outbox", "shared.processed_message", "shared.idempotency_record",
                    "ledger.posting_group", "ledger.posting", "operations.audit_entry");

            assertThat(values(owner, """
                    SELECT conrelid::regclass || ' ' || pg_get_constraintdef(oid)
                    FROM pg_constraint WHERE contype = 'f'
                    """)).containsExactlyInAnyOrder(
                    "identity.app_user FOREIGN KEY (organization_id) REFERENCES identity.organization(id)",
                    "program.supplier_enrollment FOREIGN KEY (program_id) REFERENCES program.program(id)",
                    "receivables.invoice_encumbrance FOREIGN KEY (invoice_id) REFERENCES receivables.invoice(id)",
                    "pricing.quote FOREIGN KEY (pricing_version_id) REFERENCES pricing.pricing_version(id)",
                    "financing.funder_decision FOREIGN KEY (financing_id) REFERENCES financing.financing(id)",
                    "financing.assignment FOREIGN KEY (financing_id) REFERENCES financing.financing(id)",
                    "financing.assignment_notice FOREIGN KEY (financing_id) REFERENCES financing.financing(id)",
                    "credit.credit_reservation FOREIGN KEY (facility_id) REFERENCES credit.credit_facility(id)",
                    "payment.payment_status_report FOREIGN KEY (matched_operation_id) REFERENCES payment.payment_instruction(operation_id)",
                    "ledger.posting FOREIGN KEY (posting_group_id) REFERENCES ledger.posting_group(id)");
        }
    }

    @Test
    void D74_coreHistoryMatchesManifestAndSurvivesRerun() throws IOException, SQLException {
        var manifest = Files.readAllLines(Path.of(System.getProperty("efsp.manifest")));
        assertThat(manifest.getFirst()).isEqualTo("database=efsp_core");
        var scripts = manifest.subList(1, manifest.size());
        assertThat(scripts).isNotEmpty().doesNotHaveDuplicates();
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            assertThat(db.migrations().load().migrate().migrationsExecuted).isEqualTo(scripts.size());
            db.migrations().load().validate();
            String history = """
                    SELECT concat_ws('|',version,script,checksum,installed_by,success)
                    FROM flyway_meta.flyway_schema_history WHERE type='SQL' ORDER BY installed_rank
                    """;
            var before = values(owner, history);
            assertThat(before).hasSize(scripts.size());
            for (int i = 0; i < scripts.size(); i++) {
                assertThat(before.get(i)).startsWith((i + 1) + "|" + scripts.get(i) + "|")
                        .matches(".+[|]-?[0-9]+[|]efsp_core_migrate[|]t");
                System.out.println("Core migration " + before.get(i));
            }
            assertThat(db.migrations().load().migrate().migrationsExecuted).isZero();
            db.migrations().load().validate();
            assertThat(values(owner, history)).isEqualTo(before);
        }
    }

    @Test
    void D74_bootstrapSeparatesOwnerAndRuntimeBeforeMigration() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner(); var app = db.app()) {
            String identity = "SELECT current_user || '@' || current_database()";
            assertThat(values(owner, identity)).containsExactly("efsp_core_migrate@efsp_core");
            assertThat(values(app, identity)).containsExactly("efsp_core_app@efsp_core");
            assertThat(values(owner, """
                    SELECT nspname FROM pg_namespace
                    WHERE nspname <> 'public' AND nspname <> 'information_schema'
                      AND nspname !~ '^pg_'
                    """)).isEmpty();
        }
    }
}
