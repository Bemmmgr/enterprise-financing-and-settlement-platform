package io.github.bemmmgr.efsp.funder

import javax.sql.DataSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.testcontainers.postgresql.PostgreSQLContainer

@SpringBootTest
@Import(FunderSimulatorApplicationTests.PostgresContainerConfig::class)
class FunderSimulatorApplicationTests(
    @Autowired private val dataSource: DataSource,            // ① 构造函数注入
    @Autowired private val postgres: PostgreSQLContainer,
) {

    @TestConfiguration(proxyBeanMethods = false)
    class PostgresContainerConfig {                           // ② 默认就是静态嵌套类

        @Bean
        @ServiceConnection
        fun postgres(): PostgreSQLContainer =                 // ③ 表达式函数体
            PostgreSQLContainer("postgres:18.7-bookworm")
                .withDatabaseName("funder_sim_test")
    }

    @Test
    fun W03_contextUsesContainerPostgres() {
        dataSource.connection.use { connection ->             // ④ use = try-with-resources
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT current_database(), 1").use { result ->
                    assertThat(result.next()).isTrue()
                    assertThat(result.getString(1)).isEqualTo("funder_sim_test")
                    assertThat(result.getInt(2)).isEqualTo(1)
                }
            }
            val metaData = connection.metaData                // ⑤ getter 当属性用
            assertThat(metaData.databaseProductName).isEqualTo("PostgreSQL")
            assertThat(metaData.url).contains("${postgres.host}:${postgres.getMappedPort(5432)}")
        }
    }
}