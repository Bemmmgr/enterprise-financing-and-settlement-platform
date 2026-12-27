package io.github.bemmmgr.efsp.infrastructure;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;

import static io.github.bemmmgr.efsp.infrastructure.DatabaseFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

class DatabaseMigrationTests {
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
