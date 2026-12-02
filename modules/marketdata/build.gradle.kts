// Market data: candle ingestion/backfill, persistence and candle-close events.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-jdbc")
    implementation("org.slf4j:slf4j-api")
    implementation(libs.shedlock.spring)
}
