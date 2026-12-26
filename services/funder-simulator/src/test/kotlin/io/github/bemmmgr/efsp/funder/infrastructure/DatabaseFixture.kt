package io.github.bemmmgr.efsp.funder.infrastructure

import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.assertThrows
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.MountableFile

private class Cluster : GenericContainer<Cluster>("postgres:18.7-bookworm")

internal class DatabaseFixture : AutoCloseable {
    private val passwords = listOf("efsp_core_app", "efsp_core_migrate", "funder_sim_app", "funder_sim_migrate")
        .associateWith { UUID.randomUUID().toString() }

    // Use the real entrypoint so role creation, grants and host authentication match Compose.
    private val cluster = Cluster().apply {
        withExposedPorts(5432)
        withEnv("POSTGRES_USER", "efsp_bootstrap")
        withEnv("POSTGRES_DB", "postgres")
        withEnv("POSTGRES_PASSWORD", UUID.randomUUID().toString())
        withEnv("POSTGRES_INITDB_ARGS", "--auth-host=scram-sha-256")
        passwords.forEach { (role, secret) -> withEnv(role.uppercase() + "_PASSWORD", secret) }
        withCopyFileToContainer(
            MountableFile.forHostPath(System.getProperty("efsp.bootstrap"), 0b111101101),
            "/docker-entrypoint-initdb.d/10-bootstrap.sh",
        )
        // The port can accept connections while PostgreSQL still rejects queries during startup.
        waitingFor(
            Wait.forSuccessfulCommand(
                "PGPASSWORD=\"\$FUNDER_SIM_MIGRATE_PASSWORD\" " +
                    "psql -X -w -h 127.0.0.1 -U funder_sim_migrate -d funder_sim -c 'SELECT 1'",
            ),
        )
        start()
    }

    private fun url(db: String) = "jdbc:postgresql://${cluster.host}:${cluster.getMappedPort(5432)}/$db"

    fun connect(role: String, db: String = "funder_sim"): Connection =
        DriverManager.getConnection(url(db), role, passwords.getValue(role))

    fun app() = connect("funder_sim_app")
    fun owner() = connect("funder_sim_migrate")

    val migrations: Path = Path.of(System.getProperty("efsp.migrations"))

    fun flyway(directory: Path = migrations): Flyway = Flyway.configure()
        .dataSource(url("funder_sim"), "funder_sim_migrate", passwords.getValue("funder_sim_migrate"))
        .locations("filesystem:$directory")
        .defaultSchema("flyway_meta")
        .schemas("flyway_meta")
        .createSchemas(true)
        .validateOnMigrate(true)
        .validateMigrationNaming(true)
        .failOnMissingLocations(true)
        .baselineOnMigrate(false)
        .outOfOrder(false)
        .cleanDisabled(true)
        .load()

    override fun close() = cluster.close()
}

internal fun Connection.execute(sql: String) = createStatement().use { it.executeUpdate(sql) }

internal fun Connection.values(sql: String): List<String> = createStatement().use { statement ->
    statement.executeQuery(sql).use { rows ->
        buildList { while (rows.next()) add(rows.getString(1)) }
    }
}

internal fun Connection.value(sql: String) = values(sql).single()

// Always roll back, even if an unexpectedly permitted statement succeeds.
internal fun Connection.reject(sql: String, state: String = "42501"): SQLException {
    check(autoCommit)
    autoCommit = false
    try {
        val error = assertThrows(SQLException::class.java, { createStatement().use { it.execute(sql) } }, sql)
        assertThat(error.sqlState).describedAs(sql).isEqualTo(state)
        return error
    } finally {
        rollback()
        autoCommit = true
    }
}
