// Reconciliation (Phase 2c, ADR-0024): keeps the autopilot's real trades in line with the exchange
// (fills, exits, fees, expiries) and pauses new trades when the two disagree. Reads the exchange
// only through the ExchangeGateway port.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation(project(":modules:risk"))
    implementation(project(":modules:execution"))
    implementation(libs.shedlock.spring)
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-context")
    implementation("org.slf4j:slf4j-api")
    testImplementation(testFixtures(project(":modules:execution")))
}
