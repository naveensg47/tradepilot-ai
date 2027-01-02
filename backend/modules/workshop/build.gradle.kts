// Strategy workshop (ADR-0201): finding, judging, adopting and comparing strategies for any broker
// account. An account plugs in through StrategyAccount; this module knows no broker, places no order
// and never asks the AI.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    api("org.springframework:spring-tx")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
