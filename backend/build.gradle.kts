import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    id("org.springframework.boot")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    val modulithVersion = "2.2.0"
    val flywayVersion = "13.15.0"

    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    runtimeOnly("org.postgresql:postgresql")

    compileOnly("org.springframework.modulith:spring-modulith-api:$modulithVersion")
    testImplementation("org.springframework.modulith:spring-modulith-core:$modulithVersion")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.flywaydb:flyway-core:$flywayVersion")
    testImplementation("org.flywaydb:flyway-database-postgresql:$flywayVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()

    val bootstrap = rootProject.file("infrastructure/postgres/10-bootstrap.sh")
    val migrations = file("db/migration")
    val manifest = file("db/migrations.list")
    inputs.file(bootstrap)
    inputs.files(fileTree(migrations))
    inputs.file(manifest)
    systemProperty("efsp.bootstrap", bootstrap.absolutePath)
    systemProperty("efsp.migrations", migrations.absolutePath)
    systemProperty("efsp.manifest", manifest.absolutePath)
}
