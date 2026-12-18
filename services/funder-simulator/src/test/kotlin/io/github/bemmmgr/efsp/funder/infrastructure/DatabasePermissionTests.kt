package io.github.bemmmgr.efsp.funder.infrastructure

import java.sql.SQLException
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DatabasePermissionTests {
    @Test
    fun D74_runtimeGrantsAreExplicitAndDoNotExtendToNewObjects() {
        DatabaseFixture().use { db ->
            db.flyway().migrate()
            verifyBootstrap(db, "funder_sim", "efsp_core")
            db.owner().use { it.execute("CREATE TABLE sim.future_object(i int)") }
            db.app().use { app ->
                assertThat(app.value("""
                    SELECT has_schema_privilege('sim','USAGE')
                       AND NOT has_schema_privilege('sim','CREATE,USAGE WITH GRANT OPTION')
                       AND NOT has_schema_privilege('flyway_meta','USAGE,CREATE')
                       AND NOT has_sequence_privilege('sim.outbox_id_seq','USAGE,SELECT,UPDATE')
                """)).isEqualTo("t")
                val grants = app.values("""
                    SELECT relname || ':' || privilege
                    FROM pg_class CROSS JOIN unnest(ARRAY['SELECT','INSERT','UPDATE','DELETE','TRUNCATE',
                                                           'REFERENCES','TRIGGER','MAINTAIN']) privilege
                    WHERE relnamespace IN ('sim'::regnamespace,'flyway_meta'::regnamespace)
                      AND relkind='r' AND has_table_privilege(oid, privilege)
                """)
                assertThat(grants).containsExactlyInAnyOrder(
                    "account:SELECT", "payment_operation:SELECT", "payment_operation:INSERT",
                    "funder_booking:INSERT", "processed_message:INSERT", "outbox:SELECT", "outbox:INSERT",
                )
                val columns = app.values("""
                    SELECT relname || ':' || privilege || ':' || attname
                    FROM pg_class c JOIN pg_attribute a ON c.oid=a.attrelid
                    CROSS JOIN unnest(ARRAY['SELECT','INSERT','UPDATE','REFERENCES']) privilege
                    WHERE relnamespace IN ('sim'::regnamespace,'flyway_meta'::regnamespace)
                      AND relkind='r' AND attnum>0 AND NOT attisdropped
                      AND has_column_privilege(c.oid, attnum, privilege)
                      AND NOT has_table_privilege(c.oid, privilege)
                """)
                assertThat(columns).containsExactlyInAnyOrder(
                    "processed_message:SELECT:message_id", "outbox:UPDATE:published_at",
                    "payment_operation:UPDATE:status", "payment_operation:UPDATE:status_sequence",
                    "payment_operation:UPDATE:started_at", "payment_operation:UPDATE:executed_at",
                    "payment_operation:UPDATE:reason_code", "payment_operation:UPDATE:bank_reference",
                    "payment_operation:UPDATE:claimed_by", "payment_operation:UPDATE:claim_token",
                    "payment_operation:UPDATE:claim_expires_at",
                )
                assertThat(app.values("""
                    SELECT table_name FROM information_schema.column_privileges
                    WHERE table_schema='sim' AND grantee=current_user AND is_grantable='YES'
                """)).isEmpty()
                app.reject("CREATE TABLE sim.unexpected(i int)")
                app.reject("SELECT * FROM flyway_meta.flyway_schema_history")
                app.reject("SELECT * FROM sim.future_object")
                app.reject("SELECT setval('sim.outbox_id_seq', 99)")
            }
        }
    }

    @Test
    fun D74_runtimeCanAdvanceStateButCannotRewriteFacts() {
        DatabaseFixture().use { db ->
            db.flyway().migrate()
            db.app().use { app ->
                val account = app.value("SELECT id FROM sim.account")
                app.reject("INSERT INTO sim.account VALUES (gen_random_uuid(),'Extra','EUR')")
                app.reject("UPDATE sim.account SET name='Other'")
                app.execute(instruction("op-1"))
                assertThat(app.execute("""
                    UPDATE sim.payment_operation SET status='EXECUTING', status_sequence=status_sequence+1,
                        started_at=now(), claimed_by='worker', claim_token=gen_random_uuid(),
                        claim_expires_at=now()+interval '1 minute' WHERE operation_id='op-1'
                """)).isOne()
                for (change in listOf("operation_id='other'", "request_payload='{\"new\":true}'", "amount=42",
                    "beneficiary_name='Other'", "beneficiary_iban='Other'", "execute_by=now()")) {
                    app.reject("UPDATE sim.payment_operation SET $change WHERE operation_id='op-1'")
                }
                app.execute(booking("op-1", account))
                app.reject("SELECT * FROM sim.funder_booking")
                app.reject("UPDATE sim.funder_booking SET amount=42")
                app.execute("INSERT INTO sim.processed_message (message_id) VALUES (gen_random_uuid())")
                assertThat(app.values("SELECT message_id FROM sim.processed_message")).hasSize(1)
                app.reject("SELECT processed_at FROM sim.processed_message")
                app.reject("UPDATE sim.processed_message SET message_id=gen_random_uuid()")
                app.execute(receipt(UUID.randomUUID()))
                app.reject("UPDATE sim.outbox SET envelope='{\"new\":true}'")
                app.reject("UPDATE sim.outbox SET message_key='other'")
                for (table in listOf("account", "payment_operation", "funder_booking", "processed_message", "outbox")) {
                    app.reject("DELETE FROM sim.$table")
                    app.reject("TRUNCATE sim.$table")
                }
            }
            db.owner().use { assertThat(it.value("SELECT amount FROM sim.funder_booking")).isEqualTo("12.34") }
        }
    }

    @Test
    fun W02_bootstrapRestrictsBothDatabases() {
        DatabaseFixture().use { cluster ->
            verifyBootstrap(cluster, "efsp_core", "funder_sim")
            verifyBootstrap(cluster, "funder_sim", "efsp_core")
        }
    }

    private fun verifyBootstrap(cluster: DatabaseFixture, db: String, other: String) {
        val app = "${db}_app"
        val owner = "${db}_migrate"
        for (role in listOf(app, owner)) {
            cluster.connect(role, db).use {
                assertThat(it.value("SELECT current_user || ':' || current_database() || ':' || 1"))
                    .isEqualTo("$role:$db:1")
            }
            val error = assertThrows(SQLException::class.java) {
                cluster.connect(role, other).use { }
            }
            assertThat(error.sqlState).isEqualTo("42501")
            assertThat(error.message).contains("permission denied for database \"$other\"")
        }

        val schema = "probe_" + UUID.randomUUID().toString().replace("-", "")
        cluster.connect(app, db).use { user ->
            val restricted = user.value(
                """
                SELECT has_database_privilege('$db', 'CONNECT')
                   AND NOT has_database_privilege('$db', 'CREATE,TEMP')
                   AND NOT has_schema_privilege('public', 'CREATE,USAGE')
                   AND NOT has_database_privilege('$other', 'CONNECT')
                   AND NOT has_database_privilege('postgres', 'CONNECT')
                   AND NOT has_database_privilege('template1', 'CONNECT')
                   AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
                   AND NOT EXISTS (SELECT FROM pg_auth_members WHERE member = r.oid)
                FROM pg_roles r WHERE rolname = current_user
                """.trimIndent(),
            )
            assertThat(restricted).isEqualTo("t")
            user.reject("CREATE SCHEMA $schema")
            user.reject("CREATE TABLE public.$schema(i int)")
            user.reject("CREATE TEMP TABLE $schema(i int)")
            user.reject("SET ROLE $owner")

            cluster.connect(owner, db).use { migration ->
                val create = "CREATE SCHEMA $schema; CREATE TABLE $schema.sample(i int)"
                migration.autoCommit = false
                migration.execute(create)
                assertThat(migration.value("SELECT relowner::regrole FROM pg_class WHERE oid='$schema.sample'::regclass"))
                    .isEqualTo(owner)
                migration.rollback()
                migration.autoCommit = true
                assertThat(migration.value("SELECT to_regnamespace('$schema') IS NULL")).isEqualTo("t")

                migration.execute(create)
                try {
                    val read = "SELECT * FROM $schema.sample"
                    assertThat(user.reject(read).message).contains("permission denied for schema $schema")
                    migration.execute("GRANT USAGE ON SCHEMA $schema TO $app")
                    assertThat(user.value("SELECT has_schema_privilege('$schema','USAGE')")).isEqualTo("t")
                    assertThat(user.reject(read).message).contains("permission denied for table sample")
                    user.reject("INSERT INTO $schema.sample VALUES (1)")
                    user.reject("UPDATE $schema.sample SET i=2")
                    user.reject("DELETE FROM $schema.sample")
                } finally {
                    migration.execute("DROP SCHEMA $schema CASCADE")
                }
            }
        }
    }
}
