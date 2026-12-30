package io.github.bemmmgr.efsp.infrastructure;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class DatabaseFixture implements AutoCloseable {
    private final String ownerPassword = UUID.randomUUID().toString();
    private final String appPassword = UUID.randomUUID().toString();
    private final GenericContainer<?> postgres = new GenericContainer<>("postgres:18.7-bookworm");
    private final String url;

    DatabaseFixture() {
        postgres.withExposedPorts(5432)
                .withEnv("POSTGRES_USER", "efsp_bootstrap")
                .withEnv("POSTGRES_DB", "postgres")
                .withEnv("POSTGRES_PASSWORD", UUID.randomUUID().toString())
                .withEnv("POSTGRES_INITDB_ARGS", "--auth-host=scram-sha-256")
                .withEnv("EFSP_CORE_MIGRATE_PASSWORD", ownerPassword)
                .withEnv("EFSP_CORE_APP_PASSWORD", appPassword)
                .withEnv("FUNDER_SIM_MIGRATE_PASSWORD", UUID.randomUUID().toString())
                .withEnv("FUNDER_SIM_APP_PASSWORD", UUID.randomUUID().toString())
                .withCopyFileToContainer(
                        MountableFile.forHostPath(System.getProperty("efsp.bootstrap"), 0755),
                        "/docker-entrypoint-initdb.d/10-bootstrap.sh")
                // A listening socket alone does not mean the bootstrapped database accepts queries.
                .waitingFor(Wait.forSuccessfulCommand(
                        "PGPASSWORD=\"$EFSP_CORE_MIGRATE_PASSWORD\" " +
                        "psql -X -w -h 127.0.0.1 -U efsp_core_migrate -d efsp_core -c 'SELECT 1'"));
        postgres.start();
        url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/efsp_core";
    }

    Connection owner() throws SQLException {
        return DriverManager.getConnection(url, "efsp_core_migrate", ownerPassword);
    }

    Connection app() throws SQLException {
        return DriverManager.getConnection(url, "efsp_core_app", appPassword);
    }

    FluentConfiguration migrations() {
        return Flyway.configure()
                .dataSource(url, "efsp_core_migrate", ownerPassword)
                .locations("filesystem:" + Path.of(System.getProperty("efsp.migrations")))
                .defaultSchema("flyway_meta")
                .schemas("flyway_meta")
                .createSchemas(true)
                .validateOnMigrate(true)
                .validateMigrationNaming(true)
                .failOnMissingLocations(true)
                .baselineOnMigrate(false)
                .outOfOrder(false)
                .cleanDisabled(true);
    }

    static int execute(Connection connection, String sql, Object... args) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            return statement.executeUpdate();
        }
    }

    static List<String> values(Connection connection, String sql, Object... args) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            try (var rows = statement.executeQuery()) {
                var result = new ArrayList<String>();
                while (rows.next()) {
                    result.add(rows.getString(1));
                }
                return result;
            }
        }
    }

    private static void bind(PreparedStatement statement, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            statement.setObject(i + 1, args[i]);
        }
    }

    // Isolate each negative case, including an unexpected successful write.
    static SQLException reject(Connection connection, String state, String sql, Object... args) throws SQLException {
        assertThat(connection.getAutoCommit()).isTrue();
        connection.setAutoCommit(false);
        try (var statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            var error = assertThrows(SQLException.class, statement::execute, sql);
            assertThat(error.getSQLState()).as(sql).isEqualTo(state);
            return error;
        } finally {
            connection.rollback();
            connection.setAutoCommit(true);
        }
    }

    @Override
    public void close() {
        postgres.close();
    }
}
