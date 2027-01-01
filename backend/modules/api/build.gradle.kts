// Web API: REST controllers under /api/v1 and the server-sent price stream for the web UI.
// Controllers stay thin: they translate HTTP to module calls and never hold business rules.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:context"))
    implementation(project(":modules:signal"))
    implementation(project(":modules:tracker"))
    // Phase 2b: discipline layer, pre-trade checks and the event calendar (ADR-0022).
    implementation(project(":modules:risk"))
    implementation(project(":modules:execution"))
    implementation(project(":modules:backtest"))
    implementation(project(":modules:notification"))
    implementation(project(":modules:journal"))
    implementation(project(":modules:indexes"))
    implementation(project(":modules:workshop"))
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-webmvc")
    implementation("jakarta.servlet:jakarta.servlet-api")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
