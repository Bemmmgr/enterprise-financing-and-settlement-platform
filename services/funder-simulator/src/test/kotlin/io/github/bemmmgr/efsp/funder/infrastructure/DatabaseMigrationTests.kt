package io.github.bemmmgr.efsp.funder.infrastructure

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.api.FlywayException
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class DatabaseMigrationTests {
    private val history = """
        SELECT concat_ws('|',version,script,checksum,installed_by,success)
        FROM flyway_meta.flyway_schema_history WHERE type='SQL' ORDER BY installed_rank
    """.trimIndent()

    @Test
    fun D74_migrationIsRepeatableAndDetectsEditedScripts(@TempDir copy: Path) {
        DatabaseFixture().use { db ->
            db.owner().use { owner ->
                assertThat(owner.values("SELECT tablename FROM pg_tables WHERE schemaname IN ('sim','flyway_meta')"))
                    .isEmpty()
                assertThat(db.flyway().migrate().migrationsExecuted).isEqualTo(3)
                db.flyway().validate()
                val versions = owner.values(history)
                versions.forEach { println("Funder migration $it") }
                assertThat(versions.map { it.split('|').take(2).joinToString("|") })
                    .containsExactly("1|V1__payment_operations.sql", "2|V2__seed_account.sql", "3|V3__grant_runtime_access.sql")
                versions.forEach { assertThat(it).matches(".+[|]-?[0-9]+[|]funder_sim_migrate[|]t") }
                assertThat(owner.values("""
                    SELECT nspname FROM pg_namespace
                    WHERE nspname IN ('sim','flyway_meta') AND nspowner=current_user::regrole
                """)).containsExactlyInAnyOrder("sim", "flyway_meta")
                assertThat(owner.values("""
                    SELECT schemaname || '.' || tablename || ':' || tableowner FROM pg_tables
                    WHERE schemaname IN ('sim','flyway_meta')
                """)).containsExactlyInAnyOrderElementsOf(
                    listOf("sim.account", "sim.payment_operation", "sim.funder_booking", "sim.processed_message",
                        "sim.outbox", "flyway_meta.flyway_schema_history").map { "$it:funder_sim_migrate" },
                )
                db.connect("efsp_core_migrate", "efsp_core").use {
                    assertThat(it.values("SELECT nspname FROM pg_namespace WHERE nspname IN ('sim','flyway_meta')"))
                        .isEmpty()
                }
                db.app().use { it.execute("INSERT INTO sim.processed_message(message_id) VALUES (gen_random_uuid())") }
                val record = owner.value("SELECT message_id FROM sim.processed_message")
                fun unchanged() {
                    assertThat(owner.values(history)).isEqualTo(versions)
                    assertThat(owner.value("SELECT concat_ws('|',id,name,currency) FROM sim.account"))
                        .isEqualTo("f30a54d1-bbb8-40ba-9de4-a91cd51d1a01|Northbank|EUR")
                    assertThat(owner.value("SELECT message_id FROM sim.processed_message")).isEqualTo(record)
                }
                unchanged()
                assertThat(db.flyway().migrate().migrationsExecuted).isZero()
                db.flyway().validate()
                unchanged()

                Files.newDirectoryStream(db.migrations, "*.sql").use { files ->
                    files.forEach { Files.copy(it, copy.resolve(it.fileName)) }
                }
                Files.writeString(copy.resolve("V2__seed_account.sql"), "\nSELECT 1;\n", APPEND)
                val failure = assertThrows(FlywayException::class.java) { db.flyway(copy).migrate() }
                assertThat(failure.message).containsIgnoringCase("checksum mismatch").contains("version 2")
                unchanged()
            }
        }
    }

    @Test
    fun D74_existingBootstrapObjectsSurviveMigration() {
        DatabaseFixture().use { db ->
            db.owner().use {
                it.execute("CREATE SCHEMA previous; CREATE TABLE previous.marker(i int); INSERT INTO previous.marker VALUES (7)")
                assertThat(db.flyway().migrate().migrationsExecuted).isEqualTo(3)
                db.flyway().validate()
                assertThat(it.value("SELECT i FROM previous.marker")).isEqualTo("7")
            }
        }
    }
}
