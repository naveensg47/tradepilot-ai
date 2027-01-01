// Notification (Phase 4, ADR-0050): push alerts to the trader's Telegram for trades, targets,
// stops, ready trades, the morning report, discipline lockouts and outages. Reads the other
// modules' append-only audit tables as a change feed, so trading code never waits on, or breaks
// because of, an alert.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:risk"))
    implementation(project(":modules:execution"))
    // Morning report and the weekly "what if" report for /debrief, /whatif and the Sunday alert.
    implementation(project(":modules:signal"))
    implementation(project(":modules:indexes"))
    implementation(libs.shedlock.spring)
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
