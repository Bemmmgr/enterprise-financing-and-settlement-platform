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
