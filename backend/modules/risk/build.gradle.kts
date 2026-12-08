// Risk: position sizing (Phase 2a); the discipline layer, pre-trade gate and kill switch
// (Phase 2b). Depends on no trading module, so nothing can route around it (ADR-0014). It reads
// market data health (latency watchdog) and the event calendar, and talks to the exchange only
// through the ExchangeGateway port (kill switch).
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    api(project(":modules:marketdata"))
    api(project(":modules:context"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("org.springframework:spring-tx")
    implementation("org.slf4j:slf4j-api")
}
