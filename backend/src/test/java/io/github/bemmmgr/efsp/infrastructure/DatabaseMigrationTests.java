package io.github.bemmmgr.efsp.infrastructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.execute;
import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DatabaseMigrationTests {
    @Test
    void D74_existingDataSurvivesUpgradeAndEditedSeedIsRejected(@TempDir Path copy) throws Exception {
        var scripts = Path.of(System.getProperty("efsp.migrations"));
        try (var files = Files.list(scripts)) {
            for (var file : files.toList()) {
                Files.copy(file, copy.resolve(file.getFileName()));
            }
        }
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            execute(owner, "CREATE SCHEMA previous");
            execute(owner, "CREATE TABLE previous.marker (n integer)");
            execute(owner, "INSERT INTO previous.marker VALUES (42)");
            db.migrations().load().migrate();
            var before = catalog(owner);
            Files.writeString(copy.resolve("V6__seed_demo.sql"), "\nSELECT 1;\n", StandardOpenOption.APPEND);
            var altered = db.migrations().locations("filesystem:" + copy).load();
            for (var error : List.of(assertThrows(FlywayException.class, altered::validate),
                    assertThrows(FlywayException.class, altered::migrate))) {
                assertThat(error.getMessage()).containsIgnoringCase("checksum mismatch").contains("version 6");
            }
            db.migrations().load().validate();
            assertThat(db.migrations().load().migrate().migrationsExecuted).isZero();
            assertThat(catalog(owner)).isEqualTo(before);
            assertThat(values(owner, "SELECT n FROM previous.marker")).containsExactly("42");
            verifyDemoSeed(owner);
        }
    }

    private static List<String> catalog(Connection owner) throws SQLException {
        return values(owner, """
                SELECT 'history:' || to_jsonb(h)::text AS entry FROM flyway_meta.flyway_schema_history h
                UNION ALL SELECT 'index:' || indexdef FROM pg_indexes WHERE schemaname NOT LIKE 'pg_%'
                UNION ALL SELECT 'constraint:' || conrelid::regclass || ':' || pg_get_constraintdef(oid)
                    FROM pg_constraint WHERE connamespace <> 'pg_catalog'::regnamespace
                UNION ALL SELECT 'access:' || oid::regclass || ':' || relacl::text FROM pg_class WHERE relacl IS NOT NULL
                UNION ALL SELECT 'column:' || attrelid::regclass || ':' || attname || ':' || attacl::text
                    FROM pg_attribute WHERE attacl IS NOT NULL
                ORDER BY entry
                """);
    }

    @Test
    void D76_demoSeedAndExistingMessagesSurviveAnotherMigration() throws SQLException {
        try (var db = new DatabaseFixture(); var owner = db.owner()) {
            db.migrations().load().migrate();
            verifyDemoSeed(owner);
            var message = UUID.randomUUID();
            execute(owner, """
                    INSERT INTO shared.processed_message (message_id, processed_at)
                    VALUES (?, '2026-10-22T09:00:00Z')
                    """, message);
            assertThat(db.migrations().load().migrate().migrationsExecuted).isZero();
            verifyDemoSeed(owner);
            assertThat(values(owner, "SELECT message_id FROM shared.processed_message"))
                    .containsExactly(message.toString());
        }
    }

    private static void verifyDemoSeed(Connection owner) throws SQLException {
        String buyer = "10000000-0000-4000-8000-000000000001";
        String polsteel = "10000000-0000-4000-8000-000000000002";
        String baltic = "10000000-0000-4000-8000-000000000003";
        String funder = "10000000-0000-4000-8000-000000000004";
        String operator = "10000000-0000-4000-8000-000000000005";
        String program = "30000000-0000-4000-8000-000000000001";
        assertThat(values(owner, "SELECT concat_ws('|', id, name, type, country) FROM identity.organization"))
                .containsExactlyInAnyOrder(buyer + "|Hollandia Distribution|BUYER|NL", polsteel + "|Polsteel|SUPPLIER|PL",
                        baltic + "|Baltic Coils|SUPPLIER|LT", funder + "|Northbank|FUNDER|NL", operator + "|EFSP|OPERATOR|NL");
        assertThat(values(owner, "SELECT concat_ws('|', id, organization_id, email, role) FROM identity.app_user"))
                .containsExactlyInAnyOrder(
                        "20000000-0000-4000-8000-000000000001|" + buyer + "|anna@hollandia.example|BUYER",
                        "20000000-0000-4000-8000-000000000002|" + polsteel + "|piotr@polsteel.example|SUPPLIER",
                        "20000000-0000-4000-8000-000000000003|" + baltic + "|lena@baltic-coils.example|SUPPLIER",
                        "20000000-0000-4000-8000-000000000004|" + funder + "|mark@northbank.example|FUNDER",
                        "20000000-0000-4000-8000-000000000005|" + operator + "|ops@efsp.example|OPERATOR");
        assertThat(values(owner, """
                SELECT concat_ws('|', id, buyer_id, funder_id, currency, min_tenor_days, max_tenor_days,
                    stale_days, grace_business_days, execution_window_business_days, notice_lead_business_days,
                    auto_accept::text, quote_validity_minutes) FROM program.program
                """)).containsExactly(program + "|" + buyer + "|" + funder + "|EUR|20|180|30|3|2|10|true|15");
        assertThat(values(owner, """
                SELECT concat_ws('|', id, program_id, supplier_id, status, payout_name, payout_iban)
                FROM program.supplier_enrollment
                """)).containsExactlyInAnyOrder(
                "40000000-0000-4000-8000-000000000001|" + program + "|" + polsteel
                        + "|ACTIVE|Polsteel Sp. z o.o.|PL74000000000000000000000001",
                "40000000-0000-4000-8000-000000000002|" + program + "|" + baltic
                        + "|ACTIVE|Baltic Coils UAB|LT590000000000000002");
        assertThat(values(owner, """
                SELECT concat_ws('|', id, program_id, buyer_id, funder_id, credit_limit, reserved_total, funded_total)
                FROM credit.credit_facility
                """)).containsExactly("50000000-0000-4000-8000-000000000001|" + program + "|" + buyer + "|" + funder
                + "|5000000.00|0|0");
        assertThat(values(owner, """
                SELECT concat_ws('|', id, program_id, annual_rate, day_count_basis, effective_from)
                FROM pricing.pricing_version
                """)).containsExactly("60000000-0000-4000-8000-000000000001|" + program + "|0.06|ACT/360|2026-01-01");
        for (String table : List.of("receivables.invoice", "financing.financing", "payment.payment_instruction",
                "credit.credit_reservation", "ledger.posting_group", "ledger.posting", "operations.audit_entry")) {
            assertThat(values(owner, "SELECT 1 FROM " + table + " LIMIT 1")).as(table).isEmpty();
        }
    }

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
        try (var files = Files.list(Path.of(System.getProperty("efsp.migrations")))) {
            assertThat(files.map(file -> file.getFileName().toString()).toList())
                    .containsExactlyInAnyOrderElementsOf(scripts);
        }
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
