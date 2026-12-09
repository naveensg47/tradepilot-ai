// Backtest: replays stored candles through the live signal, discipline and trade-manager rules
// with a simulated broker that charges fees, and stores each run against a strategy version
// (Phase 3a, ADR-0027).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    api(project(":modules:signal"))
    implementation(project(":modules:analysis"))
    implementation(project(":modules:risk"))
    implementation(project(":modules:execution"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:context"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
