/** Synchronous audit and exception handling, and recovery scheduling. */
@ApplicationModule(allowedDependencies = {"financing", "payment", "reconciliation", "shared"})
package io.github.bemmmgr.efsp.core.operations;

import org.springframework.modulith.ApplicationModule;
