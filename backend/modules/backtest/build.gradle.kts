// Backtest: replays stored candles through the live signal, discipline and trade-manager rules
// with a simulated broker that charges fees, and stores each run against a strategy version
// (Phase 3a, ADR-0027). Phase 3c adds strategy research: long real-market history, a strategy
// search validated on unseen months, and adopting a found strategy (ADR-0030).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    api(project(":modules:signal"))
    implementation(project(":modules:analysis"))
    implementation(project(":modules:workshop"))
    implementation(project(":modules:risk"))
    implementation(project(":modules:execution"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:context"))
    // Replays of past days cover Nifty and Sensex too (ADR-0200).
    implementation(project(":modules:indexes"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    api("org.springframework:spring-tx")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
    testImplementation(testFixtures(project(":modules:analysis")))
}

tasks.register<JavaExec>("pairedReplay") {
    group = "verification"
    description = "Run ADR-0092 on an explicit offline research CSV"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("ai.tradepilot.backtest.research.engine.PairedReplayCli")
}

// RegimeLabellerTest walks two years of five-minute candles and needs almost all of Gradle's
// default 512 MB by itself.
tasks.withType<Test>().configureEach { maxHeapSize = "1g" }
