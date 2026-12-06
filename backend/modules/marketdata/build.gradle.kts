// Market data: candle ingestion/backfill, persistence, candle-close events, and live prices
// (exchange WebSocket -> Redis cache -> TickerUpdatedEvent).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-jdbc")
    implementation("org.springframework.data:spring-data-redis")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
    implementation(libs.shedlock.spring)

    // RedisLatestPriceStoreIT: a real Redis in Docker via Testcontainers.
    testImplementation("io.lettuce:lettuce-core")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
}
