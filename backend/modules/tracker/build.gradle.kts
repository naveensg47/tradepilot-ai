// Tracker: follows every signal as a paper trade on live prices (entry window, targets, stop,
// time stop) and records each step, so signal quality is measured before any order exists
// (ADR-0019).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    api(project(":modules:signal"))
    implementation(project(":modules:marketdata"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("org.springframework:spring-tx")
    implementation("org.slf4j:slf4j-api")
}
