// Execution: the autopilot. Phase 2b runs the discipline layer's pre-trade check on every signal
// and keeps the paper ledger the discipline counters read; Phase 2c adds trading modes, bracket
// orders and the trade manager behind the same check.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    api(project(":modules:risk"))
    api(project(":modules:signal"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
