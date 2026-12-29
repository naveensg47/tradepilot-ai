// Execution: the autopilot. Phase 2b runs the discipline layer's pre-trade check on every signal
// and keeps the paper ledger the discipline counters read; Phase 2c adds trading modes, bracket
// orders and reconciliation-fed trade records behind the same check (ADR-0024).
plugins {
    id("tradepilot.java-conventions")
    // Shares the in-memory trade store with the reconciliation tests.
    `java-test-fixtures`
}

dependencies {
    api(project(":modules:common"))
    api(project(":modules:risk"))
    api(project(":modules:signal"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("tools.jackson.core:jackson-databind")
    implementation("jakarta.annotation:jakarta.annotation-api")
    implementation("org.slf4j:slf4j-api")
    testFixturesApi(project(":modules:common"))
}
