// Signal: turns an analysis into a decision. Code computes entry, stop, targets and size; every
// outcome, taken or skipped, is stored with its reason (ADR-0014, ADR-0016).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    api(project(":modules:analysis"))
    api(project(":modules:risk"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:context"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
