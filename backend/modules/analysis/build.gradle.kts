// Analysis: indicators (ta4j), the market regime classifier and the AI setup judge (Claude).
// Also the setup rules shared by the strategy search and live trading (ADR-0031).
// Pure judgement and numbers about the market; it stores nothing and places nothing (ADR-0016).
plugins {
    id("tradepilot.java-conventions")
    `java-test-fixtures`
}

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.slf4j:slf4j-api")
    implementation(libs.ta4j.core)
    implementation(libs.anthropic.java)
    implementation("jakarta.annotation:jakarta.annotation-api")
    testFixturesApi(project(":modules:common"))
}
