package io.github.bemmmgr.efsp.core;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

class ApplicationModulesTests {

    // This table mirrors G3 01 §4. Update the approved design, package declarations and test expectations together.
    private static final Map<String, Set<String>> EXPECTED_DEPENDENCIES = Map.ofEntries(
            entry("identity", Set.of("shared")),
            entry("program", Set.of("shared")),
            entry("receivables", Set.of("program", "shared")),
            entry("pricing", Set.of("program", "shared")),
            entry("financing", Set.of("program", "receivables", "pricing", "credit", "payment", "ledger", "shared")),
            entry("credit", Set.of("shared")),
            entry("payment", Set.of("shared")),
            entry("ledger", Set.of("shared")),
            entry("reconciliation", Set.of("financing", "ledger", "shared")),
            entry("operations", Set.of("financing", "payment", "reconciliation", "shared")),
            entry("shared", Set.of())
    );

    @Test
    void W04_declaresExpectedModulesAndDependencies() {
        // each direct subpackage forming a module
        var modules = ApplicationModules.of(EfspApplication.class);
        String root = EfspApplication.class.getPackage().getName();

        // Module checklist: the name set must exactly match the expected table, regardless of order
        assertThat(modules.stream().map(module -> module.getIdentifier().toString()))
                .containsExactlyInAnyOrderElementsOf(EXPECTED_DEPENDENCIES.keySet());

        modules.forEach(module -> {
            String name = module.getIdentifier().toString();

            // Full package path: must be a direct subpackage under the root package
            assertThat(module.getBasePackage().getName()).isEqualTo(root + "." + name);

            // Reading package annotation: No annotation means no declaration rules, and failure is immediately denied
            ApplicationModule declaration = module.getBasePackage().getAnnotation(ApplicationModule.class)
                    .orElseThrow(() -> new AssertionError(name + " has no @ApplicationModule"));

            // CLOSED: Internal sub-packages are not open to the public
            assertThat(declaration.type()).isEqualTo(ApplicationModule.Type.CLOSED);

            // Allowed dependencies: Clear comparisons without regard to order
            assertThat(declaration.allowedDependencies())
                    .as("allowedDependencies of %s", name)
                    .containsExactlyInAnyOrderElementsOf(EXPECTED_DEPENDENCIES.get(name));
        });
    }

    @Test
    void W04_verifiesModuleBoundaries() {
        ApplicationModules.of(EfspApplication.class).verify();
    }
}
