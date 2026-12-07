// Web API: REST controllers under /api/v1 and the server-sent price stream for the web UI.
plugins { id("tradepilot.java-conventions") }

dependencies {
    api(project(":modules:common"))
    implementation(project(":modules:marketdata"))
    implementation(project(":modules:context"))
    implementation(project(":modules:signal"))
    implementation(project(":modules:tracker"))
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.springframework:spring-webmvc")
    implementation("jakarta.servlet:jakarta.servlet-api")
    implementation("tools.jackson.core:jackson-databind")
    implementation("org.slf4j:slf4j-api")
}
