// Risk: position sizing (Phase 2a); the discipline layer, pre-trade checks and kill switch
// (Phase 2b). Depends on no trading module, so nothing can route around it (ADR-0014).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation("org.springframework:spring-context")
    implementation("org.slf4j:slf4j-api")
}
