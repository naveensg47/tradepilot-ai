// Delta Exchange India adapter: implements the ExchangeGateway port over Delta's REST API v2.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-web")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
    implementation(libs.resilience4j.retry)
    implementation(libs.resilience4j.ratelimiter)

    testImplementation(libs.wiremock)
}

// Real-exchange smoke test is excluded from the normal build and run on demand.
tasks.test { useJUnitPlatform { excludeTags("testnet", "testnet-trade") } }

tasks.register<Test>("testnetSmoke") {
    description = "Runs the Delta testnet smoke test (needs DELTA_API_KEY and DELTA_API_SECRET)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("testnet") }
    // Show the smoke tests' printed measurements (update rate, latency) in the console.
    testLogging { showStandardStreams = true }
}

tasks.register<Test>("bracketSmoke") {
    description = "Opens and closes 1 BTCUSD contract with a bracket on the Delta TESTNET (Phase 2c)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("testnet-trade") }
    testLogging { showStandardStreams = true }
}
