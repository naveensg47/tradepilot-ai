// journal module: performance report and go-live readiness check (Phase 5), read from the audit tables.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    // The trader's own trades are replayed with the autopilot's own limit rules (ADR-0161).
    api(project(":modules:risk"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("org.slf4j:slf4j-api")
}
