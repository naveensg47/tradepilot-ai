// Indian indexes (ADR-0195): trade suggestions for Nifty 50 and Sensex, followed on paper. Depends on
// no trading module on purpose, so nothing here can place an order or touch the Bitcoin and gold trades.
plugins { id("tradepilot.java-conventions") }

dependencies {
    // Strategy tools shared by every account, and the entry rules Bitcoin and gold are searched with
    // (ADR-0201). Neither can place an order.
    api(project(":modules:workshop"))
    implementation(project(":modules:analysis"))
    // Only for reading a public price feed over HTTP.
    implementation(project(":modules:context"))
    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-jdbc")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
