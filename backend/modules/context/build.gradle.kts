// Market context for each decision: funding rate and open interest (Phase 2a); news, sentiment and
// the economic calendar behind swappable ports (Phase 3). See ADR-0014.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.springframework:spring-jdbc")
    implementation("org.slf4j:slf4j-api")
}
