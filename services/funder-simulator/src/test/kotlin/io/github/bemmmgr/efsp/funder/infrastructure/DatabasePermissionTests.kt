package io.github.bemmmgr.efsp.funder.infrastructure

import java.sql.SQLException
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DatabasePermissionTests {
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
