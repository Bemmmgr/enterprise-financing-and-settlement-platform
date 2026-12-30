package io.github.bemmmgr.efsp.core;

import java.sql.*;
import javax.sql.DataSource;

import io.github.bemmmgr.efsp.core.identity.internal.AuthTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import({EfspApplicationTests.PostgresContainerConfig.class, AuthTestConfiguration.class})
class EfspApplicationTests {
    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresContainerConfig {
        @Bean
        @ServiceConnection
        // PostgreSQLContainer manages the PostgreSQL Docker container for the test.
        // @ServiceConnection supplies connection details for Spring Boot auto-configuration.
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:18.7-bookworm")
                    .withDatabaseName("efsp_core_test");
        }
    }

    @Autowired
    // Spring injects the matching bean from the application context.
    // DataSource is the standard Java interface for obtaining database connections.
    private DataSource dataSource;

    @Autowired
    // The container exposes the actual host and port of the test database.
    PostgreSQLContainer postgres;

    @Test
    // JUnit Jupiter discovers this method as a test through @Test.
    void W03_contextUsesContainerPostgres() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT current_database(), 1")) {

            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).isEqualTo("efsp_core_test");
            assertThat(result.getInt(2)).isEqualTo(1);

            DatabaseMetaData metaData = connection.getMetaData();
            // Check that the connection actually uses PostgreSQL.
            assertThat(metaData.getDatabaseProductName()).isEqualTo("PostgreSQL");
            assertThat(metaData.getURL()).contains(postgres.getHost() + ":" + postgres.getMappedPort(5432));
        }
    }
}
