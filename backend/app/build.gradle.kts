// Deployable Spring Boot application that assembles all modules (modular monolith, TDD section 2).
plugins {
    id("tradepilot.java-conventions")
    alias(libs.plugins.spring.boot)
}

dependencies {
    // Accounts and authentication (ADR-0009).
    implementation(project(":modules:user"))
    implementation(project(":modules:common"))
    implementation(project(":modules:exchange-delta"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:api"))
    // Phase 2a decision pipeline (ADR-0016).
    implementation(project(":modules:context"))
    implementation(project(":modules:analysis"))
    implementation(project(":modules:risk"))
    implementation(project(":modules:signal"))
    // Phase 2a signal tracker (ADR-0019).
    implementation(project(":modules:tracker"))
    // Phase 2b pre-trade checks and the paper ledger (ADR-0022).
    implementation(project(":modules:execution"))
    // Phase 2c reconciliation of real trades with the exchange (ADR-0024).
    implementation(project(":modules:reconciliation"))
    // Phase 3a backtests and strategy versions (ADR-0027).
    implementation(project(":modules:backtest"))
    implementation(project(":modules:notification"))
    implementation(project(":modules:journal"))
    implementation(project(":modules:workshop"))
    // Nifty 50 and Sensex suggestions on paper (ADR-0195).
    implementation(project(":modules:indexes"))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-jackson")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.jdbc)
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")

    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
}

// The restart drill launches fresh JVMs outside the Gradle worker classloader.
tasks.test {
    systemProperty("drill.classpath", classpath.asPath)
    inputs.property("drill.seconds", providers.environmentVariable("N7_SECONDS").orElse("1"))
}
